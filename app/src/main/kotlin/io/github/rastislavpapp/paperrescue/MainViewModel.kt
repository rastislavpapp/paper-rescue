/*
 * Paper Rescue - turns a colored picture into a printed coloring page.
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
import io.github.rastislavpapp.paperrescue.common.PageExporter
import io.github.rastislavpapp.paperrescue.common.PictureReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "PaperRescue"

/** More pixels would not show on paper. */
private const val A4_LONG_SIDE_AT_300_DPI = 3508

sealed interface Screen {
    data object Start : Screen
    data object Converting : Screen
    data class Result(val page: Bitmap) : Screen
}

/** Holds what is on screen, so that turning the phone does not lose the page. */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    var screen by mutableStateOf<Screen>(Screen.Start)
        private set

    /** A short message to show once, then clear with [messageShown]. */
    @get:StringRes
    var message by mutableStateOf<Int?>(null)
        private set

    /** True while a page is being saved or prepared for sharing. */
    var busy by mutableStateOf(false)
        private set

    /** True when another app shared the picture, so Back returns to that app. */
    var openedByShare = false
        private set

    private var sharedPictureHandled = false
    private var conversion: Job? = null

    /** Opens a picture shared from another app. Later calls do nothing: the intent outlives a rotation. */
    fun openSharedPicture(picture: Uri?) {
        if (sharedPictureHandled) return
        sharedPictureHandled = true
        openedByShare = true
        if (picture == null) message = R.string.open_failed else open(picture)
    }

    fun open(picture: Uri) {
        conversion?.cancel()
        screen = Screen.Converting
        conversion = viewModelScope.launch {
            val page = attempt(R.string.open_failed) {
                toColoringPage(
                    PictureReader.read(getApplication(), picture, maxSide = A4_LONG_SIDE_AT_300_DPI)
                )
            }
            screen = if (page == null) Screen.Start else Screen.Result(page)
        }
    }

    fun backToStart() {
        conversion?.cancel()
        screen = Screen.Start
    }

    fun save(page: Bitmap) = whileBusy {
        val saved = attempt(R.string.save_failed) { PageExporter.saveToGallery(getApplication(), page) }
        if (saved != null) message = R.string.saved
    }

    fun share(page: Bitmap) = whileBusy {
        attempt(R.string.share_failed) { PageExporter.share(getApplication(), page) }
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
            Log.w(TAG, "Failed", e)
            message = failure
            null
        }
}
