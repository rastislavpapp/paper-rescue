/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.content.ClipData
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import io.github.rastislavpapp.paperrescue.MainActivity
import io.github.rastislavpapp.paperrescue.R
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

object ImageExporter {

    fun saveToGallery(context: Context, image: Bitmap) {
        val gallery = context.contentResolver
        val folder = "${Environment.DIRECTORY_PICTURES}/${context.getString(R.string.app_name)}"
        val file = gallery.insert(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, newFileName())
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, folder)
                // Hides the file from other apps until it is complete.
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        ) ?: throw IOException("The gallery refused a new image")

        try {
            val output = gallery.openOutputStream(file) ?: throw IOException("Cannot write to $file")
            output.use { writePng(image, it) }
            val complete = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            gallery.update(file, complete, null, null)
        } catch (e: Exception) {
            gallery.delete(file, null, null)
            throw e
        }
    }

    fun share(context: Context, image: Bitmap) {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        deleteOldCopies(folder)

        val copy = File(folder, newFileName())
        copy.outputStream().use { writePng(image, it) }
        openShareSheet(context, FileProvider.getUriForFile(context, "${context.packageName}.files", copy))
    }

    /** Android never says when the other app is done reading, so each copy is kept for a day. */
    private fun deleteOldCopies(folder: File) {
        val yesterday = System.currentTimeMillis() - DAY_MILLIS
        folder.listFiles()?.filter { it.lastModified() < yesterday }?.forEach { it.delete() }
    }

    private fun openShareSheet(context: Context, copy: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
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

    private fun writePng(image: Bitmap, output: OutputStream) {
        val ignoredByPng = 100
        if (!image.compress(Bitmap.CompressFormat.PNG, ignoredByPng, output)) {
            throw IOException("Cannot write the image")
        }
    }

    private fun newFileName(): String {
        val time = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT)
            .format(LocalDateTime.now())
        return "coloring-page-$time.png"
    }
}
