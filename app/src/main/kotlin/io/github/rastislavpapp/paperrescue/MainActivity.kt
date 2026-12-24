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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.net.toUri
import androidx.print.PrintHelper
import io.github.rastislavpapp.paperrescue.ui.AllImagesScreen
import io.github.rastislavpapp.paperrescue.ui.ChooseCollectionDialog
import io.github.rastislavpapp.paperrescue.ui.CollectionScreen
import io.github.rastislavpapp.paperrescue.ui.CollectionsScreen
import io.github.rastislavpapp.paperrescue.ui.DeleteImagesDialog
import io.github.rastislavpapp.paperrescue.ui.ImageAction
import io.github.rastislavpapp.paperrescue.ui.ImageScreen
import io.github.rastislavpapp.paperrescue.ui.PaperRescueTheme
import io.github.rastislavpapp.paperrescue.ui.StartScreen
import java.io.File

private const val GITHUB_PAGE = "https://github.com/rastislavpapp/paper-rescue"

class MainActivity : ComponentActivity() {

    private val model: MainViewModel by viewModels()

    /** The system photo picker. It hands over only the chosen image, so it needs no permission. */
    private val pickImage = registerForActivityResult(PickVisualMedia()) { image ->
        if (image != null) model.open(image)
    }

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
                        snackbars.showSnackbar(getString(message))
                        model.messageShown()
                    }
                }

                LaunchedEffect(model.folderNeeded) {
                    if (model.folderNeeded) askForFolder()
                }

                BackHandler(enabled = model.screen != Screen.Start, onBack = ::back)

                // Keeps the place in a long list while one of its images is open.
                val places = rememberSaveableStateHolder()
                val screen = model.screen
                places.SaveableStateProvider(screen.key) { Show(screen, snackbars) }

                if (model.choosingCollection) {
                    ChooseCollectionDialog(
                        collections = model.contents.collections,
                        onChoose = model::addTo,
                        onNew = model::addToNewCollection,
                        onCancel = model::cancelChoosing
                    )
                }
                model.deletion?.let {
                    DeleteImagesDialog(it, onDelete = model::confirmDeletion, onCancel = model::cancelDeletion)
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
                onColoringPage = { pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                onCollections = model::openCollections,
                onGitHub = ::openGitHub
            )

            Screen.Converting -> ImageScreen(
                title = getString(R.string.coloring_page),
                image = null,
                actions = emptyList(),
                snackbars = snackbars,
                onBack = ::back
            )

            is Screen.Result -> ImageScreen(
                title = getString(R.string.coloring_page),
                image = screen.image,
                actions = listOf(
                    ImageAction(R.string.print) { print(screen.image, getString(R.string.coloring_page)) },
                    ImageAction(R.string.add_to_collection, !model.busy, model::chooseCollection),
                    ImageAction(R.string.save, !model.busy, model::save),
                    ImageAction(R.string.share, !model.busy) { model.share(screen.image) }
                ),
                snackbars = snackbars,
                onBack = ::back
            )

            Screen.Collections -> CollectionsScreen(
                contents = model.contents,
                busy = model.busy,
                snackbars = snackbars,
                onBack = ::back,
                onAllImages = model::openAllImages,
                onCollection = model::openCollection,
                onCreate = model::createCollection
            )

            Screen.AllImages -> AllImagesScreen(
                images = model.contents.images,
                busy = model.busy,
                snackbars = snackbars,
                onBack = ::back,
                onOpen = model::openKept,
                onDelete = model::askToDelete
            )

            // Null for a moment when the collection was just deleted.
            is Screen.Collection -> model.contents.collection(screen.id)?.let { collection ->
                CollectionScreen(
                    collection = collection,
                    images = model.contents.imagesIn(collection),
                    busy = model.busy,
                    snackbars = snackbars,
                    onBack = ::back,
                    onOpen = model::openKept,
                    onRemove = { model.removeFromCollection(collection.id, it) },
                    onRename = { model.renameCollection(collection.id, it) },
                    onDelete = { model.deleteCollection(collection.id) }
                )
            }

            is Screen.Kept -> ImageScreen(
                title = screen.name,
                image = screen.image,
                actions = keptImageActions(screen),
                snackbars = snackbars,
                onBack = ::back
            )
        }
    }

    /** No Save, as the image is in the folder already. */
    private fun keptImageActions(screen: Screen.Kept): List<ImageAction> {
        val image = screen.image ?: return emptyList()
        val original = model.contents.image(screen.name)?.original
        return listOfNotNull(
            ImageAction(R.string.print) { print(image, screen.name) },
            ImageAction(R.string.add_to_collection, !model.busy, model::chooseCollection),
            ImageAction(R.string.share, !model.busy) { model.shareKept(screen.name) },
            original?.let { ImageAction(R.string.show_original) { model.openKept(it) } }
        )
    }

    /** Tells the screens apart for keeping their place. */
    private val Screen.key: String
        get() = when (this) {
            Screen.Start -> "start"
            Screen.Converting, is Screen.Result -> "result"
            Screen.Collections -> "collections"
            Screen.AllImages -> "all images"
            is Screen.Collection -> "collection $id"
            is Screen.Kept -> "image $name"
        }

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
            Log.w("PaperRescue", "No folder picker", e)
            model.folderPicked(null)
            model.show(R.string.no_folder_picker)
        }
    }

    private fun back() {
        val leavesSharedImage = model.openedByShare &&
            (model.screen is Screen.Result || model.screen == Screen.Converting)
        if (leavesSharedImage) finish() else model.back()
    }

    /**
     * Opens the print dialog. PrintHelper turns the paper to suit the image,
     * and the system picks the paper size for the phone's region.
     */
    private fun print(image: Bitmap, name: String) {
        try {
            PrintHelper(this).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }
                .printBitmap(name, image)
        } catch (e: RuntimeException) {
            Log.w("PaperRescue", "Cannot print", e)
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
