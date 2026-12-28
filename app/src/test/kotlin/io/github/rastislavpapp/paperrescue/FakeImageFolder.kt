/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val AUTHORITY = "test.folders"

/** Stands in for the phone's storage with one folder in it. Behaves like Android's own, also when things go wrong. */
class FakeImageFolder : DocumentsProvider() {

    private val files: File = Files.createTempDirectory("image-folder").toFile()

    /** Changes when the folder is moved, which makes the old address useless. */
    @Volatile
    private var place = "Pictures/Paper Rescue"

    /** What the system folder picker returns for this folder. */
    val address: Uri get() = DocumentsContract.buildTreeDocumentUri(AUTHORITY, place)

    /** Creating, changing and deleting files fails. */
    @Volatile
    var refusesWrites = false

    /** Deleting the files with these names fails. */
    @Volatile
    var refusesToDelete = emptySet<String>()

    /** Runs after each file is deleted, before the app hears of it. */
    @Volatile
    var afterDeleting: () -> Unit = {}

    /** Opening or listing anything fails. */
    @Volatile
    var unreachable = false

    /** Android lists a folder as empty, without an error, when the storage under it cannot be read. */
    @Volatile
    var looksEmpty = false

    /** Renaming a file to this name fails, as if the app was stopped just before. */
    @Volatile
    var failsToRenameTo: String? = null

    /** While this is set, everything the app asks of the folder waits for it. */
    @Volatile
    private var answersAfter: CountDownLatch? = null

    /**
     * Runs [action] while the folder does not answer the app. For what the user does before background work ends, which
     * can otherwise end first. The [action] must not use the folder on its own thread.
     */
    fun withoutAnswering(action: () -> Unit) {
        val done = CountDownLatch(1)
        answersAfter = done
        try {
            action()
        } finally {
            answersAfter = null
            done.countDown()
        }
    }

    val names: Set<String> get() = files.list()!!.toSet()

    fun bytes(name: String): ByteArray = File(files, name).readBytes()

    fun gain(name: String, content: ByteArray) = File(files, name).writeBytes(content)

    fun gain(name: String, image: Bitmap) =
        File(files, name).outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }

    fun lose(name: String) = check(File(files, name).delete()) { "No $name" }

    fun rename(name: String, newName: String) = check(File(files, name).renameTo(File(files, newName)))

    fun move() {
        place = "Elsewhere/Paper Rescue"
    }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor {
        // Finds the file first: a cursor left open by the exception would leak.
        val file = fileFor(documentId)
        return MatrixCursor(projection ?: COLUMNS).apply { addFile(documentId, file) }
    }

    override fun queryChildDocuments(parentId: String, projection: Array<String>?, sortOrder: String?): Cursor {
        val folder = fileFor(parentId)
        val children = MatrixCursor(projection ?: COLUMNS)
        if (!looksEmpty) folder.listFiles()!!.forEach { children.addFile("$place/${it.name}", it) }
        return children
    }

    private fun MatrixCursor.addFile(id: String, file: File) {
        val row = newRow()
        columnNames.forEach {
            row.add(
                it,
                when (it) {
                    Document.COLUMN_DOCUMENT_ID -> id
                    Document.COLUMN_DISPLAY_NAME -> file.name
                    Document.COLUMN_MIME_TYPE -> typeOf(file)
                    Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                    Document.COLUMN_SIZE -> file.length()
                    else -> null
                }
            )
        }
    }

    private fun typeOf(file: File) = when {
        file.isDirectory -> Document.MIME_TYPE_DIR
        file.extension == "png" -> "image/png"
        file.extension == "jpg" -> "image/jpeg"
        file.extension == "json" -> "application/json"
        else -> "application/octet-stream"
    }

    override fun createDocument(parentId: String, mimeType: String, name: String): String {
        checkWritable()
        val file = unusedFile(fileFor(parentId), name)
        file.createNewFile()
        return "$place/${file.name}"
    }

    override fun renameDocument(documentId: String, name: String): String {
        checkWritable()
        val before = fileFor(documentId)
        check(name != failsToRenameTo) { "Failed to rename to $name" }
        val after = unusedFile(files, name)
        check(before.renameTo(after))
        return "$place/${after.name}"
    }

    /** Android picks another name by itself when one is taken. */
    private fun unusedFile(folder: File, name: String): File {
        val wanted = File(name)
        return generateSequence(1) { it + 1 }
            .map { File(folder, "${wanted.nameWithoutExtension} ($it).${wanted.extension}") }
            .let { sequenceOf(File(folder, name)) + it }
            .first { !it.exists() }
    }

    override fun deleteDocument(documentId: String) {
        checkWritable()
        val file = fileFor(documentId)
        check(file.name !in refusesToDelete && file.delete()) { "Cannot delete ${file.name}" }
        afterDeleting()
    }

    override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") checkWritable()
        return ParcelFileDescriptor.open(fileFor(id), ParcelFileDescriptor.parseMode(mode))
    }

    private fun checkWritable() = check(!refusesWrites) { "Read-only" }

    private fun fileFor(id: String): File {
        answersAfter?.await(10, TimeUnit.SECONDS)
        val file = if (id == place) files else File(files, id.removePrefix("$place/"))
        if (unreachable || !id.startsWith(place) || !file.exists()) throw FileNotFoundException("Missing file for $id")
        return file
    }

    override fun isChildDocument(parentId: String, documentId: String) = documentId.startsWith(parentId)
    override fun queryRoots(projection: Array<String>?): Cursor = MatrixCursor(arrayOf())
    override fun onCreate() = true

    companion object {
        private val COLUMNS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)

        fun install(): FakeImageFolder {
            val info = ProviderInfo().apply {
                authority = AUTHORITY
                exported = true
                grantUriPermissions = true
                readPermission = Manifest.permission.MANAGE_DOCUMENTS
                writePermission = Manifest.permission.MANAGE_DOCUMENTS
            }
            val folder = Robolectric.buildContentProvider(FakeImageFolder::class.java).create(info).get()
            // Takes over the address.
            Robolectric.buildContentProvider(OldQueries::class.java).create(info).get().folder = folder
            return folder
        }
    }
}

/** Robolectric still queries in the way of old Android versions, which DocumentsProvider refuses. */
class OldQueries : ContentProvider() {

    lateinit var folder: DocumentsProvider

    override fun query(uri: Uri, columns: Array<String>?, s: String?, a: Array<String>?, order: String?): Cursor? =
        folder.query(uri, columns, Bundle.EMPTY, null)

    override fun call(method: String, arg: String?, extras: Bundle?) = folder.call(method, arg, extras)
    override fun openFile(uri: Uri, mode: String) = folder.openFile(uri, mode)
    override fun getType(uri: Uri) = folder.getType(uri)
    override fun onCreate() = true
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
}
