// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.overlays.OverlayRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Glass enforcement, runnable via `./gradlew :core-ui:testDebugUnitTest`.
 * Every window, dialog, sheet, popup, menu, page and overlay uses the glass
 * kit. Adding a surface without it fails these tests.
 * Exceptions: core-ui/src/test/resources/glass-exceptions.txt (path|reason);
 * stale exception entries fail here too.
 */
class GlassConsistencyTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    private data class GlassException(val pathPart: String, val token: String, val reason: String)

    private fun exceptions(): List<GlassException> {
        val file = File(repoRoot(), "core-ui/src/test/resources/glass-exceptions.txt")
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { line ->
            val clean = line.trim()
            if (clean.isEmpty() || clean.startsWith("#")) null
            else clean.split("|").takeIf { it.size >= 3 }
                ?.let { GlassException(it[0].trim(), it[1].trim(), it[2].trim()) }
        }
    }

    private fun excused(relPath: String, line: String, rules: List<GlassException>): Boolean =
        rules.any { relPath.contains(it.pathPart) && line.contains(it.token) }

    private fun productionFiles(root: File): List<File> {
        val dirs = listOf(
            "app/src/main", "browser/src/main", "core-ui/src/main",
            "engine-api/src/main", "engine-gecko/src/main",
        )
        return dirs.flatMap { rel ->
            val dir = File(root, rel)
            if (!dir.exists()) emptyList()
            else dir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.toList()
        }
    }

    private fun scan(
        pattern: Regex,
        description: String,
        filter: (rel: String) -> Boolean = { true },
        extension: (String) -> Boolean = { it.endsWith(".kt") },
    ) {
        val root = repoRoot()
        val rules = exceptions()
        val violations = mutableListOf<String>()
        for (file in productionFiles(root)) {
            val rel = file.relativeTo(root).path.replace('\\', '/')
            if (!filter(rel) || !extension(rel)) continue
            file.readLines().forEachIndexed { idx, line ->
                if (pattern.containsMatchIn(line) && !excused(rel, line, rules)) {
                    violations += "$rel:${idx + 1} $description ${line.trim()}"
                }
            }
        }
        assertTrue(violations.joinToString("\n").ifBlank { "clean" }, violations.isEmpty())
    }

    @Test
    fun `no platform dialog popup toast or dropdown outside the glass kit`() {
        val pattern = Regex(
            """\b(AlertDialog|MaterialAlertDialogBuilder|DialogFragment|BottomSheetDialog|BottomSheetDialogFragment|PopupMenu|PopupWindow|ListPopupWindow|DropdownMenu|DropdownMenuItem|Spinner|Toast|EtchedSnackbar|DatePickerDialog|TimePickerDialog|ProgressDialog|ModalBottomSheet|registerForContextMenu)\b|Snackbar\.make|\btooltipText\b|\bTooltipCompat\b""",
        )
        scan(pattern, "[GLASS-BANNED-API]") { rel -> !rel.contains("/overlays/") }
    }

    @Test
    fun `no direct blur outside the glass kit`() {
        // RenderEffect/snapshot blur is owned by GlassSurface; the Shell's
        // start-page backdrop blur is the documented exception.
        val pattern = Regex("""createBlurEffect|RenderEffect\.create|BlurView|Modifier\.blur\(""")
        scan(pattern, "[GLASS-DIRECT-BLUR]") { rel ->
            rel != "core-ui/src/main/kotlin/com/etched/browser/coreui/theme/GlassSurface.kt"
        }
    }

    @Test
    fun `no translucent or transparent window backgrounds`() {
        val pattern = Regex(
            """android:windowIsTranslucent">\s*true|android:windowBackground">\s*(@android:color/transparent|@color/transparent|#00000000)""",
        )
        scan(pattern, "[GLASS-TRANSPARENT-WINDOW]", extension = { it.endsWith(".xml") })
    }

    @Test
    fun `no shadow clipping attributes`() {
        val pattern = Regex("""clipChildren\s*=\s*"?true|clipToPadding\s*=\s*"?true""")
        scan(pattern, "[GLASS-SHADOW-CLIP]")
    }

    @Test
    fun `no hard coded surface colors outside the theme file`() {
        // Opaque ARGB literals only (0xFFxxxxxx); bitwise masks and the CSS
        // named-color parser table (StatusBarColor.kt) are not surface colors.
        val pattern = Regex("""0xFF[0-9a-fA-F]{6}""")
        scan(pattern, "[GLASS-HARDCODED-COLOR]") { rel ->
            !rel.endsWith("EtchedTheme.kt") &&
                !rel.endsWith("StatusBarColor.kt") &&
                !rel.contains("/overlays/GlassAuditScreen.kt")
        }
    }

    @Test
    fun `no ad-hoc backdrop capture outside the shared pipeline`() {
        // PixelCopy lives only in GeckoBackdropCapture (engine-gecko);
        // capturePixels only in GeckoEngine/GeckoBackdropCapture. All other
        // surfaces consume BackdropSource bitmaps via GlassSurface params.
        val pixelCopy = Regex("""PixelCopy""")
        scan(pixelCopy, "[GLASS-ADHOC-CAPTURE]", filter = { rel ->
            !rel.endsWith("GeckoBackdropCapture.kt")
        })
        val capturePixels = Regex("""capturePixels\(""")
        scan(capturePixels, "[GLASS-ADHOC-CAPTURE]", filter = { rel ->
            !rel.endsWith("GeckoEngine.kt") && !rel.endsWith("GeckoBackdropCapture.kt")
        })
    }

    @Test
    fun `no cross-channel backdrop fallback`() {
        // A pill-strip frame must never stand in for a full-frame backdrop
        // (and vice versa): surfaces consume only their own keyed channel
        // frame, or tint-only while no matching frame exists.
        val fallback = Regex("""\?:\s*pillBackdropSnapshot\b""")
        scan(fallback, "[GLASS-CROSS-CHANNEL-FALLBACK]")
    }

    @Test
    fun `no raw BackHandler outside the central dispatcher`() {
        // Every surface registers through RegisterBackHandler -> BackStack;
        // the only raw BackHandler is the Shell root dispatcher.
        val rawBack = Regex("""(?<![A-Za-z])BackHandler\(""")
        scan(rawBack, "[RAW-BACK-HANDLER]", filter = { rel ->
            !rel.endsWith("EtchedBrowserShell.kt") && !rel.endsWith("ShellEffects.kt")
        })
    }

    @Test
    fun `overlay registry is complete and every source file exists`() {
        val root = repoRoot()
        val ids = OverlayRegistry.ALL.map { it.id }
        org.junit.Assert.assertEquals("registry ids must be unique", ids.size, ids.distinct().size)
        val requiredKitIds = setOf(
            "etched_dialog", "etched_sheet", "etched_anchored_menu", "etched_glass_toast",
            "etched_tooltip", "etched_choice_sheet", "web_prompt_overlay",
        )
        org.junit.Assert.assertTrue(
            "kit primitives missing from registry: ${requiredKitIds - ids.toSet()}",
            ids.containsAll(requiredKitIds),
        )
        OverlayRegistry.ALL.forEach { entry ->
            val candidates = listOf(
                "core-ui/src/main/kotlin/com/etched/browser/coreui/${entry.sourceFile}",
                "core-ui/src/main/kotlin/${entry.sourceFile}",
                "app/src/main/kotlin/${entry.sourceFile}",
            )
            assertTrue(
                "registry entry ${entry.id} source not found: ${entry.sourceFile}",
                candidates.any { File(root, it).exists() },
            )
        }
    }

    @Test
    fun `glass audit gallery covers every kit demo kind`() {
        val root = repoRoot()
        val gallery = File(
            root,
            "core-ui/src/main/kotlin/com/etched/browser/coreui/overlays/GlassAuditScreen.kt",
        ).readText()
        val enumBody = Regex("""enum class AuditOverlayDemo \{([^}]*)\}""").find(gallery)?.groupValues?.get(1)
            ?: error("AuditOverlayDemo enum not found")
        val demos = Regex("""^\s*([A-Z_]+)[,\)]""", RegexOption.MULTILINE)
            .findAll(enumBody).map { it.groupValues[1] }.filter { it != "NONE" }.toList()
        assertTrue("gallery demos missing: $demos", demos.isNotEmpty())
        demos.forEach { demo ->
            val occurrences = Regex("""AuditOverlayDemo\.$demo\b""").findAll(gallery).count()
            assertTrue("demo $demo needs a launch button and a render branch (found $occurrences)", occurrences >= 2)
        }
    }

    @Test
    fun `glass exceptions are fresh and justified`() {
        val root = repoRoot()
        exceptions().forEach { exc ->
            assertTrue("exception needs a reason: ${exc.pathPart}", exc.reason.isNotBlank())
            val exists = productionFiles(root).any {
                it.path.replace('\\', '/').contains(exc.pathPart) &&
                    it.readLines().any { line -> line.contains(exc.token) }
            }
            assertTrue("stale glass exception (file/token gone): ${exc.pathPart}", exists)
        }
    }

    @Test
    fun `single activity app with opaque window theme`() {
        val root = repoRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        val activities = Regex("""<activity\b""").findAll(manifest).count()
        // MainActivity (browser) + unexported WebAppActivity (standalone web apps) + ShareActivity (ACTION_SEND).
        assertTrue("expected 1..3 activities, found $activities", activities in 1..3)
        assertTrue("MainActivity must use the opaque Etched theme", manifest.contains("Theme.Etched"))
    }

    @Test
    fun `every registered overlay declares a backdrop layer`() {
        assertTrue(OverlayRegistry.ALL.isNotEmpty())
        val validKinds = com.etched.browser.coreui.theme.BackdropLayerKind.entries.toSet()
        OverlayRegistry.ALL.forEach { entry ->
            assertTrue("Overlay ${entry.id} has invalid layerKind", entry.layerKind in validKinds)
        }
    }

    @Test
    fun `overlays and non browser screens never sample tab backdrop directly`() {
        val root = repoRoot()
        val guardedFiles = listOf(
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/UpdateSheet.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/TranslateSheet.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/CommandSheet.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/LinkPeekSheet.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/components/MediaMiniPlayer.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/overlays/EtchedOverlayKit.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/overlays/GlassToast.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/TranslateOfferBanner.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/UpdateBanner.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/TabSwitcherScreen.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/OmniboxOverlay.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/SettingsScreen.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/AboutScreen.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/ExtensionsScreen.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/SecondaryScreens.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/DownloadsScreen.kt",
            "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/OnboardingScreen.kt",
        )
        val forbidden = Regex("""\b(overlaySnapshot|pillBackdropSnapshot|startPageHaze)\b""")
        val violations = mutableListOf<String>()
        for (rel in guardedFiles) {
            val file = File(root, rel)
            if (!file.isFile) continue
            file.readLines().forEachIndexed { idx, line ->
                if (forbidden.containsMatchIn(line)) {
                    violations += "$rel:${idx + 1} ${line.trim()}"
                }
            }
        }
        assertTrue(
            "Overlays/non-browser screens must resolve via BackdropLayerStack:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }
}
