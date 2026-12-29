/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.app.Application
import android.content.ActivityNotFoundException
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
import io.github.rastislavpapp.paperrescue.common.pngOf
import io.github.rastislavpapp.paperrescue.common.toColoringPage
import io.github.rastislavpapp.paperrescue.cropping.Corners
import io.github.rastislavpapp.paperrescue.cropping.cropped
import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents
import io.github.rastislavpapp.paperrescue.imagefolder.FolderUnreachable
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection
import io.github.rastislavpapp.paperrescue.imagefolder.ImageFolder
import io.github.rastislavpapp.paperrescue.imagefolder.KeptFile
import io.github.rastislavpapp.paperrescue.printing.DocumentToPrint
import io.github.rastislavpapp.paperrescue.printing.ImageToPrint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException

/**
 * The longer side, in pixels, of a photo on the screen for cropping. That is enough to see it and to find a TV in it. The
 * coloring page is made from a larger one.
 */
private const val PHOTO_TO_CROP_SIDE = 2000

sealed interface Screen {
    data object Start : Screen

    /**
     * An image that is not in the image folder until the user keeps it. [copy] is the app's copy of what the user
     * brought in. It goes once no open screen uses it.
     */
    sealed interface NewImage : Screen {
        val copy: OriginalCopy
    }

    /** An image that another app shared, as it is. */
    data class Shared(override val copy: OriginalCopy) : NewImage

    /** A photo that the user just took, to choose the part of it to use. */
    data class Crop(override val copy: OriginalCopy) : NewImage

    /** A new coloring page, made from the part of [copy] between [corners]. */
    data class Result(override val copy: OriginalCopy, val corners: Corners = Corners.WHOLE) : NewImage

    data object Collections : Screen
    data object AllImages : Screen
    data object Originals : Screen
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

    /** The image on [screen], which is kept first. */
    sealed interface New : ImagesToAdd {
        val screen: Screen.NewImage
    }

    class SharedImage(override val screen: Screen.Shared) : New
    class NewColoringPage(override val screen: Screen.Result, val image: Bitmap) : New
}

/**
 * What the user is asked to choose a collection for: images in the image folder, by file name, or the new image on
 * screen if [images] is null. If [movedFrom] is set, the images are moved from the collection with that id.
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
 * making a coloring page, keeping an image or changing a collection.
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
            val closed = (_screens - value.toSet()).filterIsInstance<Screen.NewImage>()
            // A shared image or a photo uses the same copy as its coloring page.
            val stillUsed = value.filterIsInstance<Screen.NewImage>().map { it.copy }
            (closed.map { it.copy } - stillUsed.toSet()).forEach(::release)
            keptImages -= closed.toSet()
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
    val backStack: List<Screen> get() = if (screens.any { it is Screen.Shared }) screens.drop(1) else screens

    /**
     * True while the user is choosing an image for an activity: from when the sheet with the sources of images opens
     * until it closes. Collections opened from the sheet cover it but do not close it, and are for choosing an image.
     */
    var choosingImage by mutableStateOf(false)
        private set

    /** Whether to show the sheet that asks where the image comes from. It belongs to the start screen. */
    val imageSourcesShown: Boolean get() = choosingImage && screen == Screen.Start

    /** The file names of the new images on open screens that are in the image folder now. */
    private var keptImages by mutableStateOf(mapOf<Screen.NewImage, String>())

    /** The name in the image folder of the image on [screen], once the user has kept it. */
    fun keptAs(screen: Screen.NewImage): String? = keptImages[screen]

    /** The image folder at the last look. */
    val contents: FolderContents get() = imageFolder.contents ?: NOTHING

    /** The images the user has selected on [screen], by file name. Null while the user is not selecting. */
    private var selection by mutableStateOf<Set<String>?>(null)

    /** The images that can be selected on [screen], in the order shown. */
    private val selectable: List<String>
        get() = when (val screen = screen) {
            Screen.AllImages -> contents.images.map { it.name }
            Screen.Originals -> contents.originals.map { it.name }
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

    /** True even if the folder cannot be reached now. */
    val folderWasPicked: Boolean get() = imageFolder.wasPicked

    /** False if there was a folder already: a new, empty one in its place would hide that it was moved. */
    val suggestNewFolder: Boolean get() = !folderWasPicked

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

    /** The photo that the camera app is asked for, set while the camera is open. */
    private var photo: OriginalCopy? = null

    private var sharedImageHandled = false
    private var folderWork: Job? = null

    /** What to do once the user has picked a folder. */
    private var waitingForFolder: FolderTask? = null

    private class FolderTask(
        @param:StringRes val failure: Int,
        val afterPicking: suspend () -> Unit
    )

    /**
     * Shows an image shared from another app, so that the user can choose what to do with it. Later calls do nothing:
     * the intent outlives a rotation.
     */
    fun openSharedImage(image: Uri?) {
        if (sharedImageHandled) return
        sharedImageHandled = true
        if (image == null) {
            message = Message(R.string.open_failed)
        } else {
            screens = listOf(Screen.Start, Screen.Shared(originalCopies.prepare(image)))
        }
    }

    /** Asks where the image for an activity comes from. */
    fun showImageSources() {
        choosingImage = true
    }

    fun hideImageSources() {
        choosingImage = false
    }

    /** Makes a coloring page of [original]. Its screen converts it, see [imageFactory]. */
    fun open(original: Uri) = openNew(Screen.Result(originalCopies.prepare(original)))

    private fun openNew(screen: Screen.NewImage) {
        choosingImage = false
        screens = listOf(Screen.Start, screen)
    }

    /**
     * Calls [openCamera] with the address that the camera app should write a photo to. The answer goes to [photoTaken].
     * If there is no camera app, which [openCamera] reports with an [ActivityNotFoundException], a message says so.
     */
    fun takePhoto(openCamera: (Uri) -> Unit) {
        // A second tap can come before the camera covers the sheet.
        if (photo != null) return
        val new = originalCopies.prepareForPhoto().also { photo = it }
        try {
            openCamera(originalCopies.addressForCamera(new))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No camera app", e)
            photoTaken(false)
            message = Message(R.string.no_camera)
        }
    }

    /** Asks which part of the photo to use, unless the user [took] none. The answer goes to [makeColoringPage]. */
    fun photoTaken(took: Boolean) {
        // Null if Android closed the app while the camera was open. The photo is lost then.
        val taken = photo ?: return
        photo = null
        if (took) openNew(Screen.Crop(taken)) else taken.delete()
    }

    /** Makes a coloring page of the photo's part between [corners]. Back returns to choosing the part. */
    fun makeColoringPage(photo: Screen.Crop, corners: Corners) {
        // A second tap can come before the screen of the coloring page covers the photo.
        if (screen == photo) screens = screens + Screen.Result(photo.copy, corners)
    }

    /** Makes a coloring page of the shared image. Back returns to that image. */
    fun makeColoringPage(shared: Screen.Shared) {
        screens = listOf(Screen.Start, shared, Screen.Result(shared.copy))
    }

    /**
     * Whether an image in the image folder gets a "Coloring page" button. One that is known to be a coloring page does
     * not. If its original was deleted, nothing tells it from other images.
     */
    fun offersColoringPage(name: String): Boolean = contents.image(name)?.let { it.original == null } ?: false

    /** Makes a coloring page of an image in the image folder. Back returns to the screen the user is on now. */
    fun makeColoringPage(name: String) {
        // A second tap can come before the screen of the coloring page covers the image.
        if (screen is Screen.Result) return
        val image = contents.image(name) ?: return
        screens = screens + Screen.Result(originalCopies.prepare(image.uri))
    }

    /** Closes the screen on top. */
    fun back() {
        if (screens.size > 1) screens = screens.dropLast(1)
    }

    override fun onCleared() {
        photo?.delete()
        screens.filterIsInstance<Screen.NewImage>().forEach { release(it.copy) }
    }

    /** Once no open screen uses a copy, it is not needed in the cache. It may still be on its way to the folder. */
    private fun release(copy: OriginalCopy) {
        val work = folderWork
        if (work == null) copy.delete() else work.invokeOnCompletion { copy.delete() }
    }

    /** Keeps a new image, in no collection. With a coloring page, that includes its original. */
    fun save(image: ImagesToAdd.New) = withFolder(R.string.save_failed) {
        val alreadyThere = keep(image).wasThere
        message = Message(if (alreadyThere) R.string.already_saved else R.string.saved)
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
     * Asks for a collection to add [images] to, or the new image on screen if that is null. The answer goes to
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
                is ImagesToAdd.New -> listOf(keep(images).name)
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

    /** Puts a new image in the image folder, unless it is there. */
    private suspend fun keep(new: ImagesToAdd.New): KeptFile {
        keptAs(new.screen)?.let { return KeptFile(it, wasThere = true) }
        return when (new) {
            is ImagesToAdd.SharedImage -> imageFolder.keep(new.screen.copy).also { nowKept(new.screen, it.name) }
            is ImagesToAdd.NewColoringPage -> {
                val files = imageFolder.keep(new.image, new.screen.copy)
                nowKept(new.screen, files.coloringPage)
                // If the original was shared to the app, its screen is still open below.
                nowKept(Screen.Shared(new.screen.copy), files.original)
                KeptFile(files.coloringPage, files.wereThere)
            }
        }
    }

    private fun nowKept(screen: Screen.NewImage, name: String) {
        if (screen in screens) keptImages += screen to name
    }

    /** Opens the collections to look at them and change them. */
    fun openCollections() {
        choosingImage = false
        withFolder(R.string.folder_unreachable) {
            imageFolder.refresh()
            screens = screens + Screen.Collections
        }
    }

    /** Opens the collections to choose an image. Back returns to the sheet with the sources of images. */
    fun chooseFromCollections() = withFolder(R.string.folder_unreachable) {
        imageFolder.refresh()
        // The user can close the sheet while the folder is read.
        if (imageSourcesShown) screens = screens + Screen.Collections
    }

    fun openAllImages() {
        screens = screens + Screen.AllImages
    }

    fun openOriginals() {
        screens = screens + Screen.Originals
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

    /** Makes the view model that prepares the image [screen] shows, or null if it shows none. See also [cropFactory]. */
    fun imageFactory(screen: Screen): ViewModelProvider.Factory? = when (screen) {
        is Screen.Result -> ImageViewModel.factory(onFailed = { couldNotOpen(screen) }) { report ->
            report(PageProgress())
            val part = load(screen.copy).cropped(screen.corners, ImageLoader.A4_LONG_SIDE_AT_300_DPI)
            toColoringPage(part, report)
        }
        is Screen.Shared -> ImageViewModel.factory(onFailed = { couldNotOpen(screen) }) { load(screen.copy) }
        is Screen.Kept -> {
            val file = contents.image(screen.name)?.uri
            ImageViewModel.factory(onFailed = { couldNotOpen(screen) }) {
                val uri = file ?: throw FileNotFoundException(screen.name)
                ImageLoader.load(context, uri, maxSide = ImageLoader.A4_LONG_SIDE_AT_300_DPI)
            }
        }
        else -> null
    }

    /** Makes the view model that opens the photo on [screen] and looks for a TV in it. */
    fun cropFactory(screen: Screen.Crop): ViewModelProvider.Factory =
        CropViewModel.factory(onFailed = { couldNotOpen(screen) }) { load(screen.copy, PHOTO_TO_CROP_SIDE) }

    private fun load(copy: OriginalCopy, maxSide: Int = ImageLoader.A4_LONG_SIDE_AT_300_DPI): Bitmap {
        copy.make()
        return ImageLoader.load(context, Uri.fromFile(copy.file), maxSide)
    }

    private fun couldNotOpen(screen: Screen) {
        val work = folderWork
        if (work != null && work.isActive) {
            // It may be deleting this very image. Then it also closes the screen, and there is nothing to report.
            work.invokeOnCompletion { if (screen in screens) couldNotOpen(screen) }
            return
        }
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
            // An original can have got another coloring page since the app asked.
            val stillAllowed = Deletion(confirmed.images, contents, confirmed.withOriginals).files
            imageFolder.deleteImages(confirmed.files intersect stillAllowed)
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
        val toPrint = ImageToPrint(name, Size(image.width, image.height)) { pngOf(image) }
        documentToPrint = DocumentToPrint(name, listOf(toPrint))
    }

    /** Prints a shared image, exactly as it is. [name] is for the print job. */
    fun print(shared: Screen.Shared, name: String) = print(mapOf(name to Uri.fromFile(shared.copy.file)), name)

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
        if (images.isNotEmpty()) print(images.associate { it.name to it.uri }, documentName)
    }

    /** [images] are image files by name. */
    private fun print(images: Map<String, Uri>, documentName: String) {
        val asking = screen
        whileBusy {
            val readable = withContext(Dispatchers.IO) { images.mapNotNull { (name, file) -> toPrint(name, file) } }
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
    private fun toPrint(name: String, file: Uri): ImageToPrint? = try {
        ImageToPrint(name, ImageLoader.sizeOf(context, file)) {
            val input = context.contentResolver.openInputStream(file) ?: throw IOException("Cannot read $name")
            input.use { it.readBytes() }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Cannot read $name", e)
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
        if (busy || waitingForFolder != null) return
        val showsFolder = screens.any { it.showsFolder }
        if (!showsFolder && keptImages.isEmpty()) return
        viewModelScope.launch {
            try {
                imageFolder.refresh()
                forgetMissing()
            } catch (e: FolderUnreachable) {
                Log.w(TAG, "The image folder is gone", e)
                if (showsFolder) {
                    screens = screens.filter { !it.showsFolder }
                    message = Message(R.string.folder_unreachable)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot refresh", e)
            }
        }
    }

    private val Screen.showsFolder: Boolean
        get() = when (this) {
            Screen.Start, is Screen.NewImage -> false
            Screen.Collections, Screen.AllImages, Screen.Originals, is Screen.Collection, is Screen.Kept -> true
        }

    /**
     * Closes the screens of images and collections that are gone, and the list of originals if none are left. Images
     * that are gone also leave the selection and the choice of a collection, and either one ends if that leaves it
     * without images. If a kept image is gone while its [Screen.NewImage] is open, the user can keep it again there.
     */
    private fun forgetMissing() {
        screens = screens.filter {
            when (it) {
                Screen.Originals -> contents.originals.isNotEmpty()
                is Screen.Collection -> contents.collection(it.id) != null
                is Screen.Kept -> contents.image(it.name) != null
                else -> true
            }
        }
        keptImages = keptImages.filterValues { contents.image(it) != null }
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
