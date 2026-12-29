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
import io.github.rastislavpapp.paperrescue.cropping.Corners
import io.github.rastislavpapp.paperrescue.cropping.TvFinder
import kotlinx.coroutines.launch

/** A photo of which the user chooses a part. [tv] is the picture of a TV found in it, if any. */
class PhotoToCrop(val image: Bitmap, val tv: Corners?)

/**
 * The part of a photo that the user is choosing, on [Screen.Crop]. At first that is the picture of a TV, or the whole
 * photo if there is no TV in it. It lives as long as its screen, so the choice is still there when the user turns the
 * phone or comes back from the coloring page.
 */
class CropViewModel(onFailed: () -> Unit, load: () -> Bitmap) : ViewModel() {

    /** Null until it is ready. */
    var photo by mutableStateOf<PhotoToCrop?>(null)
        private set

    /** The corners of the chosen part. */
    var corners by mutableStateOf(Corners.WHOLE)
        private set

    init {
        viewModelScope.launch {
            val loaded = inBackground {
                val image = load()
                PhotoToCrop(image, TvFinder.find(image))
            } ?: return@launch onFailed()
            corners = loaded.tv ?: Corners.WHOLE
            photo = loaded
        }
    }

    /** Chooses another part. Does nothing if these corners cannot be used, such as when one is dragged past another. */
    fun choose(corners: Corners) {
        if (corners.isUsable) this.corners = corners
    }

    companion object {
        fun factory(onFailed: () -> Unit, load: () -> Bitmap) = viewModelFactory {
            initializer { CropViewModel(onFailed, load) }
        }
    }
}
