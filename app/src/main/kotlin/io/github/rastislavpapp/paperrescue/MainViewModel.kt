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
import android.util.Size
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
import io.github.rastislavpapp.paperrescue.common.writePng
import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents
import io.github.rastislavpapp.paperrescue.imagefolder.FolderUnreachable
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection
import io.github.rastislavpapp.paperrescue.imagefolder.ImageFolder
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage
import io.github.rastislavpapp.paperrescue.printing.DocumentToPrint
import io.github.rastislavpapp.paperrescue.printing.ImageToPrint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException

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

/** What the user adds to a collection. */
sealed interface ImagesToAdd {
    /**
     * Images in the image folder, by file name. If [movedFrom] is set, they are moved: taken out of the collection with
     * that id as well.
     */
    data class InFolder(val names: List<String>, val movedFrom: String? = null) : ImagesToAdd

    /** The new coloring page of [result], which is kept first. */
    class NewColoringPage(val result: Screen.Result, val image: Bitmap) : ImagesToAdd
}

/**
 * What the user is asked to choose a collection for: images in the image folder, by file name, or the new coloring page
 * on screen if [images] is null. If [movedFrom] is set, the images are moved from the collection with that id.
 */
data class Choosing(val images: List<String>?, val movedFrom: String? = null) {

    /** The same without images that are gone. Null if there are none left to choose for. */
    fun only(contents: FolderContents): Choosing? {
        val left = images?.filter { contents.image(it) != null } ?: return this
        return if (left.isEmpty()) null else copy(images = left)
    }
}

/**
 * Runs the app behind its screens: knows which [screens] are open, and does what the user asks for on them, such as
 * making a coloring page, keeping it or changing a collection.
 *
 * [MainActivity] shows what the properties here say, and calls the functions when the user does something. Sharing,
 * checking images before they print, and changes in the image folder run in the background, one at a time, with [busy]
 * set meanwhile. If one fails, [message] says so. If only some images cannot be printed, [incompleteDocument] asks about
 * the rest. If there is no image folder yet, the user is asked to pick one, and then the work goes on.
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
            // The selection and any open question were about the screen that was on top.
            if (value.last() != _screens.last()) {
                selection = null
                choosing = null
                deletion = null
                incompleteDocument = null
            }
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

    /** The images the user has selected on [screen], by file name. Null while the user is not selecting. */
    private var selection by mutableStateOf<Set<String>?>(null)

    /** The images that can be selected on [screen], in the order shown. */
    private val selectable: List<String>
        get() = when (val screen = screen) {
            Screen.AllImages -> contents.images.map { it.name }
            is Screen.Collection ->
                contents.collection(screen.id)?.let(contents::imagesIn).orEmpty().map { it.name }
            else -> emptyList()
        }

    /** The selected images, by file name, in the order they have on screen. */
    val selected: List<String> get() = selection?.let { selectable.filter(it::contains) }.orEmpty()

    /** The selected images if [screen] is the visible one, or null while the user is not selecting there. */
    fun selectionOn(screen: Screen): Set<String>? =
        if (selection == null || screen != this.screen) null else selected.toSet()

    /** The collection on screen, or the one that the image on screen was opened from. */
    val collectionOnScreen: ImageCollection?
        get() = when (val screen = screen) {
            is Screen.Collection -> contents.collection(screen.id)
            is Screen.Kept -> (screens[screens.size - 2] as? Screen.Collection)
                ?.let { contents.collection(it.id) }
                ?.takeIf { screen.name in it.images }
            else -> null
        }

    /** The collections to offer when the user adds or moves what is on screen. */
    val offeredCollections: List<ImageCollection>
        get() = contents.collections.filter { it.id != collectionOnScreen?.id }

    /** A short message to show once, then clear with [messageShown]. */
    var message by mutableStateOf<Message?>(null)
        private set

    /** True while images are being prepared for sharing or printing, or something changes in the image folder. */
    var busy by mutableStateOf(false)
        private set

    /** True when the system folder picker should open. Call [folderPickerOpened], then [folderPicked]. */
    var folderNeeded by mutableStateOf(false)
        private set

    /** False if there was a folder already: a new, empty one in its place would hide that it was moved. */
    val suggestNewFolder: Boolean get() = !imageFolder.wasPicked

    /** Set while the user is asked to choose a collection. */
    var choosing by mutableStateOf<Choosing?>(null)
        private set

    /** Set while the user is asked whether to delete images. */
    var deletion by mutableStateOf<Deletion?>(null)
        private set

    /** Set while the user is asked whether to print without the images that cannot be read. */
    var incompleteDocument by mutableStateOf<IncompleteDocument?>(null)
        private set

    /** Set when the system's print dialog should open for this document. Call [printDialogOpened], then open it. */
    var documentToPrint by mutableStateOf<DocumentToPrint?>(null)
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
            message = Message(R.string.open_failed)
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
        if (screens.size > 1) screens = screens.dropLast(1)
    }

    override fun onCleared() = screens.filterIsInstance<Screen.Result>().forEach { release(it.copy) }

    /** Once its screen closes, a copy is not needed in the cache. It may still be on its way to the folder. */
    private fun release(copy: OriginalCopy) {
        val work = folderWork
        if (work == null) copy.delete() else work.invokeOnCompletion { copy.delete() }
    }

    /** Keeps the coloring page and its original, in no collection. */
    fun save(coloringPage: ImagesToAdd.NewColoringPage) = withFolder(R.string.save_failed) {
        keep(coloringPage)
        message = Message(R.string.saved)
    }

    /** Starts with nothing selected. */
    fun startSelecting() {
        selection = emptySet()
    }

    /** Selects the image, or no longer if it was. Does nothing while the user is not selecting. */
    fun toggle(name: String) {
        if (name !in selectable) return
        val before = selection ?: return
        selection = if (name in before) before - name else before + name
    }

    fun selectAll() {
        selection = selectable.toSet()
    }

    fun endSelection() {
        selection = null
    }

    /**
     * Asks for a collection to add [images] to, or the new coloring page on screen if that is null. The answer goes to
     * [addTo] or [addToNewCollection].
     */
    fun chooseCollection(images: List<String>? = null) = choose(Choosing(images))

    /** Like [chooseCollection], to move the images there from the collection on screen. */
    fun chooseCollectionToMoveTo(images: List<String>) = choose(Choosing(images, movedFrom = collectionOnScreen?.id))

    private fun choose(what: Choosing) {
        val asking = screen
        val forSelected = selection != null
        withFolder(R.string.add_failed) {
            imageFolder.refresh()
            // The user can end the selection or go back while the folder is read.
            val stillWanted = screen === asking && (!forSelected || selected.isNotEmpty())
            if (stillWanted) choosing = what.only(contents)
        }
    }

    fun cancelChoosing() {
        choosing = null
    }

    fun addTo(collection: String, images: ImagesToAdd) =
        add(images) { names, movedFrom -> imageFolder.add(names, collection, movedFrom) }

    fun addToNewCollection(name: String, images: ImagesToAdd) {
        if (name.isBlank()) return
        add(images) { names, movedFrom ->
            imageFolder.createCollection(name.trim(), names, movedFrom)
            names.size
        }
    }

    /** [addByName] returns how many of the images were not in the collection yet. */
    private fun add(images: ImagesToAdd, addByName: suspend (names: List<String>, movedFrom: String?) -> Int) {
        choosing = null
        val movedFrom = (images as? ImagesToAdd.InFolder)?.movedFrom
        withFolder(if (movedFrom == null) R.string.add_failed else R.string.change_failed) {
            val names = when (images) {
                is ImagesToAdd.InFolder -> images.names
                is ImagesToAdd.NewColoringPage -> listOf(keep(images))
            }
            val added = addByName(names, movedFrom)
            message = when {
                movedFrom != null -> Message(R.string.moved)
                added < names.size -> Message(R.string.added_some, added, names.size - added)
                added == 1 -> Message(R.string.added)
                else -> Message(R.string.added_count, added)
            }
            endSelection()
        }
    }

    /** Puts the coloring page in the image folder, once however often it is asked. Returns its name there. */
    private suspend fun keep(coloringPage: ImagesToAdd.NewColoringPage): String {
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
            toColoringPage(ImageLoader.load(context, copy, maxSide = ImageLoader.A4_LONG_SIDE_AT_300_DPI), report)
        }
        is Screen.Kept -> {
            val file = contents.image(screen.name)?.uri
            ImageViewModel.factory(onFailed = { couldNotOpen(screen) }) {
                val uri = file ?: throw FileNotFoundException(screen.name)
                ImageLoader.load(context, uri, maxSide = ImageLoader.A4_LONG_SIDE_AT_300_DPI)
            }
        }
        else -> null
    }

    private fun couldNotOpen(screen: Screen) {
        val work = folderWork
        if (work != null && work.isActive) {
            // It may be deleting this very image. Then it also closes the screen, and there is nothing to report.
            work.invokeOnCompletion { if (screen in screens) couldNotOpen(screen) }
            return
        }
        if (screen is Screen.Result) openedByShare = false
        screens = screens.filter { it != screen }
        message = Message(R.string.open_failed)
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

    fun removeFromCollection(collection: String, images: Set<String>) = withFolder(R.string.change_failed) {
        imageFolder.removeFromCollection(collection, images)
        message = Message(R.string.removed)
        endSelection()
        closeOpened(images)
    }

    /** If one of [images] is open, goes back to the screen it was opened from, past any other opened image. */
    private fun closeOpened(images: Set<String>) {
        val open = screen
        if (open is Screen.Kept && open.name in images) screens = screens.dropLastWhile { it is Screen.Kept }
    }

    fun setCover(collection: String, image: String) = withFolder(R.string.change_failed) {
        imageFolder.setCover(collection, image)
        message = Message(R.string.cover_set)
        endSelection()
    }

    /** Asks before deleting. The answer goes to [confirmDeletion] or [cancelDeletion]. */
    fun askToDelete(images: Set<String>) {
        deletion = Deletion(images, contents)
    }

    /** Changes the answer to whether the originals of the coloring pages go too. */
    fun includeOriginals(delete: Boolean) {
        deletion = deletion?.withOriginals(delete)
    }

    fun cancelDeletion() {
        deletion = null
    }

    fun confirmDeletion() {
        val confirmed = deletion ?: return
        deletion = null
        // Another folder can have other images under the same names, so there the user has to ask again.
        withFolder(R.string.delete_failed, afterPicking = imageFolder::refresh) {
            imageFolder.deleteImages(confirmed.files)
            endSelection()
            closeOpened(confirmed.images)
        }
    }

    fun share(image: Bitmap) = whileBusy {
        attempt(R.string.share_failed) { ImageExporter.share(context, image) }
    }

    /** Shares images from the image folder, exactly as they are there. */
    fun shareKept(names: List<String>) {
        val images = names.mapNotNull(contents::image)
        if (images.isEmpty()) return
        whileBusy {
            attempt(R.string.share_failed) { ImageExporter.share(context, images) }
        }
    }

    /** Prints a new coloring page. [name] is for the print job. */
    fun print(coloringPage: ImagesToAdd.NewColoringPage, name: String) {
        val image = coloringPage.image
        val toPrint = ImageToPrint(name, Size(image.width, image.height)) {
            ByteArrayOutputStream().also { writePng(image, it) }.toByteArray()
        }
        documentToPrint = DocumentToPrint(name, listOf(toPrint))
    }

    /** Prints all images of a collection. */
    fun printCollection(collection: String) {
        val printed = contents.collection(collection) ?: return
        printKept(printed.images, printed.name)
    }

    /**
     * Prints images from the image folder, in the order of [names], as one document. [documentName] is for the print
     * job. First checks that all can be read, and if not, asks whether to print the rest. The answer goes to
     * [printTheRest] or [cancelPrinting].
     */
    fun printKept(names: List<String>, documentName: String) {
        val images = names.mapNotNull(contents::image)
        if (images.isEmpty()) return
        val asking = screen
        whileBusy {
            val readable = withContext(Dispatchers.IO) { images.mapNotNull(::toPrint) }
            // The user can go back while the images are checked.
            if (screen !== asking) return@whileBusy
            val document = DocumentToPrint(documentName, readable)
            when {
                readable.size == images.size -> documentToPrint = document
                readable.isNotEmpty() ->
                    incompleteDocument = IncompleteDocument(document, unreadable = images.size - readable.size)
                images.size == 1 -> message = Message(R.string.open_failed)
                else -> message = Message(R.string.print_none_readable)
            }
        }
    }

    /** Null if the image cannot be read. */
    private fun toPrint(image: KeptImage): ImageToPrint? = try {
        ImageToPrint(image.name, ImageLoader.sizeOf(context, image.uri)) {
            val input = context.contentResolver.openInputStream(image.uri)
                ?: throw IOException("Cannot read ${image.name}")
            input.use { it.readBytes() }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Cannot read ${image.name}", e)
        null
    }

    fun printTheRest() {
        documentToPrint = incompleteDocument?.readable
        incompleteDocument = null
    }

    fun cancelPrinting() {
        incompleteDocument = null
    }

    fun printDialogOpened() {
        documentToPrint = null
    }

    /** Call when the user comes back to the app, as other apps can change the image folder. */
    fun refresh() {
        // While the folder picker is open, its answer comes next.
        if (busy || waitingForFolder != null || screens.none { it.showsFolder }) return
        viewModelScope.launch {
            try {
                imageFolder.refresh()
                forgetMissing()
            } catch (e: FolderUnreachable) {
                Log.w(TAG, "The image folder is gone", e)
                screens = screens.filter { !it.showsFolder }
                message = Message(R.string.folder_unreachable)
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

    /**
     * Closes the screens of images and collections that are gone. Such images also leave the selection and the choice of
     * a collection, and either one ends if that leaves it without images.
     */
    private fun forgetMissing() {
        screens = screens.filter {
            when (it) {
                is Screen.Collection -> contents.collection(it.id) != null
                is Screen.Kept -> contents.image(it.name) != null
                else -> true
            }
        }
        // Otherwise a later image with the same name would come up selected.
        if (!selection.isNullOrEmpty()) selection = selected.toSet().ifEmpty { null }
        choosing = choosing?.only(contents)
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
            message = Message(R.string.folder_unreachable)
        }) {
            imageFolder.use(folder)
            // Without a task, Android closed the app while the picker was open, and the image is gone with it.
            if (task == null) message = Message(R.string.folder_picked_late) else task.afterPicking()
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: FolderUnreachable) {
                Log.w(TAG, "No image folder", e)
                onUnreachable()
            } catch (e: Exception) {
                Log.w(TAG, "Failed", e)
                message = Message(failure)
            }
            // Also after a failure: some of the images may be deleted, and others not.
            forgetMissing()
        }
        if (started != null) folderWork = started
    }

    fun show(@StringRes text: Int) {
        message = Message(text)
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
        inBackground(work) ?: null.also { message = Message(failure) }

    companion object {
        fun of(app: PaperRescueApp) = MainViewModel(app, app.imageFolder, app.originalCopies)

        /** Android hands the factory the app only as an Application, which this app always is. */
        val Factory = viewModelFactory {
            initializer { of(this[APPLICATION_KEY] as PaperRescueApp) }
        }
    }
}

private val NOTHING = FolderContents(emptyList(), emptyList())
