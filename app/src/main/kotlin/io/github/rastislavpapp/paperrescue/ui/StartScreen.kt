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
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import kotlinx.coroutines.launch

/**
 * One big card per activity, and a sidebar for everything else. While [imageSources] is set, a sheet over them asks
 * where the image for an activity comes from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(
    snackbars: SnackbarHostState,
    imageSources: ImageSources?,
    onColoringPage: () -> Unit,
    onCollections: () -> Unit,
    onGitHub: () -> Unit
) {
    // Not rememberDrawerState, which would show the sidebar open again after coming back from Collections, if that
    // screen covered this one before the sidebar had finished closing.
    val sidebar = remember { DrawerState(DrawerValue.Closed) }
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerContent = { Sidebar(sidebar, onCollections, onGitHub) },
        drawerState = sidebar
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { sidebar.open() } }) {
                            Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu))
                        }
                    }
                )
            },
            // The sheet would cover a message here, so it shows messages itself.
            snackbarHost = { if (imageSources == null) SnackbarHost(snackbars) }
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

    imageSources?.let { ImageSourcesSheet(it, snackbars) }
}

/** Slides in from the left, by the hamburger button or by a swipe. */
@Composable
private fun Sidebar(state: DrawerState, onCollections: () -> Unit, onGitHub: () -> Unit) {
    // With the state passed in, the Back button closes the sidebar instead of leaving the app.
    ModalDrawerSheet(state, drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Text(
            stringResource(R.string.app_name),
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
            style = MaterialTheme.typography.titleLarge
        )
        SidebarItem(state, R.string.collections, R.drawable.ic_collections, onCollections)
        SidebarItem(state, R.string.github, R.drawable.ic_github, onGitHub)
    }
}

/** Closes the sidebar as well as doing [onClick]. */
@Composable
private fun SidebarItem(state: DrawerState, @StringRes label: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    val scope = rememberCoroutineScope()
    NavigationDrawerItem(
        label = { Text(stringResource(label)) },
        selected = false,
        onClick = {
            scope.launch { state.close() }
            onClick()
        },
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        icon = { Icon(painterResource(icon), null) }
    )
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
