/*
 * Paper Rescue - turns a colored image into a printed coloring page.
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionStep
import io.github.rastislavpapp.paperrescue.common.PageProgress

/** All steps of making a coloring page, in order. Null is opening the image, which comes before the conversion. */
private val AllSteps: List<ConversionStep?> = listOf(null) + ConversionStep.entries

/** What the user reads for a step. */
@get:StringRes
private val ConversionStep?.label: Int
    get() = when (this) {
        null -> R.string.step_opening
        ConversionStep.DRAWN_OUTLINES -> R.string.step_drawn_outlines
        ConversionStep.SOLID_AREAS -> R.string.step_solid_areas
        ConversionStep.SURROUNDINGS -> R.string.step_surroundings
        ConversionStep.SMOOTHING -> R.string.step_smoothing
        ConversionStep.TEXTURE -> R.string.step_texture
        ConversionStep.LINES -> R.string.step_lines
    }

/** How the coloring page looks so far, with the list of steps under it, or beside it if [sideBySide]. */
@Composable
fun PageProgressView(progress: PageProgress, sideBySide: Boolean) {
    if (sideBySide) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Preview(progress.preview, Modifier.weight(1f).fillMaxHeight())
            Steps(progress, Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Preview(progress.preview, Modifier.weight(1f).fillMaxWidth())
            Steps(progress, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Preview(preview: Bitmap?, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (preview != null) {
            Image(
                bitmap = remember(preview) { preview.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun Steps(progress: PageProgress, modifier: Modifier) {
    val current = AllSteps.indexOf(progress.step)
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AllSteps.forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    if (i < current) {
                        Icon(painterResource(R.drawable.ic_check), stringResource(R.string.step_done))
                    } else if (i == current) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
                Text(
                    text = if (i == current) step.labelWithRound(progress.round) else stringResource(step.label),
                    color = with(MaterialTheme.colorScheme) { if (i == current) onSurface else onSurfaceVariant },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** Says which round it is, if the step has several. */
@Composable
private fun ConversionStep?.labelWithRound(round: Int): String {
    val label = stringResource(label)
    if (this == null || rounds == 1) return label
    return stringResource(R.string.step_round, label, round, rounds)
}
