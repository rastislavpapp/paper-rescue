/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

/**
 * Gets told how far the conversion of one image is, for showing it to the user.
 *
 * The conversion waits for each call to return, so return quickly. Calls come one at a time and in order, but can come
 * from different threads.
 *
 * To stop the conversion, throw an exception from a call. No more calls follow, and [ColoringPageConverter.convert]
 * throws the same exception, or a new one of the same class with the first as its cause. Between two calls the
 * conversion cannot be stopped.
 */
public interface ConversionProgress {

    /**
     * A round of a step begins. The first [round] is 1, and [ConversionStep.rounds] says how many the step has. Only
     * [ConversionStep.SMOOTHING] can skip some after the first, if the image has fewer rows of pixels than rounds.
     */
    public fun onRound(step: ConversionStep, round: Int) {}

    /** There is a new preview, which shows how the page looks so far. */
    public fun onPreview(preview: ConversionPreview) {}
}
