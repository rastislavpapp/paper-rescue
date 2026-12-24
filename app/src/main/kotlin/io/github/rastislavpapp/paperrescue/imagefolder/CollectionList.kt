/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.imagefolder

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val VERSION = 1

/** A collection. Names can repeat, so [id] tells collections apart. [images] are file names, in the order added. */
data class ImageCollection(val id: String, val name: String, val images: List<String>)

/**
 * What collections.json holds. [originals] maps a coloring page to its original. [pastOriginals] are originals whose
 * coloring page is gone. The last used collection is first in [collections].
 */
internal data class CollectionList(
    val originals: Map<String, String> = emptyMap(),
    val collections: List<ImageCollection> = emptyList(),
    val pastOriginals: Set<String> = emptySet()
) {

    /** The same list without files that are not in [existing]. */
    fun only(existing: Set<String>): CollectionList {
        val (paired, unpaired) = originals.entries.partition { it.key in existing }
        return CollectionList(
            paired.filter { it.value in existing }.associate { it.toPair() },
            collections.map { it.copy(images = it.images.filter(existing::contains)) },
            (pastOriginals + unpaired.map { it.value }).filter(existing::contains).toSet()
        )
    }

    fun isOriginal(image: String) = image in pastOriginals || originals.containsValue(image)

    fun toJson(): String = JSONObject()
        .put("version", VERSION)
        .put("originals", JSONObject(originals))
        .put("pastOriginals", JSONArray(pastOriginals))
        .put("collections", JSONArray(collections.map {
            JSONObject().put("id", it.id).put("name", it.name).put("images", JSONArray(it.images))
        }))
        .toString(2)

    companion object {

        /** Null if [json] is damaged, or written by a newer version of the app. */
        fun fromJson(json: String): CollectionList? = try {
            val list = JSONObject(json)
            if (list.getInt("version") != VERSION) null else {
                val originals = list.getJSONObject("originals")
                CollectionList(
                    originals.keys().asSequence().associateWith(originals::getString),
                    list.getJSONArray("collections").objects().map {
                        ImageCollection(
                            it.getString("id"),
                            it.getString("name"),
                            it.getJSONArray("images").strings().distinct()
                        )
                    },
                    list.optJSONArray("pastOriginals")?.strings().orEmpty().toSet()
                )
            }
        } catch (_: JSONException) {
            null
        }

        private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
        private fun JSONArray.strings() = (0 until length()).map(::getString)
    }
}
