/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.content.Context
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.common.ImageLoader
import io.github.rastislavpapp.paperrescue.imagefolder.KeptImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LONG_SIDE = 384
private const val CACHE_BYTES = 48 * 1024 * 1024

/**
 * A small version of an image, decoded at about the size it is shown at. [description] is null where the text beside it
 * says enough.
 */
@Composable
fun Thumbnail(image: KeptImage, description: String?, modifier: Modifier) {
    val context = LocalContext.current
    val key = "${image.uri} ${image.modified}"
    val state by produceState(Thumbnails.cached(key), key) {
        if (value == null) value = Thumbnails.load(context, image, key)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val loaded = state
        if (loaded is Small.Image) {
            Image(loaded.bitmap, description, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        } else if (loaded is Small.Broken) {
            Icon(
                painterResource(R.drawable.ic_broken_image), description, Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private sealed interface Small {
    class Image(val bitmap: ImageBitmap) : Small
    data object Broken : Small
}

private object Thumbnails {

    /** Decoding many large images at once would use too much memory. */
    private val fewAtOnce = Dispatchers.IO.limitedParallelism(4)

    private val cache = object : LruCache<String, Small.Image>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Small.Image) = value.bitmap.width * value.bitmap.height * 4
    }

    fun cached(key: String): Small? = cache.get(key)

    suspend fun load(context: Context, image: KeptImage, key: String): Small = withContext(fewAtOnce) {
        try {
            val bitmap = ImageLoader.load(context, image.uri, maxSide = LONG_SIDE).asImageBitmap()
            Small.Image(bitmap).also { cache.put(key, it) }
        } catch (e: Exception) {
            Log.w("PaperRescue", "Cannot show ${image.name}", e)
            Small.Broken
        }
    }
}
