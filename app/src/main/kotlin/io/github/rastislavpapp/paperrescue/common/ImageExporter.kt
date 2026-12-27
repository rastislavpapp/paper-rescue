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
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/**
 * Shares an image with another app, which the user picks in the system's share sheet.
 *
 * The other app gets a copy from the cache, never access to the image folder.
 */
object ImageExporter {

    fun share(context: Context, image: Bitmap) =
        share(context, newFileName(), "image/png") { writePng(image, it) }

    /** Shares an exact copy of a file, as the other app has no access to where it is. */
    fun share(context: Context, file: Uri, name: String, type: String) = share(context, name, type) { output ->
        val input = context.contentResolver.openInputStream(file) ?: throw IOException("Cannot read $file")
        input.use { it.copyTo(output) }
    }

    private fun share(context: Context, name: String, type: String, write: (OutputStream) -> Unit) {
        val shared = File(context.cacheDir, "shared").apply { mkdirs() }
        deleteOldCopies(shared)

        // Its own folder, so that it can keep its name.
        val copy = File(File(shared, UUID.randomUUID().toString()).apply { mkdirs() }, name)
        copy.outputStream().use(write)
        openShareSheet(context, FileProvider.getUriForFile(context, "${context.packageName}.files", copy), type)
    }

    /** Android never says when the other app is done reading, so each copy is kept for a day. */
    private fun deleteOldCopies(folder: File) {
        val yesterday = System.currentTimeMillis() - DAY_MILLIS
        folder.listFiles()?.filter { it.lastModified() < yesterday }?.forEach { it.deleteRecursively() }
    }

    private fun openShareSheet(context: Context, copy: Uri, imageType: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = imageType
            putExtra(Intent.EXTRA_STREAM, copy)
            // The share sheet takes its preview from here.
            clipData = ClipData.newRawUri(null, copy)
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

internal fun writePng(image: Bitmap, output: OutputStream) {
    val ignoredByPng = 100
    if (!image.compress(Bitmap.CompressFormat.PNG, ignoredByPng, output)) {
        throw IOException("Cannot write the image")
    }
}
