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
    /** The originals of the coloring pages among [images], without those that are among [images] themselves. */
    val originals: Set<String> = images.mapNotNull { contents.image(it)?.original }.toSet() - images

    /** Everything that goes if the user agrees. */
    val files: Set<String> = if (withOriginals) images + originals else images

    /** The names of the collections that lose an image. */
    val collections: List<String> =
        contents.collections.filter { it.images.any(files::contains) }.map { it.name }

    fun withOriginals(delete: Boolean) = Deletion(images, contents, delete)
}
