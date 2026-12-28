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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rastislavpapp.paperrescue.common.ImageExporter
import io.github.rastislavpapp.paperrescue.common.ImageLoader
import io.github.rastislavpapp.paperrescue.common.OriginalCopies
import io.github.rastislavpapp.paperrescue.common.OriginalCopy
import io.github.rastislavpapp.paperrescue.common.PageProgress
import io.github.rastislavpapp.paperrescue.common.toColoringPage
import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents
import io.github.rastislavpapp.paperrescue.imagefolder.FolderUnreachable
import io.github.rastislavpapp.paperrescue.imagefolder.ImageFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/** More pixels would not show on paper. */
private const val A4_LONG_SIDE_AT_300_DPI = 3508

sealed interface Screen {
    data object Start : Screen

    /**
     * A new coloring page made from [original], not in the image folder until the user keeps it. [copy] is the app's
     * copy of the original, which goes once the screen closes.
     */
    data class Result(val original: Uri, val copy: OriginalCopy) : Screen

    data object Collections : Screen
    data object AllImages : Screen
    data class Collection(val id: String) : Screen

    /** An image in the image folder, by file name. */
    data class Kept(val name: String) : Screen
}

/** An image the user adds to a collection. */
sealed interface ImageToAdd {
    /** One in the image folder, by file name. */
    data class InFolder(val name: String) : ImageToAdd

    /** The new coloring page of [result], which is kept first. */
    class NewColoringPage(val result: Screen.Result, val image: Bitmap) : ImageToAdd
}

/** What the user is asked to confirm. [collections] are the names of those that lose an image. */
class Deletion(val images: Set<String>, val collections: List<String>)

/**
 * Runs the app behind its screens: knows which [screens] are open, and does what the user asks for on them, such as
 * making a coloring page, keeping it or changing a collection.
 *
 * [MainActivity] shows what the properties here say, and calls the functions when the user does something. Sharing and
 * changes in the image folder run in the background, one at a time, with [busy] set meanwhile. If one fails, [message]
 * says so. If there is no image folder yet, the user is asked to pick one, and then the work goes on.
 *
 * It stays when Android recreates the activity, so turning the phone does not lose the image.
 */
class MainViewModel(
    private val context: Application,
    private val imageFolder: ImageFolder,
    private val originalCopies: OriginalCopies
) : ViewModel() {

    private var _screens by mutableStateOf(listOf<Screen>(Screen.Start))

    /** The open screens, the visible one last. */
    var screens: List<Screen>
        get() = _screens
        private set(value) {
            val closed = (_screens - value.toSet()).filterIsInstance<Screen.Result>()
            closed.forEach { release(it.copy) }
            keptResults -= closed
            _screens = value
        }

    val screen: Screen get() = screens.last()

    /**
     * The screens Back goes through. A shared image hides the start screen below it, so that Back leaves the app for
     * the one that shared the image.
     */
    val backStack: List<Screen> get() = if (openedByShare) screens.drop(1) else screens

    /** The file names of the results on screen that are in the image folder now. */
    private var keptResults by mutableStateOf(mapOf<Screen.Result, String>())

    /** The name of [result] in the image folder, once the user has kept it. */
    fun keptAs(result: Screen.Result): String? = keptResults[result]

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

    /** True while an image another app shared is on screen, see [backStack]. */
    var openedByShare = false
        private set

    private var sharedImageHandled = false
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
        if (image == null) {
            message = R.string.open_failed
        } else {
            openedByShare = true
            open(image)
        }
    }

    /** Makes a coloring page of [original]. Its screen converts it, see [imageFactory]. */
    fun open(original: Uri) {
        screens = listOf(Screen.Start, Screen.Result(original, originalCopies.prepare()))
    }

    /** Closes the screen on top. */
    fun back() {
        choosingCollection = false
        deletion = null
        if (screens.size > 1) screens = screens.dropLast(1)
    }

    override fun onCleared() = screens.filterIsInstance<Screen.Result>().forEach { release(it.copy) }

    /** Once its screen closes, a copy is not needed in the cache. It may still be on its way to the folder. */
    private fun release(copy: OriginalCopy) {
        val work = folderWork
        if (work == null) copy.delete() else work.invokeOnCompletion { copy.delete() }
    }

    /** Keeps the coloring page and its original, in no collection. */
    fun save(coloringPage: ImageToAdd.NewColoringPage) = withFolder(R.string.save_failed) {
        keep(coloringPage)
        message = R.string.saved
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

    fun addTo(collection: String, image: ImageToAdd) = add(image) { imageFolder.add(it, collection) }

    fun addToNewCollection(name: String, image: ImageToAdd) {
        if (name.isNotBlank()) add(image) { imageFolder.createCollection(name.trim(), firstImage = it) }
    }

    private fun add(image: ImageToAdd, addByName: suspend (name: String) -> Unit) {
        choosingCollection = false
        withFolder(R.string.add_failed) {
            addByName(
                when (image) {
                    is ImageToAdd.InFolder -> image.name
                    is ImageToAdd.NewColoringPage -> keep(image)
                }
            )
            message = R.string.added
        }
    }

    /** Puts the coloring page in the image folder, once however often it is asked. Returns its name there. */
    private suspend fun keep(coloringPage: ImageToAdd.NewColoringPage): String {
        val result = coloringPage.result
        keptAs(result)?.let { return it }
        val name = imageFolder.keep(coloringPage.image, result.copy).name
        if (result in screens) keptResults += result to name
        return name
    }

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

    /** Opens an image from the image folder. If it is open already, goes back to it: a screen is never open twice. */
    fun openKept(name: String) {
        if (contents.image(name) == null) return
        val kept = Screen.Kept(name)
        screens = screens.takeWhile { it != kept } + kept
    }

    /** Makes the view model that prepares the image [screen] shows, or null if it shows none. */
    fun imageFactory(screen: Screen): ViewModelProvider.Factory? = when (screen) {
        is Screen.Result -> ImageViewModel.factory(onFailed = { couldNotOpen(screen) }) { report ->
            report(PageProgress())
            screen.copy.copyFrom(screen.original)
            val copy = Uri.fromFile(screen.copy.file)
            toColoringPage(ImageLoader.load(context, copy, maxSide = A4_LONG_SIDE_AT_300_DPI), report)
        }
        is Screen.Kept -> {
            val file = contents.image(screen.name)?.uri
            ImageViewModel.factory(onFailed = { couldNotOpen(screen) }) {
                val uri = file ?: throw FileNotFoundException(screen.name)
                ImageLoader.load(context, uri, maxSide = A4_LONG_SIDE_AT_300_DPI)
            }
        }
        else -> null
    }

    private fun couldNotOpen(screen: Screen) {
        if (screen is Screen.Result) openedByShare = false
        screens = screens.filter { it != screen }
        message = R.string.open_failed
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
        attempt(R.string.share_failed) { ImageExporter.share(context, image) }
    }

    /** Shares an image from the image folder, exactly as it is there. */
    fun shareKept(name: String) {
        val file = contents.image(name) ?: return
        whileBusy {
            attempt(R.string.share_failed) { ImageExporter.share(context, file.uri, file.name, file.type) }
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
            Screen.Start, is Screen.Result -> false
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
        inBackground(work) ?: null.also { message = failure }

    companion object {
        fun of(app: PaperRescueApp) = MainViewModel(app, app.imageFolder, app.originalCopies)

        /** Android hands the factory the app only as an Application, which this app always is. */
        val Factory = viewModelFactory {
            initializer { of(this[APPLICATION_KEY] as PaperRescueApp) }
        }
    }
}

private val NOTHING = FolderContents(emptyList(), emptyList())
