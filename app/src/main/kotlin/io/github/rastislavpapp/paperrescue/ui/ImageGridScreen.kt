/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage

@Composable
fun AllImagesScreen(
    images: List<KeptImage>,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    onDelete: (names: Set<String>) -> Unit
) = ImageGridScreen(
    title = stringResource(R.string.all_images),
    images = images,
    whenEmpty = stringResource(R.string.all_images_empty),
    busy = busy,
    snackbars = snackbars,
    onBack = onBack,
    onOpen = onOpen,
    selectionAction = stringResource(R.string.delete),
    onSelectionAction = onDelete
)

@Composable
fun CollectionScreen(
    collection: ImageCollection,
    images: List<KeptImage>,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    onRemove: (names: Set<String>) -> Unit,
    onRename: (name: String) -> Unit,
    onDelete: () -> Unit
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    ImageGridScreen(
        title = collection.name,
        images = images,
        whenEmpty = stringResource(R.string.collection_empty),
        busy = busy,
        snackbars = snackbars,
        onBack = onBack,
        onOpen = onOpen,
        selectionAction = stringResource(R.string.remove),
        onSelectionAction = onRemove
    ) {
        CollectionMenu(enabled = !busy, onRename = { renaming = true }, onDelete = { deleting = true })
    }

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

@Composable
private fun CollectionMenu(enabled: Boolean, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.rename_collection)) },
                onClick = {
                    open = false
                    onRename()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_collection)) },
                onClick = {
                    open = false
                    onDelete()
                }
            )
        }
    }
}

/** Small versions of many images. A long press selects one, and then a tap selects more. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageGridScreen(
    title: String,
    images: List<KeptImage>,
    whenEmpty: String,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (name: String) -> Unit,
    selectionAction: String,
    onSelectionAction: (names: Set<String>) -> Unit,
    menu: @Composable RowScope.() -> Unit = {}
) {
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    // An image can be gone while it is still chosen here.
    val selected = images.map { it.name }.filter(chosen::contains).toSet()
    val selecting = selected.isNotEmpty()

    fun toggle(name: String) {
        chosen = (if (name in selected) selected - name else selected + name).toList()
    }

    // Otherwise a later image with the same name would come up selected.
    LaunchedEffect(images) { chosen = selected.toList() }

    BackHandler(enabled = selecting) { chosen = emptyList() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selecting) stringResource(R.string.selected_count, selected.size) else title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (selecting) chosen = emptyList() else onBack() }) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                },
                actions = {
                    if (selecting) {
                        TextButton(onClick = { onSelectionAction(selected) }, enabled = !busy) {
                            Text(selectionAction)
                        }
                    } else {
                        menu()
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        if (images.isEmpty()) {
            Text(
                whenEmpty,
                Modifier.padding(insets).padding(32.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(images, key = { it.name }) { image ->
                GridImage(
                    image = image,
                    selected = image.name in selected,
                    onClick = { if (selecting) toggle(image.name) else onOpen(image.name) },
                    onLongClick = { toggle(image.name) }
                )
            }
        }
    }
}

@Composable
private fun GridImage(image: KeptImage, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (selected) Modifier.border(4.dp, Crayon.Blue, shape) else Modifier)
            .semantics { this.selected = selected }
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = stringResource(R.string.select),
                onLongClick = onLongClick
            )
    ) {
        Thumbnail(image, image.name, Modifier.matchParentSize().padding(4.dp))
        if (image.isOriginal) {
            Text(
                stringResource(R.string.original),
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(Crayon.Ink, shape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
