/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.imagefolder

import android.graphics.BitmapFactory
import io.github.rastislavpapp.paperrescue.common.OriginalCopy

private val EXTENSIONS_BY_TYPE = mapOf(
    "image/jpeg" to "jpg",
    "image/png" to "png",
    "image/webp" to "webp",
    "image/gif" to "gif",
    "image/heif" to "heif",
    "image/heic" to "heic",
    "image/avif" to "avif",
    "image/bmp" to "bmp"
)
private val EXTENSIONS = EXTENSIONS_BY_TYPE.values + "jpeg"

/** File names can have 255 bytes. This leaves room for a number and an ending. */
private const val LONGEST_BASE_BYTES = 200

internal class PairOfNames(val original: String, val coloringPage: String)

/** Names for an original and its coloring page, neither of them in [taken]. */
internal fun unusedNames(original: OriginalCopy, taken: Set<String>): PairOfNames =
    namesFor(original).first { !taken.containsName(it.original) && !taken.containsName(it.coloringPage) }

/** A name for an image that is stored without a coloring page beside it. It is not in [taken]. */
internal fun unusedName(original: OriginalCopy, taken: Set<String>): String =
    namesFor(original).map { it.original }.first { !taken.containsName(it) }

/** A name for a coloring page of the image that has the name [original] in the folder. It is not in [taken]. */
internal fun unusedColoringPageName(original: String, taken: Set<String>): String =
    numbered(usableBase(original.substringBeforeLast('.'))).map(::coloringPageName).first { !taken.containsName(it) }

private fun coloringPageName(base: String) = "$base-coloring-page.png"

/** The names to try for an original and its coloring page, the best first. */
private fun namesFor(original: OriginalCopy): Sequence<PairOfNames> {
    val name = original.name.orEmpty()
    val named = name.substringAfterLast('.', "").takeIf { it.lowercase() in EXTENSIONS }
    val extension = named ?: extensionFromContent(original) ?: "jpg"
    val base = usableBase(if (named == null) name else name.substringBeforeLast('.'))

    return numbered(base).map { PairOfNames("$it.$extension", coloringPageName(it)) }
}

/** castle, castle-2, castle-3... */
internal fun numbered(base: String): Sequence<String> =
    sequenceOf(base) + generateSequence(2) { it + 1 }.map { "$base-$it" }

/** The phone's storage sees no difference between A and a. */
internal fun Set<String>.containsName(name: String) = any { it.equals(name, ignoreCase = true) }

private fun extensionFromContent(original: OriginalCopy): String? {
    val onlyLook = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(original.file.path, onlyLook)
    return EXTENSIONS_BY_TYPE[onlyLook.outMimeType]
}

private fun usableBase(name: String): String {
    // A leading dot would hide the file.
    var base = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trimStart('.')
    while (base.toByteArray().size > LONGEST_BASE_BYTES) {
        base = base.dropLast(if (base.last().isLowSurrogate()) 2 else 1)
    }
    return base.trim().ifEmpty { "image" }
}
