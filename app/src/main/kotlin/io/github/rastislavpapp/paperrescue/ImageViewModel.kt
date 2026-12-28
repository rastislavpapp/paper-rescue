/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.rastislavpapp.paperrescue.common.PageProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * The image a screen shows, prepared in the background. It lives as long as its screen: closing the screen lets the
 * image go and stops the work.
 *
 * The work can report its progress, from any thread. Once the screen is closed, the next report throws a
 * [CancellationException], which ends the work. Until that report the work goes on and keeps its memory, even if
 * another screen has begun its own. Work that never reports runs to its end.
 */
class ImageViewModel(onFailed: () -> Unit, prepare: (report: (PageProgress) -> Unit) -> Bitmap) : ViewModel() {

    /** Null until it is ready. */
    var image by mutableStateOf<Bitmap?>(null)
        private set

    /** Null if the work has not reported any, and once the image is ready. */
    var progress by mutableStateOf<PageProgress?>(null)
        private set

    init {
        viewModelScope.launch {
            val report = { news: PageProgress ->
                ensureActive()
                progress = news
            }
            image = inBackground { prepare(report) } ?: return@launch onFailed()
            progress = null
        }
    }

    companion object {
        fun factory(onFailed: () -> Unit, prepare: (report: (PageProgress) -> Unit) -> Bitmap) = viewModelFactory {
            initializer { ImageViewModel(onFailed, prepare) }
        }
    }
}
