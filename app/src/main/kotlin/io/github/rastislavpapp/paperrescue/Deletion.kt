/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents

/**
 * What the user is asked to confirm: deleting [images], and their originals too if [withOriginals] is set.
 * Images go by their file names.
 */
class Deletion(
    val images: Set<String>,
    private val contents: FolderContents,
    val withOriginals: Boolean = false
) {
    /**
     * The originals that can go with the coloring pages among [images]. Leaves out those that are among [images]
     * themselves, and those that another coloring page still uses.
     */
    val originals: Set<String> = run {
        val (deleted, staying) = contents.images.partition { it.name in images }
        deleted.mapNotNull { it.original }.toSet() - images - staying.mapNotNull { it.original }.toSet()
    }

    /** Everything that goes if the user agrees. */
    val files: Set<String> = if (withOriginals) images + originals else images

    /** The names of the collections that lose an image. */
    val collections: List<String> =
        contents.collections.filter { it.images.any(files::contains) }.map { it.name }

    fun withOriginals(delete: Boolean) = Deletion(images, contents, delete)
}
