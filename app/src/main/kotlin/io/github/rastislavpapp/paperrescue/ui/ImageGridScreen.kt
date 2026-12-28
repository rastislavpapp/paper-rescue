/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage

@Composable
fun AllImagesScreen(
    images: List<KeptImage>,
    selecting: Selecting,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    onAddToCollection: () -> Unit,
    onShare: () -> Unit,
    onDeleteImages: () -> Unit
) = ImageGridScreen(
    title = stringResource(R.string.all_images),
    images = images,
    whenEmpty = stringResource(R.string.all_images_empty),
    selecting = selecting,
    busy = busy,
    snackbars = snackbars,
    onBack = onBack,
    onOpen = onOpen,
    selectionActions = listOf(
        Action(R.string.add_to_collection, R.drawable.ic_add_to_collection, onClick = onAddToCollection),
        Action(R.string.share, R.drawable.ic_share, onClick = onShare),
        Action(R.string.delete_from_phone, R.drawable.ic_delete, onClick = onDeleteImages)
    )
)

@Composable
fun CollectionScreen(
    collection: ImageCollection,
    images: List<KeptImage>,
    selecting: Selecting,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    onAddImages: () -> Unit,
    onAddToCollection: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
    onMove: () -> Unit,
    onSetCover: () -> Unit,
    onDeleteImages: () -> Unit,
    onRename: (name: String) -> Unit,
    onDelete: () -> Unit
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    ImageGridScreen(
        title = collection.name,
        images = images,
        whenEmpty = stringResource(R.string.collection_empty),
        selecting = selecting,
        busy = busy,
        snackbars = snackbars,
        onBack = onBack,
        onOpen = onOpen,
        selectionActions = listOf(
            Action(R.string.add_to_collection, R.drawable.ic_add_to_collection, onClick = onAddToCollection),
            Action(R.string.share, R.drawable.ic_share, onClick = onShare),
            Action(R.string.remove, R.drawable.ic_remove, onClick = onRemove)
        ),
        moreSelectionActions = listOfNotNull(
            Action(R.string.move_to_collection, onClick = onMove),
            Action(R.string.set_as_cover, onClick = onSetCover).takeIf { selecting.selected?.size == 1 },
            Action(R.string.delete_from_phone, onClick = onDeleteImages)
        ),
        onAddImages = onAddImages,
        menu = listOf(
            Action(R.string.rename_collection, enabled = !busy) { renaming = true },
            Action(R.string.delete_collection, enabled = !busy) { deleting = true }
        )
    )

    if (renaming) {
        NameDialog(
            title = R.string.rename_collection,
            confirm = R.string.rename,
            current = collection.name,
            onDone = {
                renaming = false
                onRename(it)
            },
            onCancel = { renaming = false }
        )
    }
    if (deleting) {
        DeleteCollectionDialog(
            collection.name,
            onDelete = {
                deleting = false
                onDelete()
            },
            onCancel = { deleting = false }
        )
    }
}

/**
 * Many images to open or select. A long press selects one, or "Select" in the menu starts with none, and then a tap
 * selects more. Meanwhile [selectionActions] and [moreSelectionActions] are in a bar at the bottom.
 *
 * [onAddImages] is null where images cannot be added.
 */
@Composable
private fun ImageGridScreen(
    title: String,
    images: List<KeptImage>,
    whenEmpty: String,
    selecting: Selecting,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    selectionActions: List<Action>,
    moreSelectionActions: List<Action> = emptyList(),
    onAddImages: (() -> Unit)? = null,
    menu: List<Action> = emptyList()
) {
    val selected = selecting.selected

    BackHandler(enabled = selected != null, onBack = selecting.onEnd)

    Scaffold(
        topBar = {
            if (selected != null) {
                SelectionTopBar(
                    selected = selected.size,
                    allSelected = selected.size == images.size,
                    onClose = selecting.onEnd,
                    onSelectAll = selecting.onSelectAll
                )
            } else {
                val select = Action(R.string.select, onClick = selecting.onStart).takeIf { images.isNotEmpty() }
                GridTopBar(title, busy, onBack, onAddImages, menu = listOfNotNull(select) + menu)
            }
        },
        bottomBar = {
            if (selected != null) {
                SelectionActionBar(
                    selectionActions, moreSelectionActions, enabled = !busy && selected.isNotEmpty()
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        if (images.isEmpty()) {
            Empty(whenEmpty, busy, onAddImages, Modifier.padding(insets))
        } else {
            ImageGrid(
                images = images,
                selected = selected.orEmpty(),
                insets = insets,
                onClick = if (selected != null) selecting.onToggle else onOpen,
                onLongClick = selecting.onToggle
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GridTopBar(title: String, busy: Boolean, onBack: () -> Unit, onAddImages: (() -> Unit)?, menu: List<Action>) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
            }
        },
        actions = {
            if (onAddImages != null) {
                IconButton(onClick = onAddImages, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_images))
                }
            }
            MoreMenu(menu)
        }
    )
}

@Composable
private fun Empty(text: String, busy: Boolean, onAddImages: (() -> Unit)?, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onAddImages != null) {
            FilledTonalButton(onClick = onAddImages, enabled = !busy) { Text(stringResource(R.string.add_images)) }
        }
    }
}
