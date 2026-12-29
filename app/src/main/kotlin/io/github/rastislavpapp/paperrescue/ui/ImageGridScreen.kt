/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage

/**
 * "All images" or "Originals". The app fills them by itself, so the user cannot add or remove images, only delete them
 * from the phone. With [labelOriginals], a label tells originals from other images.
 */
@Composable
fun AutomaticListScreen(
    @StringRes title: Int,
    @StringRes whenEmpty: Int,
    images: List<KeptImage>,
    labelOriginals: Boolean,
    selecting: Selecting,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    selectionActions: List<Action>,
    imageMenu: (name: String) -> List<Action>
) = ImageGridScreen(
    title = stringResource(title),
    images = images,
    labelOriginals = labelOriginals,
    whenEmpty = stringResource(whenEmpty),
    selecting = selecting,
    busy = busy,
    snackbars = snackbars,
    onBack = onBack,
    onOpen = onOpen,
    selectionActions = selectionActions,
    imageMenu = imageMenu
)

/** Images to choose one from, by a tap. There is nothing else to do with them here. */
@Composable
fun ChooseImageScreen(
    title: String,
    whenEmpty: String,
    images: List<KeptImage>,
    labelOriginals: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onChoose: (name: String) -> Unit
) = ImageGridScreen(
    title = title,
    images = images,
    labelOriginals = labelOriginals,
    whenEmpty = whenEmpty,
    selecting = null,
    busy = false,
    snackbars = snackbars,
    onBack = onBack,
    onOpen = onChoose,
    selectionActions = emptyList(),
    imageMenu = null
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
    selectionActions: List<Action>,
    moreSelectionActions: List<Action>,
    imageMenu: (name: String) -> List<Action>,
    print: Action,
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
        selectionActions = selectionActions,
        moreSelectionActions = moreSelectionActions,
        imageMenu = imageMenu,
        mainAction = print.takeIf { images.isNotEmpty() },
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
 * Many images. A tap opens one, and a long press opens its [imageMenu] if there is one. [mainAction] is a button in the
 * top bar.
 *
 * "Select images" in the menu of the screen changes that: then a tap selects, and a bar at the bottom has
 * [selectionActions] and [moreSelectionActions] for all selected images. If [selecting] is null, the menu has no
 * "Select images".
 */
@Composable
private fun ImageGridScreen(
    title: String,
    images: List<KeptImage>,
    whenEmpty: String,
    selecting: Selecting?,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    selectionActions: List<Action>,
    imageMenu: ((name: String) -> List<Action>)?,
    labelOriginals: Boolean = true,
    moreSelectionActions: List<Action> = emptyList(),
    mainAction: Action? = null,
    menu: List<Action> = emptyList()
) {
    val selected = selecting?.selected

    if (selecting != null) BackHandler(enabled = selected != null, onBack = selecting.onEnd)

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
                val select = selecting?.takeIf { images.isNotEmpty() }
                    ?.let { Action(R.string.select_images, onClick = it.onStart) }
                GridTopBar(title, onBack, mainAction, menu = listOfNotNull(select) + menu)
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
            EmptyScreenText(whenEmpty, insets)
        } else {
            ImageGrid(
                images = images,
                labelOriginals = labelOriginals,
                selected = selected.orEmpty(),
                insets = insets,
                onClick = if (selected != null) selecting.onToggle else onOpen,
                menuOf = if (selected != null) null else imageMenu
            )
        }
    }
}

/** Says why a screen that lists images has none. */
@Composable
internal fun EmptyScreenText(text: String, insets: PaddingValues) = Text(
    text,
    Modifier.padding(insets).padding(32.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GridTopBar(title: String, onBack: () -> Unit, mainAction: Action?, menu: List<Action>) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
            }
        },
        actions = {
            mainAction?.let { TopBarButton(it) }
            MoreMenu(menu)
        }
    )
}

/** With text, unlike other buttons of a top bar, so that nobody has to guess what it does. */
@Composable
private fun TopBarButton(action: Action) {
    TextButton(onClick = action.onClick, enabled = action.enabled) {
        action.icon?.let {
            Icon(painterResource(it), null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(stringResource(action.label))
    }
}
