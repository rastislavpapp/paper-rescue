/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.imagefolder

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.rastislavpapp.paperrescue.common.OriginalCopy
import io.github.rastislavpapp.paperrescue.common.pngOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

private const val TAG = "PaperRescue"
private const val ADDRESS = "address"

private const val LIST = "collections.json"
private const val NEW_LIST = "collections.json.tmp"
private const val DAMAGED_LIST = "collections-damaged"

/** An image under a name like this is not complete. */
private const val NEW_IMAGE_START = "paper-rescue-"
private const val NEW_IMAGE_END = ".tmp"

/** An image in the image folder. [name] is its file name. [original] is set for a coloring page whose original exists. */
data class KeptImage(
    val name: String,
    val uri: Uri,
    val type: String,
    val modified: Long,
    val original: String?,
    val isOriginal: Boolean
)

/** The [name] of an image in the image folder. [wasThere] is true if it was there before, so nothing was stored. */
class KeptFile(val name: String, val wasThere: Boolean)

/**
 * The names that a coloring page and its original have in the image folder. [wereThere] is true if both were there
 * before, so that nothing was stored.
 */
class KeptFiles(val coloringPage: String, val original: String, val wereThere: Boolean)

/** What was in the image folder at the last look. [images] is "All images", newest first. */
class FolderContents(val images: List<KeptImage>, val collections: List<ImageCollection>) {

    private val byName = images.associateBy { it.name }

    /** "Originals": every image that a coloring page was made from, newest first. */
    val originals: List<KeptImage> = images.filter { it.isOriginal }

    fun image(name: String): KeptImage? = byName[name]
    fun collection(id: String): ImageCollection? = collections.find { it.id == id }
    fun imagesIn(collection: ImageCollection): List<KeptImage> = collection.images.mapNotNull(::image)

    /** The cover the user set, otherwise the first image. Null for an empty collection. */
    fun coverOf(collection: ImageCollection): KeptImage? =
        collection.chosenCover?.let(::image) ?: imagesIn(collection).firstOrNull()
}

/**
 * Keeps the user's images and collections, in the one folder on the phone that the user picked. Everything that adds,
 * changes or deletes them goes through here, and [contents] shows the result.
 *
 * The images are ordinary files, and the list of collections is a file beside them. So other apps can change them at any
 * time, and every operation starts by looking at the folder again. ADR 0002 in `docs/adr` says why it works this way.
 *
 * All operations throw [FolderUnreachable], without changing anything, when there is no folder or it cannot be read.
 * There is one instance for the whole app, and it does one thing at a time.
 */
class ImageFolder(private val context: Context) {

    private val settings = context.getSharedPreferences("image_folder", Context.MODE_PRIVATE)
    private val oneAtATime = Mutex()

    /** Null before the first look at the folder. */
    var contents by mutableStateOf<FolderContents?>(null)
        private set

    /** True even if the folder is gone since. */
    val wasPicked: Boolean get() = settings.contains(ADDRESS)

    /** Makes the folder the user picked the image folder, for good. */
    suspend fun use(address: Uri) = alone {
        val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(address, access)
        } catch (e: SecurityException) {
            throw FolderUnreachable(e)
        }
        settings.edit { putString(ADDRESS, address.toString()) }
    }

    suspend fun refresh() = alone { publish(look()) }

    /** Keeps an image as it is, in no collection. If it is in the folder already, it is not stored again. */
    suspend fun keep(image: OriginalCopy): KeptFile = alone {
        val before = look()
        val content = Content(image.file)
        val there = before.imagesWith(content).firstOrNull()
        val name = there ?: unusedName(image, before.files.keys)
        store(if (there == null) mapOf(name to content) else emptyMap(), before)
        KeptFile(name, wasThere = there != null)
    }

    /**
     * Keeps a coloring page and its original, in no collection. An image that is in the folder already is not stored
     * again, whatever its name there is.
     */
    suspend fun keep(coloringPage: Bitmap, original: OriginalCopy): KeptFiles = alone {
        val before = look()
        val page = Content(pngOf(coloringPage))
        val sameOriginals = before.imagesWith(Content(original.file))
        val samePages = before.imagesWith(page)
        // Prefers two files that belong together, as the folder can hold duplicates from elsewhere.
        val pageOfSame = samePages.find { before.list.originals[it] in sameOriginals }
        val keptPage = pageOfSame ?: samePages.firstOrNull()
        val keptOriginal = pageOfSame?.let(before.list.originals::get) ?: sameOriginals.firstOrNull()

        val taken = before.files.keys
        val names = when {
            keptPage != null -> PairOfNames(keptOriginal ?: unusedName(original, taken), keptPage)
            keptOriginal != null -> PairOfNames(keptOriginal, unusedColoringPageName(keptOriginal, taken))
            else -> unusedNames(original, taken)
        }
        val new = buildMap {
            if (keptOriginal == null) put(names.original, Content(original.file))
            if (keptPage == null) put(names.coloringPage, page)
        }
        store(new, before) {
            val list = before.list.withOriginal(names.coloringPage, names.original)
            if (list != before.list) write(before, list)
        }
        KeptFiles(names.coloringPage, names.original, wereThere = new.isEmpty())
    }

    /** Creates all of the files, by name, and then runs [finish]. If anything fails, none of the files stay. */
    private fun store(new: Map<String, Content>, look: Look, finish: () -> Unit = {}) {
        val created = mutableListOf<Uri>()
        try {
            new.values.forEach { content ->
                created += look.folder.create(newImageName()) { output -> content.open().use { it.copyTo(output) } }
            }
            new.keys.forEachIndexed { i, name ->
                val renamed = look.folder.rename(created[i], name)
                created[i] = renamed.uri
                renamed.checkName(name)
            }
            finish()
        } catch (e: Exception) {
            created.forEach(look.folder::deleteIfPossible)
            throw e
        }
        lookAgain()
    }

    /**
     * Adds the images at the end in the order given, except those that are there already. The collection becomes
     * the last used one, even if all of them were there. Returns how many were added.
     *
     * To move the images, pass the collection they come from as [movedFrom]. Then all of them are taken out of it, in
     * the same change.
     */
    suspend fun add(images: List<String>, collection: String, movedFrom: String? = null): Int {
        var added = 0
        change { now ->
            images.forEach(now::checkExists)
            val before = now.list.collections.withId(collection)
            val new = images - before.images.toSet()
            added = new.size
            val others = (now.list.collections - before).without(images, movedFrom)
            listOf(before.withImages(before.images + new)) + others
        }
        return added
    }

    /** Creates a collection of [images], which are moved there if [movedFrom] is set, as in [add]. */
    suspend fun createCollection(name: String, images: List<String> = emptyList(), movedFrom: String? = null) =
        change { now ->
            images.forEach(now::checkExists)
            val new = ImageCollection(UUID.randomUUID().toString(), name, images)
            listOf(new) + now.list.collections.without(images, movedFrom)
        }

    suspend fun renameCollection(collection: String, name: String) = change { now ->
        now.list.collections.replace(collection) { it.copy(name = name) }
    }

    /** Leaves the images in the folder. */
    suspend fun deleteCollection(collection: String) = change { now ->
        now.list.collections.filter { it.id != collection }
    }

    /** Leaves the images in the folder. */
    suspend fun removeFromCollection(collection: String, images: Set<String>) = change { now ->
        now.list.collections.without(images, collection)
    }

    /** Makes one of the images in the collection its cover. */
    suspend fun setCover(collection: String, image: String) = change { now ->
        now.list.collections.replace(collection) {
            if (image !in it.images) throw NoSuchElementException("$image is not in the collection")
            it.copy(chosenCover = image)
        }
    }

    /** Deletes the files for good. If some cannot be deleted, the others still are. */
    suspend fun deleteImages(images: Set<String>) = alone {
        val before = look()
        images.mapNotNull(before.files::get).forEach { before.folder.deleteIfPossible(it.uri) }
        // This also takes them out of the collections.
        val after = look()
        publish(after)
        val left = images.filter(after.files::containsKey)
        if (left.isNotEmpty()) throw IOException("Cannot delete $left")
    }

    private suspend fun <T> alone(work: () -> T): T =
        withContext(Dispatchers.IO) { oneAtATime.withLock { work() } }

    private suspend fun change(newCollections: (Look) -> List<ImageCollection>) = alone {
        val now = look()
        val changed = now.list.copy(collections = newCollections(now))
        if (changed != now.list) write(now, changed)
        publish(Look(now.folder, now.files, changed))
    }

    private class Look(val folder: FolderFiles, val files: MutableMap<String, FolderFile>, val list: CollectionList) {
        fun checkExists(image: String) {
            if (image !in files) throw FileNotFoundException(image)
        }

        /** The names of the images with exactly this [content]. */
        fun imagesWith(content: Content): List<String> =
            files.values.filter { it.isImage && folder.holds(it, content) }.map { it.name }
    }

    /** Reads the folder, and takes files that are gone out of the list. */
    private fun look(): Look {
        val address = settings.getString(ADDRESS, null) ?: throw FolderUnreachable()
        val folder = FolderFiles(context.contentResolver, address.toUri())
        val files = folder.list().toMutableMap()
        recoverFromCrash(folder, files)

        val saved = readList(folder, files)
        val look = Look(folder, files, saved.only(files.keys))
        if (look.list != saved) {
            try {
                write(look, look.list)
            } catch (e: Exception) {
                Log.w(TAG, "Missing files stay in the stored list until the next look", e)
            }
        }
        return look
    }

    /** Nothing else is writing now, so any unfinished file is a leftover. */
    private fun recoverFromCrash(folder: FolderFiles, files: MutableMap<String, FolderFile>) {
        val newList = files[NEW_LIST]
        if (newList != null && LIST !in files && parse(folder, newList) != null) {
            // Stopped after deleting the old list. The new one was complete by then.
            files[LIST] = folder.rename(newList.uri, LIST).checkName(LIST)
            files -= NEW_LIST
        }
        val leftovers = files.values.filter {
            it.name == NEW_LIST || it.name.startsWith(NEW_IMAGE_START) && it.name.endsWith(NEW_IMAGE_END)
        }
        leftovers.forEach {
            folder.deleteIfPossible(it.uri)
            files -= it.name
        }
    }

    private fun readList(folder: FolderFiles, files: MutableMap<String, FolderFile>): CollectionList {
        val file = files[LIST] ?: return CollectionList()
        parse(folder, file)?.let { return it }

        Log.w(TAG, "Cannot understand $LIST, starting without collections")
        val unused = numbered(DAMAGED_LIST).map { "$it.json" }.first { !files.keys.containsName(it) }
        val renamed = folder.rename(file.uri, unused)
        files -= LIST
        files[renamed.name] = renamed
        return CollectionList()
    }

    private fun parse(folder: FolderFiles, file: FolderFile) = CollectionList.fromJson(folder.read(file).decodeToString())

    /** At every moment there is a complete list in the folder, under one name or the other. */
    private fun write(look: Look, list: CollectionList) {
        val new = look.folder.create(NEW_LIST) { it.write(list.toJson().toByteArray()) }
        val old = look.files[LIST]
        try {
            old?.let { look.folder.delete(it.uri) }
        } catch (e: Exception) {
            look.folder.deleteIfPossible(new)
            throw e
        }
        val renamed = look.folder.rename(new, LIST)
        // There is a list after all, which the look at the folder did not show. That one stays.
        if (old == null && renamed.name != LIST) look.folder.deleteIfPossible(renamed.uri)
        look.files[LIST] = renamed.checkName(LIST)
    }

    private fun FolderFile.checkName(wanted: String): FolderFile {
        if (name != wanted) throw IOException("Got the name $name instead of $wanted")
        return this
    }

    private fun newImageName() = "$NEW_IMAGE_START${UUID.randomUUID()}$NEW_IMAGE_END"

    private fun lookAgain() {
        try {
            publish(look())
        } catch (e: Exception) {
            Log.w(TAG, "The change is stored, but not visible until the next look", e)
        }
    }

    private fun publish(look: Look) {
        contents = FolderContents(
            look.files.values
                .filter { it.isImage }
                .sortedWith(compareByDescending<FolderFile> { it.modified }.thenBy { it.name })
                .map {
                    KeptImage(
                        it.name, it.uri, it.type, it.modified,
                        look.list.originals[it.name], look.list.isOriginal(it.name)
                    )
                },
            look.list.collections
        )
    }
}

private fun List<ImageCollection>.withId(id: String): ImageCollection =
    find { it.id == id } ?: throw NoSuchElementException("No collection $id")

/** Takes [images] out of the collection with the id [from]. Changes nothing if that is null. */
private fun List<ImageCollection>.without(images: Collection<String>, from: String?) =
    if (from == null) this else replace(from) { it.withImages(it.images - images.toSet()) }

private fun List<ImageCollection>.replace(id: String, change: (ImageCollection) -> ImageCollection) =
    withId(id).let { old -> map { if (it === old) change(old) else it } }
