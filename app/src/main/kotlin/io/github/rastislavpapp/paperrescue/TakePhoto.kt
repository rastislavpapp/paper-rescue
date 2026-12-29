/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts.TakePicture

/**
 * Asks the phone's camera app to take a photo and write it to the given address. The answer is true if the camera app
 * says that it did, and false if the user cancelled.
 *
 * Android still gives the camera app access to that address by itself, but plans to stop. So the request to the camera
 * app gives it access explicitly.
 */
class TakePhoto : TakePicture() {

    override fun createIntent(context: Context, input: Uri): Intent = super.createIntent(context, input).apply {
        // The flags below give access to the addresses in the clip data.
        clipData = ClipData.newRawUri(null, input)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
}
