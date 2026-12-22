/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import org.robolectric.Robolectric
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Stands in for the phone's gallery. */
class FakeGallery : ContentProvider() {

    private val inserted = AtomicInteger()

    val saved: Int get() = inserted.get()

    @Volatile
    var refuses = false

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        if (refuses) null else ContentUris.withAppendedId(uri, inserted.incrementAndGet().toLong())

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(
            File.createTempFile("saved", ".png", context!!.cacheDir),
            ParcelFileDescriptor.parseMode(mode)
        )

    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 1
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 1
    override fun getType(uri: Uri) = "image/png"
    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null

    companion object {
        fun install(): FakeGallery =
            Robolectric.setupContentProvider(FakeGallery::class.java, MediaStore.AUTHORITY)
    }
}
