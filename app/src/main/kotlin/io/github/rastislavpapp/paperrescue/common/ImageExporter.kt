/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.rastislavpapp.paperrescue.MainActivity
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/**
 * Shares images with another app, which the user picks in the system's share sheet.
 *
 * The other app gets copies from the cache, never access to the image folder.
 */
object ImageExporter {

    fun share(context: Context, image: Bitmap) {
        val copy = copyTo(newFolder(context), newFileName()) { writePng(image, it) }
        openShareSheet(context, listOf(addressOf(copy, context)), "image/png")
    }

    /** Shares exact copies of [images], all at once and under their own names. */
    fun share(context: Context, images: List<KeptImage>) {
        val folder = newFolder(context)
        val copies = images.map { image ->
            copyTo(folder, image.name) { output ->
                val input = context.contentResolver.openInputStream(image.uri)
                    ?: throw IOException("Cannot read ${image.name}")
                input.use { it.copyTo(output) }
            }
        }
        val type = images.map { it.type }.distinct().singleOrNull() ?: "image/*"
        openShareSheet(context, copies.map { addressOf(it, context) }, type)
    }

    /** A folder for the copies of one share, so that they can keep their names. */
    private fun newFolder(context: Context): File {
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        deleteOldCopies(shared)
        return File(shared, UUID.randomUUID().toString()).apply { mkdirs() }
    }

    private fun copyTo(folder: File, name: String, write: (OutputStream) -> Unit): File =
        File(folder, name).also { it.outputStream().use(write) }

    /** Android never says when the other app is done reading, so each copy is kept for a day. */
    private fun deleteOldCopies(folder: File) {
        val yesterday = System.currentTimeMillis() - DAY_MILLIS
        folder.listFiles()?.filter { it.lastModified() < yesterday }?.forEach { it.deleteRecursively() }
    }

    /** Many apps that accept one image do not accept several, so one is sent as such. */
    private fun openShareSheet(context: Context, copies: List<Uri>, imageType: String) {
        val send = Intent(if (copies.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = imageType
            if (copies.size == 1) {
                putExtra(Intent.EXTRA_STREAM, copies.single())
            } else {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(copies))
            }
            // The share sheet takes its preview from here, and the permission to read covers what is here.
            clipData = ClipData.newRawUri(null, copies.first()).apply {
                copies.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val shareSheet = Intent.createChooser(send, null).apply {
            val thisApp = ComponentName(context, MainActivity::class.java)
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(thisApp))
            // Android requires this when the context is not a screen.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(shareSheet)
    }

    private fun newFileName(): String {
        val time = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT)
            .format(LocalDateTime.now())
        return "coloring-page-$time.png"
    }
}

/** The address of [file] for another app, which still needs to be given access. */
internal fun addressOf(file: File, context: Context): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)

/** The content of a PNG file with [image]. */
internal fun pngOf(image: Bitmap): ByteArray = ByteArrayOutputStream().also { writePng(image, it) }.toByteArray()

private fun writePng(image: Bitmap, output: OutputStream) {
    val ignoredByPng = 100
    if (!image.compress(Bitmap.CompressFormat.PNG, ignoredByPng, output)) {
        throw IOException("Cannot write the image")
    }
}
