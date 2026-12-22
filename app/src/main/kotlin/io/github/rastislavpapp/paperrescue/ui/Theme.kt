/*
 * Paper Rescue - turns a colored picture into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Background = Color(0xFF121212)
private val Raised = Color(0xFF242424)
private val Button = Color(0xFF333333)
private val Text = Color(0xFFEDEDED)
private val QuietText = Color(0xFFBDBDBD)

/** Grays only: the color comes from the crayons and the pictures. */
private val Colors = darkColorScheme(
    primary = Text,
    onPrimary = Background,
    secondaryContainer = Button,
    onSecondaryContainer = Text,
    // Same as the background color in colors.xml.
    background = Background,
    onBackground = Text,
    surface = Background,
    onSurface = Text,
    onSurfaceVariant = QuietText,
    surfaceContainer = Raised,
    inverseSurface = Text,
    inverseOnSurface = Background
)

/** One color per activity on the start screen, with [Ink] for the icons on top. */
object Crayon {
    val Red = Color(0xFFF0997B)
    val Green = Color(0xFF5DCAA5)
    val Blue = Color(0xFF85B7EB)
    val Orange = Color(0xFFEF9F27)
    val Ink = Color(0xFF1A1A1A)
}

/** Dark only, on purpose. */
@Composable
fun PaperRescueTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
