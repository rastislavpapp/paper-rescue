/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The permissions the owner has approved. If the test fails after adding or updating a dependency, that dependency
 * brings the new permission. Ask the owner before adding anything here, see "Fewest permissions" in AGENTS.md.
 */
private val APPROVED = emptySet<String>()

@RunWith(RobolectricTestRunner::class)
class PermissionsTest {

    @Test
    fun `the app requests only approved permissions, also counting those of its dependencies`() {
        val app = ApplicationProvider.getApplicationContext<PaperRescueApp>()

        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)

        assertEquals(APPROVED, info.requestedPermissions.orEmpty().toSet())
    }
}
