/*
 * Paper Rescue - turns a colored picture into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R

/** The finished page and what to do with it. [page] is null while it is being made. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(
    page: Bitmap?,
    busy: Boolean,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onPrint: (Bitmap) -> Unit,
    onSave: (Bitmap) -> Unit,
    onShare: (Bitmap) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.coloring_page)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                }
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
            if (page == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (maxWidth > maxHeight) {
                // A phone on its side has no room for buttons under the page.
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Page(page, Modifier.weight(1f).fillMaxHeight())
                    Buttons(page, busy, onPrint, onSave, onShare, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Page(page, Modifier.weight(1f).fillMaxWidth())
                    Buttons(page, busy, onPrint, onSave, onShare, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Page(page: Bitmap, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            bitmap = remember(page) { page.asImageBitmap() },
            contentDescription = stringResource(R.string.coloring_page)
        )
    }
}

/** All the same rank, in this order. "Add to collection" goes after Print once collections exist. */
@Composable
private fun Buttons(
    page: Bitmap,
    busy: Boolean,
    onPrint: (Bitmap) -> Unit,
    onSave: (Bitmap) -> Unit,
    onShare: (Bitmap) -> Unit,
    modifier: Modifier
) {
    Column(
        modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ResultButton(R.string.print, enabled = true) { onPrint(page) }
        ResultButton(R.string.save, enabled = !busy) { onSave(page) }
        ResultButton(R.string.share, enabled = !busy) { onShare(page) }
    }
}

@Composable
private fun ResultButton(@StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    }
}
