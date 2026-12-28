/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

/**
 * Turns an image into a coloring page: black and gray lines on white, to be printed and colored by hand.
 *
 * Lines appear along drawn outlines, and where a darker color meets a lighter one. Large areas stay light, even dark
 * ones, to leave room for coloring. Only very small ones, such as a pupil, may be filled in.
 *
 * Get a converter from [ColoringPageConverterFactory]. The same converter can be used for any number of images.
 */
public interface ColoringPageConverter {

    /** The length in pixels that the longer side of every image must have. Scale an image to it before converting. */
    public val longSide: Int

    /**
     * Converts one image and returns the pixels of its coloring page, which has the same [width] and [height].
     *
     * Both the image, in [pixels], and the page are given as one color for each pixel, row by row from the top. The
     * lowest byte of a color is blue, the next one green and the third one red. The highest byte, transparency, is
     * ignored in the image, so draw an image with transparent parts on white first. The page has no transparent parts.
     *
     * This is slow, so call it in the background, and use [progress] to show how far it is, or to stop it. Several
     * threads may use one converter at once.
     *
     * @throws IllegalArgumentException if the longer side is not [longSide], or if the number of [pixels] is not
     * [width] times [height]
     */
    public fun convert(
        pixels: IntArray,
        width: Int,
        height: Int,
        progress: ConversionProgress = object : ConversionProgress {}
    ): IntArray
}
