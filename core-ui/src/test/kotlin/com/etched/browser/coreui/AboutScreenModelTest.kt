// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.BackStack
import com.etched.browser.browser.updater.UpdateRelease
import com.etched.browser.browser.updater.UpdateState
import com.etched.browser.coreui.screens.AboutDebugInfoFormatter
import com.etched.browser.coreui.screens.AboutDiagnosticsInfo
import com.etched.browser.coreui.screens.AboutMainRowId
import com.etched.browser.coreui.screens.AboutMainSectionId
import com.etched.browser.coreui.screens.AboutNavigator
import com.etched.browser.coreui.screens.AboutSubPage
import com.etched.browser.coreui.screens.AboutUiModel
import com.etched.browser.coreui.screens.AboutUpdatePillTone
import com.etched.browser.coreui.screens.AboutUpdatePrimaryAction
import com.etched.browser.coreui.screens.AboutUpdateStatusKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutScreenModelTest {

    private fun sampleRelease(versionName: String = "0.5.0") = UpdateRelease(
        tagName = "v$versionName",
        versionName = versionName,
        versionCode = 6L,
        isPrerelease = false,
        publishedAt = "2026-12-20T00:00:00Z",
        releaseNotes = "Bug fixes",
        htmlUrl = "https://github.com/Burhanverse/etched/releases/tag/v$versionName",
        apkUrl = "https://github.com/Burhanverse/etched/releases/download/v$versionName/etched-$versionName-arm64-v8a.apk",
        apkFileName = "etched-$versionName-arm64-v8a.apk",
        apkSizeBytes = 1024L,
        sha256SumsUrl = null,
    )

    @Test
    fun `updater disabled hides update controls and settings row while keeping changelog`() {
        val state = AboutUiModel.resolveUpdateCard(
            updaterEnabled = false,
            updateState = UpdateState.Available(sampleRelease("0.5.0")),
        )
        assertFalse(state.showUpdaterControls)
        assertFalse(state.showUpdateSettingsRow)
        assertTrue(state.showChangelogRow)
        assertFalse(state.showAccentDot)
        assertFalse(state.showCheckIcon)

        val nav = AboutNavigator(updaterEnabled = false)
        nav.open(AboutSubPage.UPDATE_SETTINGS)
        assertEquals(AboutSubPage.MAIN, nav.currentPage)
        nav.open(AboutSubPage.CHANGELOG)
        assertEquals(AboutSubPage.CHANGELOG, nav.currentPage)
    }

    @Test
    fun `update card resolves all updater states accurately`() {
        val idle = AboutUiModel.resolveUpdateCard(true, UpdateState.Idle)
        assertTrue(idle.showUpdaterControls)
        assertTrue(idle.showUpdateSettingsRow)
        assertTrue(idle.showChangelogRow)
        assertEquals(AboutUpdateStatusKind.UP_TO_DATE, idle.statusKind)
        assertEquals(AboutUpdatePrimaryAction.CHECK_FOR_UPDATES, idle.primaryAction)
        assertEquals(AboutUpdatePillTone.TONAL, idle.pillTone)
        assertTrue(idle.showCheckIcon)
        assertFalse(idle.showAccentDot)

        val upToDate = AboutUiModel.resolveUpdateCard(true, UpdateState.UpToDate(123456L))
        assertEquals(AboutUpdateStatusKind.UP_TO_DATE, upToDate.statusKind)
        assertEquals(AboutUpdatePrimaryAction.CHECK_FOR_UPDATES, upToDate.primaryAction)
        assertEquals(AboutUpdatePillTone.TONAL, upToDate.pillTone)
        assertTrue(upToDate.showCheckIcon)

        val checking = AboutUiModel.resolveUpdateCard(true, UpdateState.Checking)
        assertEquals(AboutUpdateStatusKind.CHECKING, checking.statusKind)
        assertEquals(AboutUpdatePrimaryAction.CHECKING, checking.primaryAction)
        assertEquals(AboutUpdatePillTone.TONAL, checking.pillTone)
        assertFalse(checking.showCheckIcon)
        assertFalse(checking.showAccentDot)

        val available = AboutUiModel.resolveUpdateCard(true, UpdateState.Available(sampleRelease("0.5.0")))
        assertEquals(AboutUpdateStatusKind.AVAILABLE, available.statusKind)
        assertEquals(AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET, available.primaryAction)
        assertEquals(AboutUpdatePillTone.PRIMARY, available.pillTone)
        assertEquals("0.5.0", available.availableVersionName)
        assertTrue(available.showAccentDot)
        assertFalse(available.showCheckIcon)

        val ready = AboutUiModel.resolveUpdateCard(true, UpdateState.ReadyToInstall(sampleRelease("0.5.0"), "/tmp/a.apk"))
        assertEquals(AboutUpdateStatusKind.READY_TO_INSTALL, ready.statusKind)
        assertEquals(AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET, ready.primaryAction)
        assertEquals(AboutUpdatePillTone.PRIMARY, ready.pillTone)
        assertTrue(ready.showAccentDot)

        val downloading = AboutUiModel.resolveUpdateCard(true, UpdateState.Downloading(sampleRelease("0.5.0"), 50L, 100L))
        assertEquals(AboutUpdateStatusKind.DOWNLOADING, downloading.statusKind)
        assertEquals(AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET, downloading.primaryAction)
        assertEquals(AboutUpdatePillTone.PRIMARY, downloading.pillTone)
        assertEquals(50, downloading.downloadProgressPercent)
        assertEquals(0.5f, downloading.downloadProgressFraction!!, 0.001f)
        assertTrue(downloading.showAccentDot)

        val downloadingIndeterminate = AboutUiModel.resolveUpdateCard(
            true,
            UpdateState.Downloading(sampleRelease("0.5.0"), 50L, 0L),
        )
        assertEquals(AboutUpdateStatusKind.DOWNLOADING, downloadingIndeterminate.statusKind)
        assertNull(downloadingIndeterminate.downloadProgressPercent)
        assertNull(downloadingIndeterminate.downloadProgressFraction)

        val verifying = AboutUiModel.resolveUpdateCard(true, UpdateState.Verifying(sampleRelease("0.5.0")))
        assertEquals(AboutUpdateStatusKind.VERIFYING, verifying.statusKind)
        assertEquals(AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET, verifying.primaryAction)
        assertEquals(AboutUpdatePillTone.PRIMARY, verifying.pillTone)

        val installing = AboutUiModel.resolveUpdateCard(true, UpdateState.Installing(sampleRelease("0.5.0")))
        assertEquals(AboutUpdateStatusKind.INSTALLING, installing.statusKind)
        assertEquals(AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET, installing.primaryAction)
        assertEquals(AboutUpdatePillTone.PRIMARY, installing.pillTone)

        val checkErr = AboutUiModel.resolveUpdateCard(true, UpdateState.Error("Network unavailable"))
        assertEquals(AboutUpdateStatusKind.ERROR, checkErr.statusKind)
        assertEquals(AboutUpdatePrimaryAction.RETRY, checkErr.primaryAction)
        assertEquals(AboutUpdatePillTone.TONAL, checkErr.pillTone)
        assertEquals("Network unavailable", checkErr.errorMessage)
        assertNull(checkErr.availableVersionName)
        assertFalse(checkErr.showAccentDot)

        val dlErr = AboutUiModel.resolveUpdateCard(true, UpdateState.Error("Download failed", sampleRelease("0.5.0")))
        assertEquals(AboutUpdateStatusKind.ERROR, dlErr.statusKind)
        assertEquals(AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET, dlErr.primaryAction)
        assertEquals(AboutUpdatePillTone.PRIMARY, dlErr.pillTone)
        assertEquals("Download failed", dlErr.errorMessage)
        assertEquals("0.5.0", dlErr.availableVersionName)
        assertTrue(dlErr.showAccentDot)
    }

    @Test
    fun `shortGeckoVersion extracts major version only`() {
        assertEquals("162", AboutUiModel.shortGeckoVersion("162.0.20261214154921"))
        assertEquals("162", AboutUiModel.shortGeckoVersion("162"))
        assertEquals("163", AboutUiModel.shortGeckoVersion(" 163.0.1 "))
    }

    @Test
    fun `debug info formatter includes only allowed diagnostic fields without personal data`() {
        val info = AboutDiagnosticsInfo(
            versionName = "0.4.1",
            versionCode = 5,
            buildType = "release",
            commitHash = "abc1234",
            androidRelease = "15",
            androidApi = 35,
            abi = "arm64-v8a",
            runtime = "GeckoView",
            memoryClassMb = 256,
            geckoViewFullVersion = "162.0.20261214154921",
            webExtensionsStatus = "Enabled (GeckoView WebExtensions)",
        )
        val formatted = AboutDebugInfoFormatter.format(info)
        val lines = formatted.lines()
        assertEquals(
            listOf(
                "Etched: 0.4.1 (5)",
                "Build type: release",
                "Commit: abc1234",
                "Android: 15 (API 35)",
                "ABI: arm64-v8a",
                "Runtime: GeckoView",
                "Memory class: 256 MB",
                "GeckoView: 162.0.20261214154921",
                "WebExtensions: Enabled (GeckoView WebExtensions)",
            ),
            lines,
        )
        assertFalse(formatted.contains("http://"))
        assertFalse(formatted.contains("https://"))
        assertFalse(formatted.contains("@"))
        assertFalse(formatted.contains("installed", ignoreCase = true))
    }

    @Test
    fun `subpage navigation integrates with BackStack priority order`() {
        val stack = BackStack()
        val nav = AboutNavigator(updaterEnabled = true)
        var settingsBackCount = 0
        var sheetDismissCount = 0
        var sheetOpen = false

        stack.register(BackPriority.PAGE, { true }) { settingsBackCount++ }
        stack.register(BackPriority.PAGE, { nav.canHandleBack }) { nav.handleBack() }
        stack.register(BackPriority.POPUP, { sheetOpen }) {
            sheetDismissCount++
            sheetOpen = false
        }

        // On MAIN, back falls through to Settings handler.
        assertFalse(nav.canHandleBack)
        assertTrue(stack.dispatch())
        assertEquals(1, settingsBackCount)

        // Sub-pages return to MAIN before Settings handler runs.
        for (sub in listOf(
            AboutSubPage.UPDATE_SETTINGS,
            AboutSubPage.ADVANCED,
            AboutSubPage.PRIVACY_AND_LICENSES,
            AboutSubPage.PRIVACY,
            AboutSubPage.CHANGELOG,
            AboutSubPage.LICENSES,
        )) {
            nav.open(sub)
            assertEquals(sub, nav.currentPage)
            assertTrue(nav.canHandleBack)
            assertTrue(stack.dispatch())
            assertEquals(AboutSubPage.MAIN, nav.currentPage)
            assertEquals(1, settingsBackCount)
        }

        // Nested Privacy & licenses flow returns to PRIVACY_AND_LICENSES before MAIN.
        nav.open(AboutSubPage.PRIVACY_AND_LICENSES)
        assertEquals(2, nav.depth)
        nav.open(AboutSubPage.LICENSES)
        assertEquals(AboutSubPage.LICENSES, nav.currentPage)
        assertEquals(3, nav.depth)
        assertTrue(stack.dispatch())
        assertEquals(AboutSubPage.PRIVACY_AND_LICENSES, nav.currentPage)
        assertEquals(2, nav.depth)
        nav.open(AboutSubPage.PRIVACY)
        assertEquals(AboutSubPage.PRIVACY, nav.currentPage)
        assertTrue(stack.dispatch())
        assertEquals(AboutSubPage.PRIVACY_AND_LICENSES, nav.currentPage)
        assertTrue(stack.dispatch())
        assertEquals(AboutSubPage.MAIN, nav.currentPage)
        assertEquals(1, nav.depth)
        assertEquals(1, settingsBackCount)

        // POPUP (UpdateSheet) wins over sub-page.
        nav.open(AboutSubPage.UPDATE_SETTINGS)
        sheetOpen = true
        assertTrue(stack.dispatch())
        assertEquals(1, sheetDismissCount)
        assertEquals(AboutSubPage.UPDATE_SETTINGS, nav.currentPage)

        // Next back closes sub-page.
        assertTrue(stack.dispatch())
        assertEquals(AboutSubPage.MAIN, nav.currentPage)
    }

    @Test
    fun `main sections and rows are unique with at most five rows`() {
        val sections = AboutUiModel.mainSections()
        assertEquals(AboutMainSectionId.entries.size, sections.size)
        assertEquals(sections.size, sections.distinct().size)
        assertEquals(AboutMainSectionId.entries.toSet(), sections.toSet())

        val enabledRows = AboutUiModel.allMainCardRows(updaterEnabled = true)
        assertEquals(5, enabledRows.size)
        assertEquals(enabledRows.size, enabledRows.distinct().size)
        assertTrue(AboutMainRowId.UPDATE_SETTINGS in enabledRows)

        val disabledRows = AboutUiModel.allMainCardRows(updaterEnabled = false)
        assertEquals(4, disabledRows.size)
        assertEquals(disabledRows.size, disabledRows.distinct().size)
        assertFalse(AboutMainRowId.UPDATE_SETTINGS in disabledRows)

        assertTrue(AboutUiModel.PRIVACY_URL.endsWith("/PRIVACY.md"))
        assertTrue(AboutUiModel.TERMS_URL.endsWith("/TERMS.md"))
    }
}
