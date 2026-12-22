/*
 * Paper Rescue - turns a colored picture into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.core.net.toUri
import androidx.print.PrintHelper
import io.github.rastislavpapp.paperrescue.ui.PaperRescueTheme
import io.github.rastislavpapp.paperrescue.ui.ResultScreen
import io.github.rastislavpapp.paperrescue.ui.StartScreen

private const val GITHUB_PAGE = "https://github.com/rastislavpapp/paper-rescue"

class MainActivity : ComponentActivity() {

    private val model: MainViewModel by viewModels()

    /** The system photo picker. It hands over only the chosen picture, so it needs no permission. */
    private val pickPicture = registerForActivityResult(PickVisualMedia()) { picture ->
        if (picture != null) model.open(picture)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, whatever the phone is set to.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        // Reopening from the recent apps list repeats the old intent, but
        // access to its picture may be gone by then.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (intent.action == Intent.ACTION_SEND && !fromRecents) {
            model.openSharedPicture(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        }

        setContent {
            PaperRescueTheme {
                val snackbars = remember { SnackbarHostState() }

                val message = model.message
                LaunchedEffect(message) {
                    if (message != null) {
                        snackbars.showSnackbar(getString(message))
                        model.messageShown()
                    }
                }

                when (val screen = model.screen) {
                    Screen.Start -> StartScreen(
                        snackbars = snackbars,
                        onColoringPage = {
                            pickPicture.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                        },
                        onGitHub = ::openGitHub
                    )

                    Screen.Converting, is Screen.Result -> {
                        BackHandler(onBack = ::leavePage)
                        ResultScreen(
                            page = (screen as? Screen.Result)?.page,
                            busy = model.busy,
                            snackbars = snackbars,
                            onBack = ::leavePage,
                            onPrint = ::print,
                            onSave = { model.save(it) },
                            onShare = { model.share(it) }
                        )
                    }
                }
            }
        }
    }

    private fun leavePage() {
        if (model.openedByShare) finish() else model.backToStart()
    }

    /**
     * Opens the print dialog. PrintHelper turns the paper to suit the picture,
     * and the system picks the paper size for the phone's region.
     */
    private fun print(page: Bitmap) {
        try {
            PrintHelper(this).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }
                .printBitmap(getString(R.string.coloring_page), page)
        } catch (e: RuntimeException) {
            Log.w("PaperRescue", "Cannot print", e)
            model.show(R.string.print_failed)
        }
    }

    /** Hands the address to the browser, so the app itself needs no internet permission. */
    private fun openGitHub() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, GITHUB_PAGE.toUri()))
        } catch (e: ActivityNotFoundException) {
            model.show(R.string.no_browser)
        }
    }
}
