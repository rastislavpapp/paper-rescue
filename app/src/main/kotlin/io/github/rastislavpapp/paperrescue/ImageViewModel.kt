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
import kotlinx.coroutines.launch

/**
 * The image a screen shows, prepared in the background. It lives as long as its screen: closing the screen stops the
 * work and lets the image go.
 */
class ImageViewModel(onFailed: () -> Unit, prepare: () -> Bitmap) : ViewModel() {

    /** Null until it is ready. */
    var image by mutableStateOf<Bitmap?>(null)
        private set

    init {
        viewModelScope.launch {
            image = inBackground(prepare) ?: return@launch onFailed()
        }
    }

    companion object {
        fun factory(onFailed: () -> Unit, prepare: () -> Bitmap) = viewModelFactory {
            initializer { ImageViewModel(onFailed, prepare) }
        }
    }
}
