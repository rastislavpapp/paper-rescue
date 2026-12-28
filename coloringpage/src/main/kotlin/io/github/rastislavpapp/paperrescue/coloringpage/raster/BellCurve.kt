/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

import kotlin.math.ceil
import kotlin.math.exp

/**
 * Weights for averaging a pixel with those around it: high for the pixel itself, and falling off with the distance like
 * the bell curve of a normal distribution.
 */
internal object BellCurve {

    /**
     * The weight of the pixel itself, which is 1, and of those up to [reach] pixels away. A higher [sigma] falls off
     * more slowly.
     */
    fun weights(sigma: Double, reach: Int): FloatArray =
        FloatArray(reach + 1) { exp(-0.5 * it * it / (sigma * sigma)).toFloat() }

    /** Like [weights], but the weights of all pixels, on both sides, add up to 1. */
    fun blurWeights(sigma: Double): FloatArray {
        val weights = weights(sigma, reach = ceil(3 * sigma).toInt())
        val total = 2 * weights.sum() - weights[0]
        for (k in weights.indices) weights[k] /= total
        return weights
    }
}
