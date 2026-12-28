/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage

/**
 * Small versions of many images. Those in [selected] have a border. Those in [inCollection] are dimmed and do not react
 * to a tap: the user is picking images for a collection, and these are in it already.
 */
@Composable
fun ImageGrid(
    images: List<KeptImage>,
    selected: Set<String>,
    insets: PaddingValues,
    onClick: (name: String) -> Unit,
    onLongClick: (name: String) -> Unit,
    inCollection: Set<String> = emptySet()
) {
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
                inCollection = image.name in inCollection,
                onClick = { onClick(image.name) },
                onLongClick = { onLongClick(image.name) }
            )
        }
    }
}

@Composable
private fun GridImage(
    image: KeptImage,
    selected: Boolean,
    inCollection: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = MaterialTheme.shapes.small
    val alreadyThere = stringResource(R.string.already_in_collection)
    Box(
        Modifier
            .aspectRatio(1f)
            .alpha(if (inCollection) DISABLED_ALPHA else 1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (selected) Modifier.border(4.dp, Crayon.Blue, shape) else Modifier)
            .semantics {
                this.selected = selected
                if (inCollection) stateDescription = alreadyThere
            }
            .combinedClickable(
                enabled = !inCollection,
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
