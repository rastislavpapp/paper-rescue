/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage
import io.github.rastislavpapp.paperrescue.printing.DocumentToPrint
import io.github.rastislavpapp.paperrescue.printing.Printer
import io.github.rastislavpapp.paperrescue.ui.Action
import io.github.rastislavpapp.paperrescue.ui.AutomaticListScreen
import io.github.rastislavpapp.paperrescue.ui.ChooseCollectionDialog
import io.github.rastislavpapp.paperrescue.ui.ChooseImageScreen
import io.github.rastislavpapp.paperrescue.ui.CollectionScreen
import io.github.rastislavpapp.paperrescue.ui.CollectionsScreen
import io.github.rastislavpapp.paperrescue.ui.CropScreen
import io.github.rastislavpapp.paperrescue.ui.DeleteImagesDialog
import io.github.rastislavpapp.paperrescue.ui.ImageScreen
import io.github.rastislavpapp.paperrescue.ui.ImageSources
import io.github.rastislavpapp.paperrescue.ui.PaperRescueTheme
import io.github.rastislavpapp.paperrescue.ui.PrintTheRestDialog
import io.github.rastislavpapp.paperrescue.ui.Selecting
import io.github.rastislavpapp.paperrescue.ui.StartScreen
import java.io.File

private const val GITHUB_PAGE = "https://github.com/rastislavpapp/paper-rescue"

/**
 * The app's only activity, opened from the launcher or by sharing an image from another app. It shows the screens that
 * [MainViewModel] has open.
 *
 * It also does what needs an activity: opens the system's photo picker, folder picker and print dialog, the camera app
 * and the browser.
 */
class MainActivity : ComponentActivity() {

    private val model: MainViewModel by viewModels { MainViewModel.Factory }

    /** The system photo picker. It hands over only the chosen image, so it needs no permission. */
    private val pickImage = registerForActivityResult(PickVisualMedia()) { image ->
        if (image != null) model.open(image)
    }

    /** The phone's camera app. As that app takes the photo, this one needs no permission. */
    private val takePhoto = registerForActivityResult(TakePhoto()) { model.photoTaken(it) }

    /** The system folder picker. The answer gives access to that one folder, so it needs no permission either. */
    private val pickFolder = registerForActivityResult(OpenDocumentTree()) { model.folderPicked(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, whatever the phone is set to.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        // Reopening from the recent apps list repeats the old intent, but
        // access to its image may be gone by then.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (intent.action == Intent.ACTION_SEND && !fromRecents) {
            model.openSharedImage(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        }

        setContent {
            PaperRescueTheme {
                val snackbars = remember { SnackbarHostState() }

                val message = model.message
                LaunchedEffect(message) {
                    if (message != null) {
                        snackbars.showSnackbar(message.inLanguageOf(this@MainActivity))
                        model.messageShown()
                    }
                }

                LaunchedEffect(model.folderNeeded) {
                    if (model.folderNeeded) askForFolder()
                }

                LaunchedEffect(model.documentToPrint) {
                    model.documentToPrint?.let {
                        model.printDialogOpened()
                        openPrintDialog(it)
                    }
                }

                // Each screen keeps its own place, such as in a long list while one of its images is open.
                NavDisplay(
                    backStack = model.backStack,
                    onBack = model::back,
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator()
                    ),
                    entryProvider = { screen -> NavEntry(screen) { Show(it, snackbars) } }
                )

                model.deletion?.let {
                    DeleteImagesDialog(
                        it,
                        onDeleteOriginals = model::includeOriginals,
                        onDelete = model::confirmDeletion,
                        onCancel = model::cancelDeletion
                    )
                }

                model.incompleteDocument?.let {
                    PrintTheRestDialog(it.unreadable, onPrint = model::printTheRest, onCancel = model::cancelPrinting)
                }
            }
        }
    }

    /** Not onStart: a quick look at another app does not stop this one, but may have changed the folder. */
    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    @Composable
    private fun Show(screen: Screen, snackbars: SnackbarHostState) {
        when (screen) {
            Screen.Start -> StartScreen(
                snackbars = snackbars,
                imageSources = if (model.imageSourcesShown) imageSources() else null,
                onColoringPage = model::showImageSources,
                onCollections = model::openCollections,
                onGitHub = ::openGitHub
            )

            is Screen.Shared -> {
                val image = preparationOf(screen).image
                val title = model.keptAs(screen) ?: getString(R.string.shared_image)
                ImageScreen(
                    title = title,
                    image = image,
                    actions = if (image == null) emptyList() else sharedImageActions(screen, title),
                    snackbars = snackbars,
                    onBack = ::back
                )
                CollectionChoice(ImagesToAdd.SharedImage(screen))
            }

            is Screen.Crop -> {
                val crop: CropViewModel = viewModel(factory = model.cropFactory(screen))
                CropScreen(
                    photo = crop.photo?.image,
                    corners = crop.corners,
                    tv = crop.photo?.tv,
                    snackbars = snackbars,
                    onBack = ::back,
                    onCorners = crop::choose,
                    onContinue = { model.makeColoringPage(screen, crop.corners) }
                )
            }

            // Once kept, it is shown as the kept image, without its view model and image going.
            is Screen.Result -> {
                val preparation = preparationOf(screen)
                val image = preparation.image
                val keptAs = model.keptAs(screen)
                val coloringPage = image?.let { ImagesToAdd.NewColoringPage(screen, it) }
                ImageScreen(
                    title = keptAs ?: getString(R.string.coloring_page),
                    image = image,
                    actions = when {
                        keptAs != null -> keptImageActions(keptAs, image)
                        coloringPage != null -> resultActions(coloringPage)
                        else -> emptyList()
                    },
                    snackbars = snackbars,
                    onBack = ::back,
                    progress = preparation.progress
                )
                CollectionChoice(coloringPage)
            }

            Screen.Collections -> CollectionsScreen(
                contents = model.contents,
                choosingImage = model.choosingImage,
                busy = model.busy,
                snackbars = snackbars,
                onBack = ::back,
                onAllImages = model::openAllImages,
                onOriginals = model::openOriginals,
                onCollection = model::openCollection,
                onCreate = model::createCollection
            )

            Screen.AllImages, Screen.Originals -> {
                val onlyOriginals = screen == Screen.Originals
                val title = if (onlyOriginals) R.string.originals else R.string.all_images
                val whenEmpty = if (onlyOriginals) R.string.originals_empty else R.string.all_images_empty
                val images = if (onlyOriginals) model.contents.originals else model.contents.images
                if (model.choosingImage) {
                    ChooseFrom(images, getString(title), whenEmpty, snackbars, labelOriginals = !onlyOriginals)
                    return
                }
                AutomaticListScreen(
                    title = title,
                    whenEmpty = whenEmpty,
                    images = images,
                    labelOriginals = !onlyOriginals,
                    selecting = selectingOn(screen),
                    busy = model.busy,
                    snackbars = snackbars,
                    onBack = ::back,
                    onOpen = model::openKept,
                    selectionActions = listOf(add(model.selected), share(model.selected), delete(model.selected)),
                    imageMenu = { listOf(add(listOf(it)), share(listOf(it)), delete(listOf(it))) }
                )
                CollectionChoice()
            }

            // Null for a moment when the collection was just deleted.
            is Screen.Collection -> model.contents.collection(screen.id)?.let { collection ->
                if (model.choosingImage) {
                    val images = model.contents.imagesIn(collection)
                    ChooseFrom(images, collection.name, R.string.collection_empty_choosing, snackbars)
                    return
                }
                CollectionScreen(
                    collection = collection,
                    images = model.contents.imagesIn(collection),
                    selecting = selectingOn(screen),
                    busy = model.busy,
                    snackbars = snackbars,
                    onBack = ::back,
                    onOpen = model::openKept,
                    selectionActions = listOf(
                        add(model.selected),
                        print(model.selected, collection.name),
                        remove(model.selected, collection, R.string.remove)
                    ),
                    moreSelectionActions = listOfNotNull(
                        share(model.selected),
                        move(model.selected),
                        model.selected.singleOrNull()?.let { setAsCover(it, collection) },
                        delete(model.selected)
                    ),
                    imageMenu = {
                        listOf(
                            add(listOf(it)), print(listOf(it), collection.name), share(listOf(it)),
                            remove(listOf(it), collection), move(listOf(it)), setAsCover(it, collection),
                            delete(listOf(it))
                        )
                    },
                    print = Action(R.string.print, R.drawable.ic_print, !model.busy) {
                        model.printCollection(collection.id)
                    },
                    onRename = { model.renameCollection(collection.id, it) },
                    onDelete = { model.deleteCollection(collection.id) }
                )
                CollectionChoice()
            }

            is Screen.Kept -> {
                val image = preparationOf(screen).image
                ImageScreen(
                    title = screen.name,
                    image = image,
                    actions = openedImageActions(screen.name, image),
                    snackbars = snackbars,
                    onBack = ::back,
                    menu = keptImageMenu(screen.name)
                )
                CollectionChoice()
            }
        }
    }

    /** The grid of a collection or list, opened to choose an image from it. */
    @Composable
    private fun ChooseFrom(
        images: List<KeptImage>,
        title: String,
        @StringRes whenEmpty: Int,
        snackbars: SnackbarHostState,
        labelOriginals: Boolean = true
    ) = ChooseImageScreen(
        title = title,
        whenEmpty = getString(whenEmpty),
        images = images,
        labelOriginals = labelOriginals,
        snackbars = snackbars,
        onBack = ::back,
        onChoose = model::makeColoringPage
    )

    /** While the folder is read to open the collections, no other source can be picked. */
    private fun imageSources() = ImageSources(
        enabled = !model.busy,
        onPhotos = { pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        onCamera = { model.takePhoto(takePhoto::launch) },
        onCollections = if (model.folderWasPicked) model::chooseFromCollections else null,
        onClose = model::hideImageSources
    )

    private fun selectingOn(screen: Screen) = Selecting(
        selected = model.selectionOn(screen),
        onStart = model::startSelecting,
        onToggle = model::toggle,
        onSelectAll = model::selectAll,
        onEnd = model::endSelection
    )

    /** Asks for a collection if [MainViewModel.choosing] says so. [newImage] is the one on screen, if any. */
    @Composable
    private fun CollectionChoice(newImage: ImagesToAdd.New? = null) {
        val choosing = model.choosing ?: return
        val images = choosing.images?.let { ImagesToAdd.InFolder(it, choosing.movedFrom) } ?: newImage ?: return
        ChooseCollectionDialog(
            title = if (choosing.movedFrom == null) R.string.add_to_collection else R.string.move_to_collection,
            contents = model.contents,
            collections = model.offeredCollections,
            onChoose = { model.addTo(it, images) },
            onNew = { model.addToNewCollection(it, images) },
            onCancel = model::cancelChoosing
        )
    }

    /** The image is shown under [title]. Save is not offered once it is in the image folder. */
    private fun sharedImageActions(shared: Screen.Shared, title: String): List<Action> {
        val keptAs = model.keptAs(shared)
        val save = Action(R.string.save, enabled = !model.busy) { model.save(ImagesToAdd.SharedImage(shared)) }
        return listOfNotNull(
            Action(R.string.coloring_page) { model.makeColoringPage(shared) },
            Action(R.string.print, enabled = !model.busy) { model.print(shared, title) },
            Action(R.string.add_to_collection, enabled = !model.busy) { model.chooseCollection(keptAs?.let(::listOf)) },
            save.takeIf { keptAs == null }
        )
    }

    /** Keeping the coloring page turns these into [keptImageActions]. */
    private fun resultActions(coloringPage: ImagesToAdd.NewColoringPage) = listOf(
        Action(R.string.print) { model.print(coloringPage, getString(R.string.coloring_page)) },
        Action(R.string.add_to_collection, enabled = !model.busy) { model.chooseCollection() },
        Action(R.string.save, enabled = !model.busy) { model.save(coloringPage) },
        Action(R.string.share, enabled = !model.busy) { model.share(coloringPage.image) }
    )

    /** The view model that prepares the image [screen] shows. It lives as long as the screen. */
    @Composable
    private fun preparationOf(screen: Screen): ImageViewModel = viewModel(factory = model.imageFactory(screen))

    /**
     * What to do with the image [name], opened from the folder. A coloring page that the user just made and kept has
     * only [keptImageActions].
     */
    private fun openedImageActions(name: String, image: Bitmap?): List<Action> {
        val coloringPage = Action(R.string.coloring_page) { model.makeColoringPage(name) }
            .takeIf { image != null && model.offersColoringPage(name) }
        return listOfNotNull(coloringPage) + keptImageActions(name, image)
    }

    /** No Save, as the image [name] is in the folder already. */
    private fun keptImageActions(name: String, image: Bitmap?): List<Action> {
        if (image == null) return emptyList()
        val original = model.contents.image(name)?.original
        return listOfNotNull(
            print(listOf(name), documentName = name),
            add(listOf(name)),
            share(listOf(name)),
            original?.let { Action(R.string.show_original) { model.openKept(it) } }
        )
    }

    /** What else to do with the image [name] on screen. It depends on whether it was opened from a collection. */
    private fun keptImageMenu(name: String): List<Action> {
        val collection = model.collectionOnScreen
        val inCollection =
            if (collection == null) emptyList() else listOf(remove(listOf(name), collection), setAsCover(name, collection))
        return inCollection + delete(listOf(name))
    }

    // What the user can do with images in the folder, wherever they are shown. Images go by their file names.

    private fun add(images: List<String>) =
        Action(R.string.add_to_collection, R.drawable.ic_add_to_collection, !model.busy) {
            model.chooseCollection(images)
        }

    private fun print(images: List<String>, documentName: String) =
        Action(R.string.print, R.drawable.ic_print, !model.busy) { model.printKept(images, documentName) }

    private fun share(images: List<String>) =
        Action(R.string.share, R.drawable.ic_share, !model.busy) { model.shareKept(images) }

    private fun delete(images: List<String>) =
        Action(R.string.delete_from_phone, R.drawable.ic_delete, !model.busy) { model.askToDelete(images.toSet()) }

    /** The bar for selected images has room only for a short [label]. */
    private fun remove(
        images: List<String>,
        from: ImageCollection,
        @StringRes label: Int = R.string.remove_from_collection
    ) = Action(label, R.drawable.ic_remove, !model.busy) { model.removeFromCollection(from.id, images.toSet()) }

    private fun move(images: List<String>) =
        Action(R.string.move_to_collection, enabled = !model.busy) { model.chooseCollectionToMoveTo(images) }

    private fun setAsCover(image: String, of: ImageCollection) =
        Action(R.string.set_as_cover, enabled = !model.busy) { model.setCover(of.id, image) }

    /** Suggests a folder of its own under Pictures. The user can pick any other. */
    private fun askForFolder() {
        model.folderPickerOpened()
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val name = getString(R.string.app_name)
        // The picker can only open a folder that exists.
        val folder = File(pictures, name)
        val suggested = if (folder.isDirectory || model.suggestNewFolder && folder.mkdirs()) "/$name" else ""
        val place = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:${Environment.DIRECTORY_PICTURES}$suggested"
        )
        try {
            pickFolder.launch(place)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No folder picker", e)
            model.folderPicked(null)
            model.show(R.string.no_folder_picker)
        }
    }

    /** The back arrow of a screen. On the last screen Back goes through, it leaves for the app that shared the image. */
    private fun back() {
        if (model.backStack.size > 1) model.back() else finish()
    }

    private fun openPrintDialog(document: DocumentToPrint) {
        try {
            Printer.open(this, document)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot print", e)
            model.show(R.string.print_failed)
        }
    }

    /** Hands the address to the browser, so the app itself needs no internet permission. */
    private fun openGitHub() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, GITHUB_PAGE.toUri()))
        } catch (e: ActivityNotFoundException) {
            model.show(R.string.no_browser)
        }
    }
}
