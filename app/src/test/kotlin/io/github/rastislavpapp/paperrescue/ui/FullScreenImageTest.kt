/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.rastislavpapp.paperrescue.FakeImageFolder
import io.github.rastislavpapp.paperrescue.FakeImages
import io.github.rastislavpapp.paperrescue.MainActivity
import io.github.rastislavpapp.paperrescue.PaperRescueApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val TITLE = "Shared image"

/** Looks at images full screen. Most tests open the app as another app does when it shares an image. */
@RunWith(RobolectricTestRunner::class)
class FullScreenImageTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val images = FakeImages.install()
    private lateinit var app: ActivityScenario<MainActivity>

    @After
    fun close() = app.close()

    @Test
    fun `a tap on the image shows it alone, without the system bars`() {
        open(square())
        assertTrue(systemBarsVisible())

        image().performClick()

        assertFullScreen()
        assertFalse(systemBarsVisible())
    }

    @Test
    fun `the close button goes back to the buttons`() {
        openFullScreen(square())

        compose.onNodeWithContentDescription("Close").performClick()

        assertNotFullScreen()
        assertTrue(systemBarsVisible())
    }

    @Test
    fun `Back closes only the full screen, even when zoomed in`() {
        openFullScreen(square())
        doubleTap()

        pressBack()

        assertNotFullScreen()
        assertEquals(Lifecycle.State.RESUMED, app.state)
    }

    @Test
    fun `turning the phone keeps the full screen and shows the whole image again`() {
        openFullScreen(square())
        val whole = imageBounds()
        doubleTap()

        app.recreate()
        waitForImage()

        assertFullScreen()
        assertSameSize(whole, imageBounds())
        pressBack()
        assertNotFullScreen()
    }

    @Test
    fun `a small image is enlarged to the width of the screen`() {
        openFullScreen(square(side = 10))

        assertEquals(screen().width, imageBounds().width, 1f)
    }

    @Test
    fun `a double tap zooms in three times, and another one back out`() {
        openFullScreen(square())
        val whole = imageBounds()

        doubleTap()
        assertEquals(whole.width * 3, imageBounds().width, 1f)

        doubleTap()
        assertSameSize(whole, imageBounds())
    }

    @Test
    fun `a single tap does nothing`() {
        openFullScreen(square())
        val before = imageBounds()

        compose.onRoot().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(1000)

        assertFullScreen()
        assertEquals(before, imageBounds())
    }

    @Test
    fun `pinching a large image stops at two screen pixels for each of its own`() {
        openFullScreen(square(side = 2000))

        repeat(5) { pinchOut() }

        assertEquals(4000f, imageBounds().width, 2f)
    }

    @Test
    fun `pinching a small image stops at three times the screen`() {
        openFullScreen(square(side = 10))

        repeat(5) { pinchOut() }

        assertEquals(screen().width * 3, imageBounds().width, 1f)
    }

    @Test
    fun `a transparent image has white behind it, and black around it in full screen`() {
        open(createBitmap(100, 100))
        assertEquals(Color.WHITE, centerColor())

        image().performClick()

        assertEquals(Color.WHITE, centerColor())
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(Color.BLACK, pixels[pixels.width / 2, pixels.height - 5].toArgb())
    }

    @Test
    fun `a message shows in full screen too`() {
        open(square())
        val snackbars = SnackbarHostState()
        app.onActivity {
            it.setContent {
                PaperRescueTheme { ImageScreen(TITLE, square(), emptyList(), snackbars, onBack = {}) }
            }
        }
        image().performClick()

        CoroutineScope(Dispatchers.Main).launch { snackbars.showSnackbar("Not saved") }
        compose.waitForIdle()

        compose.onNodeWithText("Not saved").assertIsDisplayed()
        assertFullScreen()
    }

    @Test
    fun `a new coloring page opens full screen too`() {
        open(createBitmap(100, 1).apply { eraseColor(Color.RED) })
        compose.onNodeWithText("Coloring page").performClick()
        // Only a finished coloring page can be shared from its screen.
        waitForText("Share")

        image("Coloring page").performClick()
        assertFullScreen()

        pressBack()
        assertNotFullScreen()
        compose.onNodeWithText("Share").assertExists()
    }

    @Test
    fun `Back from the full screen of an image in a list returns to the image, not to the list`() {
        val folder = FakeImageFolder.install()
        folder.gain("castle.png", square())
        val context = ApplicationProvider.getApplicationContext<PaperRescueApp>()
        runBlocking { context.imageFolder.use(folder.address) }
        app = ActivityScenario.launch(MainActivity::class.java)
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.onNodeWithText("Collections").performClick()
        waitForText("All images")
        compose.onNodeWithText("All images").performClick()
        waitForImage("castle.png")
        image("castle.png").performClick()
        waitForText("Print")

        image("castle.png").performClick()
        assertFullScreen()

        pressBack()
        assertNotFullScreen()

        pressBack()
        compose.onNodeWithText("Print").assertDoesNotExist()
        compose.onNodeWithText("All images").assertIsDisplayed()
    }

    @Test
    fun `a screen reader says what a tap on the image does`() {
        open(square())

        val tap = image().fetchSemanticsNode().config[SemanticsActions.OnClick]

        assertEquals("Show full screen", tap.label)
    }

    @Test
    fun `a zoomed image glides on after a flick`() {
        openFullScreen(square())
        doubleTap()
        val before = imageBounds()

        val finger = 40f
        flick(-finger)

        val moved = before.left - imageBounds().left
        assertTrue("Moved $moved", moved > finger + 10)
    }

    @Test
    fun `a zoomed image stops at its edges`() {
        openFullScreen(square())
        doubleTap()

        repeat(5) { flick(100f) }
        assertEquals(0f, imageBounds().left, 1f)

        repeat(10) { flick(-100f) }
        assertEquals(screen().right, imageBounds().right, 1f)
    }

    private fun square(side: Int = 100): Bitmap = createBitmap(side, side).apply { eraseColor(Color.RED) }

    private fun open(image: Bitmap) {
        val share = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .setAction(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_STREAM, images.add("castle.png", image))
        app = ActivityScenario.launch(share)
        waitForImage()
    }

    private fun openFullScreen(image: Bitmap) {
        open(image)
        image().performClick()
        assertFullScreen()
    }

    private fun waitForImage(description: String = TITLE) = waitFor(hasContentDescription(description))

    private fun waitForText(text: String) = waitFor(hasText(text))

    private fun waitFor(what: SemanticsMatcher) {
        compose.waitUntil(10_000) { compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }
        // Lets the previous screen finish leaving.
        compose.waitForIdle()
    }

    private fun image(description: String = TITLE) = compose.onNodeWithContentDescription(description)

    /** Moves a finger quickly sideways, by [distance] pixels, and lifts it while it moves. */
    private fun flick(distance: Float) {
        compose.onRoot().performTouchInput { swipe(center, center + Offset(distance, 0f), durationMillis = 50) }
        compose.waitForIdle()
    }

    private fun doubleTap() {
        compose.onRoot().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
    }

    private fun pinchOut() {
        compose.onRoot().performTouchInput {
            val near = Offset(20f, 0f)
            val far = Offset(150f, 0f)
            pinch(center - near, center - far, center + near, center + far)
        }
        compose.waitForIdle()
    }

    private fun pressBack() {
        app.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun assertFullScreen() {
        compose.onNodeWithContentDescription("Close").assertIsDisplayed()
        compose.onNodeWithText("Print").assertDoesNotExist()
    }

    private fun assertNotFullScreen() {
        compose.onNodeWithContentDescription("Close").assertDoesNotExist()
        compose.onNodeWithText("Print").assertIsDisplayed()
    }

    private fun assertSameSize(expected: Rect, actual: Rect) = assertEquals(expected.width, actual.width, 1f)

    private fun screen(): Rect = compose.onRoot().fetchSemanticsNode().boundsInRoot

    /** Where the image is, including the parts beyond the edges of the screen. */
    private fun imageBounds(): Rect =
        image().fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow(clipBounds = false)

    private fun centerColor(): Int {
        val pixels = image().captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2].toArgb()
    }

    private fun systemBarsVisible(): Boolean {
        compose.waitForIdle()
        var visible = false
        app.onActivity {
            visible = it.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.statusBars())
        }
        return visible
    }
}
