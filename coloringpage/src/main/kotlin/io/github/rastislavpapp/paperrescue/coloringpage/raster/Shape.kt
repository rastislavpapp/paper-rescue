/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Measures an area by the ellipse that is most like it: the one with the same middle, whose pixels are spread around it
 * as far as those of the area.
 */
internal class Shape(area: Blob, box: Box) {
    val middleX: Double
    val middleY: Double
    val halfLength: Double
    private val halfWidth: Double

    /** Whether it is rather tall than wide. */
    val isUpright: Boolean

    init {
        var x = 0.0
        var y = 0.0
        area.forEach {
            x += box.x(it)
            y += box.y(it)
        }
        middleX = x / area.size
        middleY = y / area.size

        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        area.forEach {
            val dx = box.x(it) - middleX
            val dy = box.y(it) - middleY
            xx += dx * dx
            yy += dy * dy
            xy += dx * dy
        }
        val average = (xx + yy) / 2 / area.size
        val difference = hypot((xx - yy) / 2, xy) / area.size
        // Half the length and width of the ellipse whose pixels are spread like that.
        halfLength = 2 * sqrt(average + difference)
        halfWidth = 2 * sqrt(max(average - difference, 0.1))
        isUpright = yy - xx > 2 * abs(xy)
    }

    /** How many times as long as wide. */
    val lengthToWidth: Double get() = halfLength / halfWidth

    fun distanceTo(other: Shape): Double = hypot(middleX - other.middleX, middleY - other.middleY)

    /**
     * How large the area is, compared with the ellipse: about 1 if it is an ellipse itself, less if it is ragged or
     * bent.
     */
    fun filledShare(size: Int): Double = size / (PI * halfLength * halfWidth)
}
