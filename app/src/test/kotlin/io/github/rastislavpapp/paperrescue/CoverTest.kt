/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CoverTest : AppTest() {

    @Test
    fun `the first image is the cover until the user sets another, and an empty collection has none`() {
        useFolderWith(FROZEN, CARS)
        assertEquals(CASTLE, coverOf("Frozen"))
        assertNull(coverOf("Cars"))

        doAndWait { model.setCover(idOf("Frozen"), OLAF) }

        assertEquals(OLAF, coverOf("Frozen"))
        assertEquals(listOf(CASTLE, OLAF), collections()["Frozen"])
        assertEquals(listOf("Frozen", "Cars"), collections().keys.toList())
    }

    @Test
    fun `a cover is remembered in the folder, and only once it is set`() {
        useFolderWith(FROZEN, CARS)
        doAndWait { model.renameCollection(idOf("Cars"), "Trucks") }
        assertFalse("cover" in storedList())

        doAndWait { model.setCover(idOf("Frozen"), OLAF) }

        assertTrue(""""cover": "$OLAF"""" in storedList())
        assertTrue(""""version": 1""" in storedList())
    }

    @Test
    fun `a stored cover is read`() {
        useFolderWith(FROZEN, CARS, covers = mapOf("Frozen" to OLAF))

        assertEquals(OLAF, coverOf("Frozen"))
    }

    @Test
    fun `a removed cover is replaced by the first image, also after it is added again`() {
        useFolderWith(FROZEN, CARS, covers = mapOf("Frozen" to OLAF))

        doAndWait { model.removeFromCollection(idOf("Frozen"), setOf(OLAF)) }
        assertEquals(CASTLE, coverOf("Frozen"))

        doAndWait { model.addTo(idOf("Frozen"), ImagesToAdd.InFolder(listOf(OLAF))) }
        assertEquals(CASTLE, coverOf("Frozen"))
    }

    @Test
    fun `a deleted cover is replaced by the first image`() {
        useFolderWith(FROZEN, CARS, covers = mapOf("Frozen" to OLAF))

        model.askToDelete(setOf(OLAF))
        doAndWait { model.confirmDeletion() }

        assertEquals(CASTLE, coverOf("Frozen"))
    }

    @Test
    fun `a cover lost elsewhere is replaced by the first image`() {
        useFolderWith(FROZEN, CARS, covers = mapOf("Frozen" to OLAF))
        folder.lose(OLAF)

        refresh()

        assertEquals(CASTLE, coverOf("Frozen"))
    }

    @Test
    fun `an image outside the collection cannot be its cover`() {
        useFolderWith(FROZEN, CARS)

        doAndWait { model.setCover(idOf("Cars"), OLAF) }

        assertEquals(R.string.change_failed, model.message?.text)
        assertNull(coverOf("Cars"))
    }

    private fun storedList() = folder.bytes("collections.json").decodeToString()

    private companion object {
        val FROZEN = "Frozen" to listOf(CASTLE, OLAF)
        val CARS = "Cars" to emptyList<String>()
    }
}
