# Third-Party Licenses and Attributions

## Etched
- **License:** GNU General Public License v3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE).
- **Source:** https://github.com/Burhanverse/etched

## Mozilla GeckoView
- **Artifact:** `org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261214154921` (Lite / Stable, `https://maven.mozilla.org/maven2/`)
- **License:** Mozilla Public License 2.0 (`MPL-2.0`)
- **Attribution:** "Built on GeckoView" in About. Mozilla/Firefox names and logos are trademarks of the Mozilla Foundation and are not used for Etched's own branding.

## Haze (Frosted Glass for Compose)
- **Artifacts:** `dev.chrisbanes.haze:haze`, `dev.chrisbanes.haze:haze-materials`
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://github.com/chrisbanes/haze

## AndroidX / Material Design 3 Expressive
- **Artifacts:** `androidx.compose.*`, `androidx.compose.material3:material3`, `androidx.graphics:graphics-shapes`, `androidx.activity:activity-compose`, `androidx.annotation:annotation`, `androidx.core:core`
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://developer.android.com/jetpack/androidx

## Kotlin & Kotlinx Coroutines
- **Artifacts:** `org.jetbrains.kotlin.*`, `org.jetbrains.kotlinx:kotlinx-coroutines-core`, `org.jetbrains.kotlinx:kotlinx-coroutines-android`
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://github.com/Kotlin/kotlinx.coroutines

## Solar Icon Set (`BoldDuotone`, `Outline`, `Broken`, `Linear`)
- **Source:** 480 Design / `https://github.com/saoudi-h/solar-icons`
- **License:** Creative Commons Attribution 4.0 International (`CC BY 4.0`)
- **Usage:** `core-ui/src/main/res/drawable/ic_solar_*.xml`, attributed in About and this file.

## EasyList & EasyPrivacy Core Rules
- **Source:** EasyList / EasyPrivacy (`https://easylist.to/`)
- **License:** Dual-licensed `GPL-3.0-or-later` / `CC BY-SA 3.0`
- **Usage:** `app/src/main/assets/filters/easylist_core.txt`, `easyprivacy_core.txt` for local WebRequest blocking in Etched Shield.

## ClintGecko Download & Translation Logic (adapted)
- **Source:** `https://github.com/jhaiian/ClintGecko` (c) jhaiian
- **License:** GNU General Public License v3.0 (`GPL-3.0`)
- **Usage:** Download-manager engine logic (`browser/.../download/`, `engine-gecko/GeckoDownloadTransport.kt`, `DownloadServices.kt`) and on-device page translation controller logic (`engine-api/TranslationModels.kt`, `engine-gecko/GeckoTranslationController.kt`, `browser/TranslationController.kt`) ported and adapted into Etched; files carry an "Adapted from ClintGecko (c) jhaiian, GPL-3.0" header. No ClintGecko name, logo, strings, branding, Compose UI, Mega, or streaming code was copied.

- **Tab layout icons** (`ic_solar_layout_cover/grid/list/stack.xml`): original minimal geometric vectors drawn for Etched (2026), simple shapes only; no upstream artwork copied.

## Petal Folder Sync Logic (adapted)
- **Source:** `https://github.com/shreyagarwal72/petal`
- **License:** GNU General Public License v3.0 or later (`GPL-3.0-or-later`)
- **Usage:** Folder-based end-to-end encrypted sync architecture (`browser/.../sync/`) adapted into Etched under GPL-3.0-or-later; no Petal name, logo, branding, password sync, or single-file snapshot format was copied.

## OkHttp & Okio
- **Artifacts:** `com.squareup.okhttp3:okhttp:4.12.0`, `com.squareup.okio:okio:3.6.0` (transitive)
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://github.com/square/okhttp
