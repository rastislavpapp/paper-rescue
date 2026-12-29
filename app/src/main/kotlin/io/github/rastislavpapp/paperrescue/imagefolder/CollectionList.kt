/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.imagefolder

import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val VERSION = 1

private val JSON = Json {
    prettyPrint = true
    encodeDefaults = true
    // Leaves out the cover while the user has not set one.
    explicitNulls = false
    ignoreUnknownKeys = true
}

/**
 * A collection. Names can repeat, so [id] tells collections apart. [images] are file names, in the order added.
 *
 * [chosenCover] is the one of [images] that the user set as the cover, or null if the user set none.
 * [FolderContents.coverOf] says which cover to show.
 */
@Serializable
data class ImageCollection(
    val id: String,
    val name: String,
    val images: List<String>,
    @SerialName("cover") val chosenCover: String? = null
) {
    /** The same collection with other images. It forgets a chosen cover that is not among them. */
    internal fun withImages(images: List<String>) =
        copy(images = images, chosenCover = chosenCover?.takeIf(images::contains))
}

/**
 * What the app remembers about the images in the image folder: the collections they are in, and which image is the
 * original of which coloring page. It is stored in the same folder, as collections.json. Images go by their file names.
 *
 * The last used collection is first in [collections]. [originals] maps a coloring page to its original, and several can
 * have the same one. [pastOriginals] are originals whose coloring page is gone or got another original, and may be
 * missing from the file.
 */
@Serializable
internal data class CollectionList(
    @Required private val version: Int = VERSION,
    @Required val originals: Map<String, String> = emptyMap(),
    @Required val collections: List<ImageCollection> = emptyList(),
    val pastOriginals: Set<String> = emptySet()
) {

    /** The same list without files that are not in [existing]. */
    fun only(existing: Set<String>): CollectionList {
        val (paired, unpaired) = originals.entries.partition { it.key in existing }
        return copy(
            originals = paired.filter { it.value in existing }.associate { it.toPair() },
            collections = collections.map { it.withImages(it.images.filter(existing::contains)) },
            pastOriginals = (pastOriginals + unpaired.map { it.value }).filter(existing::contains).toSet()
        )
    }

    /**
     * The same list with [original] as the original of [coloringPage]. If the page had another one, that one moves to
     * [pastOriginals]. An image is never its own original.
     */
    fun withOriginal(coloringPage: String, original: String): CollectionList {
        // The conversion can leave an image as it was, for example a blank one.
        if (coloringPage == original) return this
        val replaced = originals[coloringPage]?.takeIf { it != original }
        return copy(
            originals = originals + (coloringPage to original),
            pastOriginals = pastOriginals + listOfNotNull(replaced)
        )
    }

    fun isOriginal(image: String) = image in pastOriginals || originals.containsValue(image)

    fun toJson(): String = JSON.encodeToString(this)

    companion object {

        /** Null if [json] is damaged, or written by a newer version of the app. */
        fun fromJson(json: String): CollectionList? = try {
            JSON.decodeFromString<CollectionList>(json).takeIf { it.version == VERSION }?.withoutRepeatedImages()
        } catch (_: SerializationException) {
            null
        }

        private fun CollectionList.withoutRepeatedImages() =
            copy(collections = collections.map { it.copy(images = it.images.distinct()) })
    }
}
