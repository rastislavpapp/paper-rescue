/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.common.PageProgress

/**
 * One image and what to do with it: [actions] are buttons under it, and [menu] is behind ⋮. [image] is null while it is
 * being made or opened, and [progress] tells how far that is, if known. A tap on the image shows it full screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageScreen(
    title: String,
    image: Bitmap?,
    actions: List<Action>,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    progress: PageProgress? = null,
    menu: List<Action> = emptyList()
) {
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    if (fullScreen && image != null) {
        FullScreenImage(image, title, snackbars, onClose = { fullScreen = false })
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                },
                actions = { MoreMenu(menu) }
            )
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .padding(16.dp)
        ) {
            if (image == null && progress != null) {
                PageProgressView(progress, sideBySide = maxWidth > maxHeight)
            } else if (image == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (maxWidth > maxHeight) {
                // A phone on its side has no room for buttons under the image.
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    WholeImage(image, title, onClick = { fullScreen = true }, Modifier.weight(1f).fillMaxHeight())
                    Buttons(actions, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    WholeImage(image, title, onClick = { fullScreen = true }, Modifier.weight(1f).fillMaxWidth())
                    Buttons(actions, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun WholeImage(image: Bitmap, description: String, onClick: () -> Unit, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        ImageOnWhite(
            image,
            description,
            Modifier.clickable(onClickLabel = stringResource(R.string.show_full_screen), onClick = onClick)
        )
    }
}

/** All the same rank, in the order given. */
@Composable
private fun Buttons(actions: List<Action>, modifier: Modifier) {
    Column(
        modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach {
            FilledTonalButton(
                onClick = it.onClick,
                enabled = it.enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(stringResource(it.label), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
