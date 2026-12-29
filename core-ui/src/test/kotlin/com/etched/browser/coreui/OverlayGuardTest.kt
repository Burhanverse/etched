// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enforces UI-OVERLAY, UI-OVERLAY-STYLE, and full GeckoSession.PromptDelegate coverage
 * directly under `./gradlew :core-ui:testDebugUnitTest`.
 */
class OverlayGuardTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun `no platform dialog popup toast or dropdown outside overlay kit`() {
        val root = repoRoot()
        val overlayRegex = Regex(
            """\b(AlertDialog|MaterialAlertDialogBuilder|DialogFragment|BottomSheetDialog|BottomSheetDialogFragment|PopupMenu|PopupWindow|ListPopupWindow|DropdownMenu|DropdownMenuItem|Spinner|Toast|EtchedSnackbar|DatePickerDialog|TimePickerDialog|ProgressDialog|ModalBottomSheet|registerForContextMenu)\b|Snackbar\.make|\btooltipText\b|\bTooltipCompat\b""",
        )
        val scanDirs = listOf(
            File(root, "core-ui/src/main/kotlin"),
            File(root, "app/src/main/kotlin"),
        )
        val violations = mutableListOf<String>()
        for (dir in scanDirs) {
            if (!dir.exists()) continue
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                if (rel.contains("/overlays/")) return@forEach
                file.readLines().forEachIndexed { idx, line ->
                    if (overlayRegex.containsMatchIn(line)) {
                        violations += "$rel:${idx + 1} [UI-OVERLAY] ${line.trim()}"
                    }
                }
            }
        }
        assertTrue("Forbidden non-kit overlay usages:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun `no platform dialog or popup styles in values xml`() {
        val root = repoRoot()
        val styleRegex = Regex("""(alertDialogTheme|dialogTheme|popupMenuStyle|listPopupWindowStyle|spinnerStyle|snackbarStyle)""")
        val violations = mutableListOf<String>()
        for (mod in listOf("app/src/main/res", "core-ui/src/main/res")) {
            val resDir = File(root, mod)
            if (!resDir.exists()) continue
            resDir.walkTopDown()
                .filter { it.isFile && it.extension == "xml" && it.parentFile.name.startsWith("values") }
                .forEach { file ->
                    val rel = file.relativeTo(root).path.replace('\\', '/')
                    file.readLines().forEachIndexed { idx, line ->
                        if (styleRegex.containsMatchIn(line)) {
                            violations += "$rel:${idx + 1} [UI-OVERLAY-STYLE] ${line.trim()}"
                        }
                    }
                }
        }
        assertTrue("Forbidden overlay style overrides:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    @Test
    fun `all 25 GeckoSession PromptDelegate callbacks are overridden in GeckoEngine`() {
        val root = repoRoot()
        val geckoFile = File(root, "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoPromptDelegate.kt")
        assertTrue("GeckoPromptDelegate.kt must exist", geckoFile.exists())
        val source = geckoFile.readText()
        val requiredCallbacks = listOf(
            "onAlertPrompt",
            "onBeforeUnloadPrompt",
            "onRepostConfirmPrompt",
            "onButtonPrompt",
            "onFolderUploadPrompt",
            "onWebAuthnRelatedOriginPrompt",
            "onTextPrompt",
            "onAuthPrompt",
            "onChoicePrompt",
            "onColorPrompt",
            "onDateTimePrompt",
            "onFilePrompt",
            "onPopupPrompt",
            "onRedirectPrompt",
            "onSharePrompt",
            "onLoginSave",
            "onAddressSave",
            "onRequestCertificate",
            "onCreditCardSave",
            "onLoginSelect",
            "onSelectIdentityCredentialProvider",
            "onSelectIdentityCredentialAccount",
            "onShowPrivacyPolicyIdentityCredential",
            "onCreditCardSelect",
            "onAddressSelect",
        )
        val missing = requiredCallbacks.filterNot { cb ->
            Regex("""override\s+fun\s+$cb\s*\(""").containsMatchIn(source)
        }
        assertTrue("Missing PromptDelegate overrides in GeckoEngine.kt: $missing", missing.isEmpty())
    }
}
