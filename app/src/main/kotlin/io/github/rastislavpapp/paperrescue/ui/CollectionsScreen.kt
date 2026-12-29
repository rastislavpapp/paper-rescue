/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents

/** "All images", then "Originals" if there are any, then all collections with the last used one first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(
    contents: FolderContents,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onAllImages: () -> Unit,
    onOriginals: () -> Unit,
    onCollection: (id: String) -> Unit,
    onCreate: (name: String) -> Unit
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) {
        NameDialog(
            title = R.string.new_collection,
            confirm = R.string.create,
            onDone = {
                naming = false
                onCreate(it)
            },
            onCancel = { naming = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.collections)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(onClick = { naming = true }, enabled = !busy) {
                        Text(stringResource(R.string.new_collection))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                ListCard(stringResource(R.string.all_images), contents.images.size, onAllImages) {
                    Cover(image = null, icon = R.drawable.ic_image)
                }
            }
            if (contents.originals.isNotEmpty()) {
                item {
                    ListCard(stringResource(R.string.originals), contents.originals.size, onOriginals) {
                        Cover(image = null, icon = R.drawable.ic_image)
                    }
                }
            }
            if (contents.collections.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.collections_empty),
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(contents.collections, key = { it.id }) {
                ListCard(it.name, contents.imagesIn(it).size, onClick = { onCollection(it.id) }) {
                    Cover(contents.coverOf(it))
                }
            }
        }
    }
}

@Composable
private fun ListCard(name: String, images: Int, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            Modifier.padding(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            cover()
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("$images", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
