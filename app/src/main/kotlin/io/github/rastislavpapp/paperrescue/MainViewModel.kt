/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.rastislavpapp.paperrescue.coloringpage.toColoringPage
import io.github.rastislavpapp.paperrescue.common.ImageExporter
import io.github.rastislavpapp.paperrescue.common.ImageLoader
import io.github.rastislavpapp.paperrescue.common.OriginalCopy
import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents
import io.github.rastislavpapp.paperrescue.imagefolder.FolderUnreachable
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "PaperRescue"

/** More pixels would not show on paper. */
private const val A4_LONG_SIDE_AT_300_DPI = 3508

sealed interface Screen {
    data object Start : Screen
    data object Converting : Screen

    /** A new coloring page, not in the image folder until the user keeps it. */
    class Result(val image: Bitmap, val original: OriginalCopy) : Screen {
        /** Set once it is in the image folder, so that it is kept only once. */
        var kept: KeptImage? = null
    }

    data object Collections : Screen
    data object AllImages : Screen
    data class Collection(val id: String) : Screen

    /** An image in the image folder, by file name. [image] is null while it is being opened. */
    data class Kept(val name: String, val image: Bitmap? = null) : Screen
}

/** What the user is asked to confirm. [collections] are the names of those that lose an image. */
class Deletion(val images: Set<String>, val collections: List<String>)

/** Holds what is on screen, so that turning the phone does not lose the image. */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val imageFolder = (application as PaperRescueApp).imageFolder
    private val originalCopies = (application as PaperRescueApp).originalCopies

    /** The open screens, the visible one last. */
    private var screens by mutableStateOf(listOf<Screen>(Screen.Start))

    val screen: Screen get() = screens.last()

    /** The image folder at the last look. */
    val contents: FolderContents get() = imageFolder.contents ?: NOTHING

    /** A short message to show once, then clear with [messageShown]. */
    @get:StringRes
    var message by mutableStateOf<Int?>(null)
        private set

    /** True while an image is being prepared for sharing, or something changes in the image folder. */
    var busy by mutableStateOf(false)
        private set

    /** True when the system folder picker should open. Call [folderPickerOpened], then [folderPicked]. */
    var folderNeeded by mutableStateOf(false)
        private set

    /** False if there was a folder already: a new, empty one in its place would hide that it was moved. */
    val suggestNewFolder: Boolean get() = !imageFolder.wasPicked

    /** True while the user chooses a collection for the image on screen. */
    var choosingCollection by mutableStateOf(false)
        private set

    /** Set while the user is asked whether to delete images. */
    var deletion by mutableStateOf<Deletion?>(null)
        private set

    /** True when another app shared the image, so Back returns to that app. */
    var openedByShare = false
        private set

    private var sharedImageHandled = false
    private var conversion: Job? = null
    private var folderWork: Job? = null

    /** What to do once the user has picked a folder. */
    private var waitingForFolder: FolderTask? = null

    private class FolderTask(
        @param:StringRes val failure: Int,
        val afterPicking: suspend () -> Unit
    )

    /** Opens an image shared from another app. Later calls do nothing: the intent outlives a rotation. */
    fun openSharedImage(image: Uri?) {
        if (sharedImageHandled) return
        sharedImageHandled = true
        openedByShare = true
        if (image == null) message = R.string.open_failed else open(image)
    }

    fun open(image: Uri) {
        conversion?.cancel()
        deleteUnusedCopy()
        screens = listOf(Screen.Start, Screen.Converting)
        val original = originalCopies.prepare()
        conversion = viewModelScope.launch {
            var result: Screen.Result? = null
            try {
                val coloringPage = attempt(R.string.open_failed) {
                    original.copyFrom(image)
                    val copy = Uri.fromFile(original.file)
                    toColoringPage(ImageLoader.load(getApplication(), copy, maxSide = A4_LONG_SIDE_AT_300_DPI))
                }
                result = coloringPage?.let { Screen.Result(it, original) }
                screens = listOfNotNull(Screen.Start, result)
            } finally {
                if (result == null) original.delete()
            }
        }
    }

    /** Closes the screen on top. */
    fun back() {
        conversion?.cancel()
        deleteUnusedCopy()
        choosingCollection = false
        deletion = null
        if (screens.size > 1) screens = screens.dropLast(1)
    }

    override fun onCleared() = deleteUnusedCopy()

    /** Once the result closes, its original is not needed in the cache. It may still be on its way to the folder. */
    private fun deleteUnusedCopy() {
        val original = (screen as? Screen.Result)?.original ?: return
        val work = folderWork
        if (work == null) original.delete() else work.invokeOnCompletion { original.delete() }
    }

    /** Keeps the new coloring page and its original, in no collection. */
    fun save() {
        val result = screen as? Screen.Result ?: return
        withFolder(R.string.save_failed) {
            keep(result)
            message = R.string.saved
        }
    }

    /** Asks for a collection for the image on screen. The answer goes to [addTo] or [addToNewCollection]. */
    fun chooseCollection() {
        val asking = screen
        withFolder(R.string.add_failed) {
            imageFolder.refresh()
            choosingCollection = screen === asking
        }
    }

    fun cancelChoosing() {
        choosingCollection = false
    }

    fun addTo(collection: String) = addImageOnScreen { imageFolder.add(it, collection) }

    fun addToNewCollection(name: String) {
        if (name.isNotBlank()) addImageOnScreen { imageFolder.createCollection(name.trim(), firstImage = it) }
    }

    private fun addImageOnScreen(add: suspend (image: String) -> Unit) {
        val adding = screen
        choosingCollection = false
        withFolder(R.string.add_failed) {
            when (adding) {
                is Screen.Result -> add(keep(adding).name)
                is Screen.Kept -> add(adding.name)
                else -> return@withFolder
            }
            message = R.string.added
        }
    }

    private suspend fun keep(result: Screen.Result): KeptImage =
        imageFolder.keep(result.image, result.original, result.kept).also { result.kept = it }

    fun openCollections() = withFolder(R.string.folder_unreachable) {
        imageFolder.refresh()
        screens = screens + Screen.Collections
    }

    fun openAllImages() {
        screens = screens + Screen.AllImages
    }

    fun openCollection(collection: String) {
        screens = screens + Screen.Collection(collection)
    }

    /** Opens an image from the image folder. */
    fun openKept(name: String) {
        val file = contents.image(name) ?: return
        val opening = Screen.Kept(name)
        screens = screens + opening
        viewModelScope.launch {
            val image = attempt(R.string.open_failed) {
                ImageLoader.load(getApplication(), file.uri, maxSide = A4_LONG_SIDE_AT_300_DPI)
            }
            screens = if (image == null) {
                screens.filter { it !== opening }
            } else {
                screens.map { if (it === opening) opening.copy(image = image) else it }
            }
        }
    }

    fun createCollection(name: String) {
        if (name.isNotBlank()) withFolder(R.string.change_failed) { imageFolder.createCollection(name.trim()) }
    }

    fun renameCollection(collection: String, name: String) {
        if (name.isBlank()) return
        withFolder(R.string.change_failed) { imageFolder.renameCollection(collection, name.trim()) }
    }

    fun deleteCollection(collection: String) =
        withFolder(R.string.change_failed) { imageFolder.deleteCollection(collection) }

    fun removeFromCollection(collection: String, images: Set<String>) =
        withFolder(R.string.change_failed) { imageFolder.removeFromCollection(collection, images) }

    /** Asks before deleting. The answer goes to [confirmDeletion] or [cancelDeletion]. */
    fun askToDelete(images: Set<String>) {
        deletion = Deletion(
            images,
            contents.collections.filter { it.images.any(images::contains) }.map { it.name }
        )
    }

    fun cancelDeletion() {
        deletion = null
    }

    fun confirmDeletion() {
        val images = deletion?.images ?: return
        deletion = null
        // Another folder can have other images under the same names, so there the user has to ask again.
        withFolder(R.string.delete_failed, afterPicking = imageFolder::refresh) { imageFolder.deleteImages(images) }
    }

    fun share(image: Bitmap) = whileBusy {
        attempt(R.string.share_failed) { ImageExporter.share(getApplication(), image) }
    }

    /** Shares an image from the image folder, exactly as it is there. */
    fun shareKept(name: String) {
        val file = contents.image(name) ?: return
        whileBusy {
            attempt(R.string.share_failed) { ImageExporter.share(getApplication(), file.uri, file.name, file.type) }
        }
    }

    /** Call when the user comes back to the app, as other apps can change the image folder. */
    fun refresh() {
        // While the folder picker is open, its answer comes next.
        if (busy || waitingForFolder != null || screens.none { it.showsFolder }) return
        viewModelScope.launch {
            try {
                imageFolder.refresh()
                closeScreensOfMissing()
            } catch (e: FolderUnreachable) {
                Log.w(TAG, "The image folder is gone", e)
                deletion = null
                choosingCollection = false
                screens = screens.filter { !it.showsFolder }
                message = R.string.folder_unreachable
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot refresh", e)
            }
        }
    }

    private val Screen.showsFolder: Boolean
        get() = when (this) {
            Screen.Start, Screen.Converting, is Screen.Result -> false
            Screen.Collections, Screen.AllImages, is Screen.Collection, is Screen.Kept -> true
        }

    private fun closeScreensOfMissing() {
        screens = screens.filter {
            when (it) {
                is Screen.Collection -> contents.collection(it.id) != null
                is Screen.Kept -> contents.image(it.name) != null
                else -> true
            }
        }
    }

    fun folderPickerOpened() {
        folderNeeded = false
    }

    /** Goes on with what needed the folder. [folder] is null if the user picked none, and then nothing happens. */
    fun folderPicked(folder: Uri?) {
        val task = waitingForFolder
        waitingForFolder = null
        folderNeeded = false
        if (folder == null) return
        startFolderWork(task?.failure ?: R.string.folder_unreachable, onUnreachable = {
            message = R.string.folder_unreachable
        }) {
            imageFolder.use(folder)
            // Without a task, Android closed the app while the picker was open, and the image is gone with it.
            if (task == null) message = R.string.folder_picked_late else task.afterPicking()
        }
    }

    /**
     * Runs [work], which uses the image folder. If the folder cannot be read, asks for one and then runs [afterPicking],
     * by default the same work again.
     */
    private fun withFolder(
        @StringRes failure: Int,
        afterPicking: (suspend () -> Unit)? = null,
        work: suspend () -> Unit
    ) = startFolderWork(failure, onUnreachable = {
        waitingForFolder = FolderTask(failure, afterPicking ?: work)
        folderNeeded = true
    }, work)

    private fun startFolderWork(@StringRes failure: Int, onUnreachable: () -> Unit, work: suspend () -> Unit) {
        val started = whileBusy {
            try {
                // Goes on when the user leaves the app right after asking for it.
                withContext(NonCancellable) { work() }
                closeScreensOfMissing()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FolderUnreachable) {
                Log.w(TAG, "No image folder", e)
                onUnreachable()
            } catch (e: Exception) {
                Log.w(TAG, "Failed", e)
                message = failure
            }
        }
        if (started != null) folderWork = started
    }

    fun show(@StringRes text: Int) {
        message = text
    }

    fun messageShown() {
        message = null
    }

    /** Returns null, without doing [work], if something else is still going on. */
    private fun whileBusy(work: suspend () -> Unit): Job? {
        if (busy) return null
        busy = true
        return viewModelScope.launch {
            try {
                work()
            } finally {
                busy = false
            }
        }
    }

    /** Runs [work] in the background. If it fails, shows [failure] and returns null. */
    private suspend fun <T : Any> attempt(@StringRes failure: Int, work: () -> T): T? =
        try {
            withContext(Dispatchers.IO) { work() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Cancelled work can still fail, but nobody is waiting for it anymore.
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Failed", e)
            message = failure
            null
        }
}

private val NOTHING = FolderContents(emptyList(), emptyList())
