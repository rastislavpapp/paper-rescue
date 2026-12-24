/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R

/** One big card per activity, and a menu for everything else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(
    snackbars: SnackbarHostState,
    onColoringPage: () -> Unit,
    onCollections: () -> Unit,
    onGitHub: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                navigationIcon = { Menu(onCollections, onGitHub) }
            )
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(insets)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ActivityCard(
                title = R.string.coloring_page,
                description = R.string.coloring_page_description,
                icon = R.drawable.ic_coloring_page,
                color = Crayon.Red,
                onClick = onColoringPage
            )

            // Placeholders that do nothing yet. Remove them before the first release.
            ActivityCard(
                title = R.string.activity_2,
                description = R.string.placeholder_description,
                icon = R.drawable.ic_placeholder,
                color = Crayon.Green,
                onClick = {}
            )
            ActivityCard(
                title = R.string.activity_3,
                description = R.string.placeholder_description,
                icon = R.drawable.ic_placeholder,
                color = Crayon.Blue,
                onClick = {}
            )
            ActivityCard(
                title = R.string.activity_4,
                description = R.string.placeholder_description,
                icon = R.drawable.ic_placeholder,
                color = Crayon.Orange,
                onClick = {}
            )
        }
    }
}

/** The hamburger menu. */
@Composable
private fun Menu(onCollections: () -> Unit, onGitHub: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.collections)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_collections), null) },
                onClick = {
                    open = false
                    onCollections()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.github)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_github), null) },
                onClick = {
                    open = false
                    onGitHub()
                }
            )
        }
    }
}

/** The whole card is one button. Its crayon color tells the activities apart at a glance. */
@Composable
private fun ActivityCard(
    @StringRes title: Int,
    @StringRes description: Int,
    @DrawableRes icon: Int,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        // The row is as tall as its text, and the color block fills that height.
        Row(
            modifier = Modifier.heightIn(min = 96.dp).height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.fillMaxHeight().width(84.dp).background(color),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(icon), null, Modifier.size(44.dp), tint = Crayon.Ink)
            }
            Column(
                modifier = Modifier.weight(1f).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
