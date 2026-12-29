/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Exact copies of the images the user opened. Access to a shared or picked image can end at any time, so the app
 * works from its own copy. A photo that the user takes for the app needs no copy, as the camera app stores it here.
 */
class OriginalCopies(private val context: Context) {

    private val folder = File(context.cacheDir, "originals").apply {
        // Whatever is here was left by an earlier run of the app.
        deleteRecursively()
        mkdirs()
    }

    /** A place for the copy of [image], still empty. */
    fun prepare(image: Uri) = OriginalCopy(context, image, File(folder, UUID.randomUUID().toString()))

    /** A place for a photo that the user is about to take. The camera app writes it to [addressForCamera]. */
    fun prepareForPhoto() = OriginalCopy(context, image = null, File(folder, "${UUID.randomUUID()}.jpg"))

    /** Where another app can write [photo], once it is given access. */
    fun addressForCamera(photo: OriginalCopy): Uri = addressOf(photo.file, context)
}

/**
 * The app's own copy of [image], in [file]. The file is complete once [make] returns. Call [delete] once nothing needs
 * it anymore.
 *
 * For a photo from the camera, [image] is null: the camera app writes [file] itself, so there is nothing to copy.
 */
class OriginalCopy(private val context: Context, private val image: Uri?, val file: File) {

    /** The file name the image came with, if any. */
    var name: String? = null
        private set

    /** Set by [delete], which can come while [make] is still at work. */
    private var deleted = false

    @Volatile
    private var made = false

    /** Copies the image, once however often it is called: a shared image and its coloring page use the same copy. */
    fun make() {
        if (made || image == null) return
        name = nameOf(image)
        val input = context.contentResolver.openInputStream(image) ?: throw IOException("Cannot read $image")
        input.use { from ->
            val output = synchronized(this) {
                if (deleted) throw IOException("The copy of $image is no longer needed")
                file.outputStream()
            }
            output.use { from.copyTo(it) }
        }
        // Deleted while copying: what the copy wrote since must go too.
        synchronized(this) { if (deleted) file.delete() }
        made = true
    }

    fun delete() = synchronized(this) {
        deleted = true
        file.delete()
    }

    /** Tells the copies apart, so that the screens showing them have keys of their own. */
    override fun toString() = "OriginalCopy(${file.name})"

    /** Any app can share an image, so a wrong answer only costs the name. */
    private fun nameOf(image: Uri): String? = try {
        context.contentResolver.query(image, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: RuntimeException) {
        null
    }
}
