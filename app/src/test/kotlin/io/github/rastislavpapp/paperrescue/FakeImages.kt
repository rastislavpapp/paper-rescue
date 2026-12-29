/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val AUTHORITY = "test.images"

/** Stands in for the app that an image comes from, such as the photo picker. */
class FakeImages : ContentProvider() {

    private val files = ConcurrentHashMap<Uri, () -> File>()

    fun add(name: String, image: Bitmap): Uri = add(name) { pngOf(image) }

    /** An image file with this [content]. */
    fun add(name: String, content: ByteArray): Uri = add(name) {
        File.createTempFile("image", null, context!!.cacheDir).apply { writeBytes(content) }
    }

    /** Exactly the bytes that the app is given for an image. */
    fun bytes(uri: Uri): ByteArray = files.getValue(uri)().readBytes()

    fun addBroken(name: String): Uri = add(name) { throw FileNotFoundException(name) }

    /** An image that opens only once [SlowImage.finish] is called. */
    fun addSlow(name: String, image: Bitmap): SlowImage = addSlow(name) { pngOf(image) }

    /** An image that fails to open, but only once [SlowImage.finish] is called. */
    fun addSlowAndBroken(name: String): SlowImage = addSlow(name) { throw FileNotFoundException(name) }

    private fun addSlow(name: String, file: () -> File): SlowImage {
        val opened = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val uri = add(name) {
            opened.countDown()
            finished.await(10, TimeUnit.SECONDS)
            file()
        }
        return SlowImage(uri, opened, finished)
    }

    private fun add(name: String, file: () -> File): Uri =
        Uri.parse("content://$AUTHORITY/$name").also { files[it] = file }

    private fun pngOf(image: Bitmap): File =
        File.createTempFile("image", ".png", context!!.cacheDir).apply {
            outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = files[uri] ?: throw FileNotFoundException("$uri")
        return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/png"
    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(u.lastPathSegment)) }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0

    companion object {
        fun install(): FakeImages = Robolectric.setupContentProvider(FakeImages::class.java, AUTHORITY)
    }
}

class SlowImage(val uri: Uri, private val opened: CountDownLatch, private val finished: CountDownLatch) {
    fun awaitOpened() = check(opened.await(10, TimeUnit.SECONDS)) { "The app never opened $uri" }
    fun finish() = finished.countDown()
}
