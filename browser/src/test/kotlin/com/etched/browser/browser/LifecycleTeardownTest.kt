// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.browser.updater.UpdateInstaller
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LifecycleTeardownTest {

    @Test
    fun `BgExecutors network runs independently of io`() {
        val ioStarted = CountDownLatch(1)
        val ioRelease = CountDownLatch(1)
        val netDone = CountDownLatch(1)

        BgExecutors.io.execute {
            ioStarted.countDown()
            ioRelease.await(2, TimeUnit.SECONDS)
        }
        assertTrue(ioStarted.await(2, TimeUnit.SECONDS))

        BgExecutors.network.execute {
            netDone.countDown()
        }
        assertTrue("Network executor should not be blocked by io", netDone.await(2, TimeUnit.SECONDS))
        ioRelease.countDown()
    }

    @Test
    fun `UpdateInstaller clearCallback drops active callback`() {
        val field = UpdateInstaller::class.java.getDeclaredField("activeCallback").apply { isAccessible = true }
        field.set(UpdateInstaller, { _: Boolean, _: String? -> })
        UpdateInstaller.clearCallback()
        assertFalse(field.get(UpdateInstaller) != null)
    }

    @Test
    fun `MainActivity never assigns singleton sync callbacks and clears unlock prompt on destroy`() {
        var dir = java.io.File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (java.io.File(dir, "settings.gradle.kts").exists()) return@repeat
            dir = dir.parentFile ?: return@repeat
        }
        val mainActivity = java.io.File(dir, "app/src/main/kotlin/com/etched/browser/MainActivity.kt").readText()
        assertFalse(mainActivity.contains("placesDb.onLocalChange ="))
        assertFalse(mainActivity.contains("tabManager.onNonPrivateTabsChanged ="))
        assertFalse(mainActivity.contains("settingsStore.onUserAllowlistedSettingsChanged ="))
        assertFalse(mainActivity.contains("settingsStore.onAnySettingsChanged ="))
        assertFalse(mainActivity.contains("EtchedSyncJobService.activeManager ="))
        assertTrue(mainActivity.contains("privateTabLockController.onCancelUnlockPrompt = null"))
    }
}
