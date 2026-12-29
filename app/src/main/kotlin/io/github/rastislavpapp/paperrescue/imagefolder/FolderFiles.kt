/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.imagefolder

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import java.io.FileDescriptor
import java.io.IOException
import java.io.OutputStream
import java.io.SyncFailedException

private const val TAG = "PaperRescue"

/** The image folder is gone, or the app may not read it (anymore). This says nothing about what is in it. */
class FolderUnreachable(cause: Exception? = null) : IOException("Cannot read the image folder", cause)

/** [size] is in bytes, or null if the storage does not tell. */
internal class FolderFile(val name: String, val uri: Uri, val type: String, val modified: Long, val size: Long?) {

    /**
     * Hidden files do not count as images. A dot hides a file, and Android also puts one before the names of images in
     * the trash.
     */
    val isImage: Boolean get() = type.startsWith("image/") && !name.startsWith(".")
}

/** Plain file operations in the picked folder, through the system's Storage Access Framework. */
internal class FolderFiles(private val resolver: ContentResolver, private val address: Uri) {

    private val folder = DocumentsContract.buildDocumentUriUsingTree(
        address, DocumentsContract.getTreeDocumentId(address)
    )

    /** Everything directly in the folder, by name. */
    fun list(): Map<String, FolderFile> = reading {
        // A missing folder can be listed as an empty one, so first ask about the folder itself.
        if (query(folder).singleOrNull()?.type != Document.MIME_TYPE_DIR) throw FolderUnreachable()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            address, DocumentsContract.getTreeDocumentId(address)
        )
        query(children).filter { it.type != Document.MIME_TYPE_DIR }.associateBy { it.name }
    }

    fun read(file: FolderFile): ByteArray = reading {
        val input = resolver.openInputStream(file.uri) ?: throw FolderUnreachable()
        input.use { it.readBytes() }
    }

    /** Whether the file holds exactly [content]. False if it cannot be read, or its size is unknown. */
    fun holds(file: FolderFile, content: Content): Boolean {
        if (file.size != content.size) return false
        return try {
            resolver.openInputStream(file.uri)?.use(content::isSameAs) ?: false
        } catch (e: Exception) {
            // Storing the image twice is better than not at all.
            Log.w(TAG, "Cannot compare with ${file.name}", e)
            false
        }
    }

    /** Creates a file with all of its content, or none at all. */
    fun create(name: String, write: (OutputStream) -> Unit): Uri {
        // Any other type could make the system add an ending to the name.
        val file = DocumentsContract.createDocument(resolver, folder, "application/octet-stream", name)
            ?: throw IOException("Cannot create $name")
        try {
            if (query(file).single().name != name) throw IOException("$name is taken")
            val opened = resolver.openFileDescriptor(file, "w") ?: throw IOException("Cannot write $name")
            ParcelFileDescriptor.AutoCloseOutputStream(opened).use {
                write(it)
                waitUntilStored(it.fd)
            }
        } catch (e: Exception) {
            deleteIfPossible(file)
            throw e
        }
        return file
    }

    /** The system picks a similar name if this one is taken, so check the name of the result. */
    fun rename(file: Uri, name: String): FolderFile =
        query(DocumentsContract.renameDocument(resolver, file, name) ?: file).single()

    fun delete(file: Uri) {
        if (!DocumentsContract.deleteDocument(resolver, file)) throw IOException("Cannot delete $file")
    }

    fun deleteIfPossible(file: Uri) {
        try {
            delete(file)
        } catch (_: Exception) {
            // The next look at the folder tries again.
        }
    }

    private fun waitUntilStored(file: FileDescriptor) {
        try {
            file.sync()
        } catch (_: SyncFailedException) {
            // Not every kind of storage can say.
        }
    }

    private fun query(uri: Uri): List<FolderFile> {
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_SIZE
        )
        val rows = resolver.query(uri, columns, null, null, null) ?: throw FolderUnreachable()
        return rows.use {
            val incomplete = it.extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
                it.extras.getString(DocumentsContract.EXTRA_ERROR) != null
            if (incomplete) throw FolderUnreachable()
            buildList {
                while (it.moveToNext()) {
                    val file = DocumentsContract.buildDocumentUriUsingTree(address, it.getString(0))
                    val size = if (it.isNull(4)) null else it.getLong(4)
                    add(FolderFile(it.getString(1), file, it.getString(2).orEmpty(), it.getLong(3), size))
                }
            }
        }
    }

    /** Reading can fail in many ways, depending on the storage. None of them means that files are gone. */
    private fun <T> reading(work: () -> T): T = try {
        work()
    } catch (e: FolderUnreachable) {
        throw e
    } catch (e: Exception) {
        throw FolderUnreachable(e)
    }
}
