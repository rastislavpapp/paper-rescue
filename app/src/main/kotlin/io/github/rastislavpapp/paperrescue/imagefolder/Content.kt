/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.imagefolder

import java.io.File
import java.io.InputStream

private const val BLOCK_BYTES = 64 * 1024

/**
 * What the user wants to keep, to compare with the files in the image folder or to store in a new one. It has [size]
 * bytes, and [open] gives them from the start each time.
 */
internal class Content(val size: Long, val open: () -> InputStream) {

    constructor(file: File) : this(file.length(), file::inputStream)
    constructor(bytes: ByteArray) : this(bytes.size.toLong(), bytes::inputStream)

    /** Whether [other] has exactly the same bytes. Stops reading at the first difference. Does not close [other]. */
    fun isSameAs(other: InputStream): Boolean = open().use { mine ->
        val block = ByteArray(BLOCK_BYTES)
        val otherBlock = ByteArray(BLOCK_BYTES)
        var read: Int
        do {
            read = mine.readNBytes(block, 0, BLOCK_BYTES)
            val otherRead = other.readNBytes(otherBlock, 0, BLOCK_BYTES)
            if (read != otherRead || !block.contentEquals(otherBlock)) return false
            // Fewer bytes than asked for means that both have ended.
        } while (read == BLOCK_BYTES)
        true
    }
}
