/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R

/**
 * What happens when the user picks a source of images. [onCollections] is null while the user has not picked an image
 * folder, and then the sheet does not offer the collections. Without [enabled], no source can be picked.
 */
class ImageSources(
    val enabled: Boolean,
    val onPhotos: () -> Unit,
    val onCamera: () -> Unit,
    val onCollections: (() -> Unit)?,
    val onClose: () -> Unit
)

/**
 * Asks where an image comes from. The sheet does not say what the image is for, so that every activity can use it.
 *
 * It covers the bottom of the screen, where messages appear, so it shows them itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageSourcesSheet(sources: ImageSources, snackbars: SnackbarHostState) {
    ModalBottomSheet(
        onDismissRequest = sources.onClose,
        // Otherwise a phone on its side would show only a part of the sheet at first.
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Source(R.string.photos_on_phone, R.drawable.ic_image, sources.enabled, sources.onPhotos)
            Source(R.string.camera, R.drawable.ic_camera, sources.enabled, sources.onCamera)
            sources.onCollections?.let {
                Source(R.string.collections, R.drawable.ic_collections, sources.enabled, it)
            }
            SnackbarHost(snackbars)
        }
    }
}

@Composable
private fun Source(@StringRes label: Int, @DrawableRes icon: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null)
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    }
}
