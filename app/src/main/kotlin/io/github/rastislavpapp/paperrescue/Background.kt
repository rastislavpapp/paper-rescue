/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val TAG = "PaperRescue"

/** Runs [work] in the background. Returns null if it fails, after logging why. */
internal suspend fun <T : Any> inBackground(work: () -> T): T? =
    try {
        withContext(Dispatchers.IO) { work() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Cancelled work can still fail, but nobody is waiting for it anymore.
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Failed", e)
        null
    }
