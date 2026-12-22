/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.rastislavpapp.paperrescue.coloringpage.toColoringPage
import io.github.rastislavpapp.paperrescue.common.ImageExporter
import io.github.rastislavpapp.paperrescue.common.ImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "PaperRescue"

/** More pixels would not show on paper. */
private const val A4_LONG_SIDE_AT_300_DPI = 3508

sealed interface Screen {
    data object Start : Screen
    data object Converting : Screen
    data class Result(val image: Bitmap) : Screen
}

/** Holds what is on screen, so that turning the phone does not lose the image. */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    var screen by mutableStateOf<Screen>(Screen.Start)
        private set

    /** A short message to show once, then clear with [messageShown]. */
    @get:StringRes
    var message by mutableStateOf<Int?>(null)
        private set

    /** True while an image is being saved or prepared for sharing. */
    var busy by mutableStateOf(false)
        private set

    /** True when another app shared the image, so Back returns to that app. */
    var openedByShare = false
        private set

    private var sharedImageHandled = false
    private var conversion: Job? = null

    /** Opens an image shared from another app. Later calls do nothing: the intent outlives a rotation. */
    fun openSharedImage(image: Uri?) {
        if (sharedImageHandled) return
        sharedImageHandled = true
        openedByShare = true
        if (image == null) message = R.string.open_failed else open(image)
    }

    fun open(image: Uri) {
        conversion?.cancel()
        screen = Screen.Converting
        conversion = viewModelScope.launch {
            val coloringPage = attempt(R.string.open_failed) {
                toColoringPage(
                    ImageLoader.load(getApplication(), image, maxSide = A4_LONG_SIDE_AT_300_DPI)
                )
            }
            screen = if (coloringPage == null) Screen.Start else Screen.Result(coloringPage)
        }
    }

    fun backToStart() {
        conversion?.cancel()
        screen = Screen.Start
    }

    fun save(image: Bitmap) = whileBusy {
        val saved = attempt(R.string.save_failed) { ImageExporter.saveToGallery(getApplication(), image) }
        if (saved != null) message = R.string.saved
    }

    fun share(image: Bitmap) = whileBusy {
        attempt(R.string.share_failed) { ImageExporter.share(getApplication(), image) }
    }

    fun show(@StringRes text: Int) {
        message = text
    }

    fun messageShown() {
        message = null
    }

    private fun whileBusy(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                work()
            } finally {
                busy = false
            }
        }
    }

    /** Runs [work] in the background. If it fails, shows [failure] and returns null. */
    private suspend fun <T : Any> attempt(@StringRes failure: Int, work: () -> T): T? =
        try {
            withContext(Dispatchers.IO) { work() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Cancelled work can still fail, but nobody is waiting for it anymore.
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Failed", e)
            message = failure
            null
        }
}
