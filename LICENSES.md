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
- **Usage:** Download-manager engine logic (`browser/.../download/`, `engine-gecko/GeckoDownloadTransport.kt`, `DownloadServices.kt`), child-session `onNewSession` handling (`engine-gecko/GeckoEngine.kt`), and on-device page translation controller logic (`engine-api/TranslationModels.kt`, `engine-gecko/GeckoTranslationController.kt`, `browser/TranslationController.kt`) ported and adapted into Etched; files carry an "Adapted from ClintGecko (c) jhaiian, GPL-3.0" header. No ClintGecko name, logo, strings, branding, Compose UI, Mega, or streaming code was copied.

- **Tab layout icons** (`ic_solar_layout_cover/grid/list/stack.xml`): original minimal geometric vectors drawn for Etched (2026), simple shapes only; no upstream artwork copied.

## Petal Folder Sync & Web App Shortcut Logic (adapted)
- **Source:** `https://github.com/shreyagarwal72/petal`
- **License:** GNU General Public License v3.0 or later (`GPL-3.0-or-later`)
- **Usage:** Folder-based end-to-end encrypted sync architecture (`browser/.../sync/`) and pinned adaptive web-app shortcut creation (`browser/.../WebAppShortcuts.kt`) adapted into Etched under GPL-3.0-or-later; no Petal name, logo, branding, password sync, Android Components, or single-file snapshot format was copied.

## Petal Download Response Handling (adapted)
- **Source:** `https://github.com/shreyagarwal72/petal`
- **License:** GNU General Public License v3.0 or later (`GPL-3.0-or-later`)
- **Usage:** GeckoView download response handling/staging in `engine-gecko/GeckoEngine.kt` and `DownloadResponseStager.kt`, plus response recovery in `browser/.../download/DownloadManager.kt`, adapted to retain the browser's actual response body, including blob/data responses, instead of relying on a URL-only re-request. No Petal branding or Android Components engine code was copied.

## OkHttp & Okio
- **Artifacts:** `com.squareup.okhttp3:okhttp:5.5.0`, `com.squareup.okio:okio:3.18.2` (transitive via Ktor OkHttp engine)
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://github.com/square/okhttp

## dav4jvm
- **Artifact:** `com.github.bitfireAT:dav4jvm:5.0.0` (via JitPack, `includeGroup("com.github.bitfireAT")`)
- **License:** Mozilla Public License 2.0 (`MPL-2.0`)
- **Source:** https://github.com/bitfireAT/dav4jvm

## Ktor Client
- **Artifacts:** `io.ktor:ktor-client-core:3.6.0`, `io.ktor:ktor-client-okhttp:3.6.0`
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://github.com/ktorio/ktor

## Transitive WebDAV Libraries (xpp3, Guava, SLF4J, SpotBugs Annotations)
- **Artifacts:** `org.ogce:xpp3:1.1.6`, `com.google.guava:guava:33.7.2-jre`, `org.slf4j:slf4j-api:2.0.19`, `com.github.spotbugs:spotbugs-annotations:4.10.5`
- **License:** Indiana University Extreme! Lab (BSD-style) / `Apache-2.0` / `MIT` / `LGPL-2.1-or-later`
- **Source:** https://github.com/google/guava, https://www.slf4j.org/, https://github.com/spotbugs/spotbugs (transitive dependencies of `dav4jvm` inside `:sync-online`; `org.ogce:xpp3` is used in JVM unit tests only).

## AndroidX Lifecycle
- **Artifacts:** `androidx.lifecycle:lifecycle-viewmodel:2.11.0`, `androidx.lifecycle:lifecycle-runtime-compose:2.11.0`
- **License:** Apache License 2.0 (`Apache-2.0`)
- **Source:** https://developer.android.com/jetpack/androidx/releases/lifecycle

## Koan Passkey Activity Bridge & System Autofill Boundary (adapted)
- **Source:** `https://github.com/Nerzouille/Koan` (c) 2026 Nerzouille
- **License:** MIT License (`MIT`)
- **Usage:** Activity result routing for GeckoView's passkey `ActivityDelegate` (`app/.../WebAuthnController.kt`, PR #16) and system autofill `GeckoView` / `Autofill.Delegate` boundary wrapping (`engine-gecko/.../GeckoAutofillGuard.kt`, PR #17) adapted from Koan's Android Components implementation into Etched's GeckoView layer; adapted files retain the MIT copyright notice.

## Tara Browser Privacy & Tab Management Logic (adapted)
- **Source:** `https://github.com/Kjell6/Tara-Browser` (c) 2026 Kjell Behrends
- **License:** GNU General Public License v3.0 (`GPL-3.0`)
- **Usage:** Link cleaning (`engine-api/.../LinkCleaning.kt`), unsolicited popup/redirect blocking policy (`engine-api/.../PopupBlockingPolicy.kt`), per-tab archive exemption logic, biometric private tab lock (`browser/.../PrivateTabLockController.kt`, `app/.../PrivateTabBiometricBridge.kt`, `core-ui/.../PrivateTabLockCover.kt`), cosmetic filter engine (`browser/.../CosmeticFilters.kt`, `etched_shield/cosmetic.js`), Quick Settings search tile, share sheet, reverse image search (`app/.../SearchTileService.kt`, `app/.../ShareActivity.kt`, `browser/.../ReverseImageSearch.kt`), Split View (`browser/.../SplitViewController.kt`, `core-ui/.../SplitViewLayout.kt`), and Spaces/Essentials/Folders (`engine-api/.../SpaceModels.kt`, `browser/.../SpacesStore.kt`) adapted into Etched under GPL-3.0; no Tara Browser name, logo, or app icon is included.

## DuckDuckGo Autoconsent (19.4.0)
- **Source:** [github.com/duckduckgo/autoconsent](https://github.com/duckduckgo/autoconsent)
- **License:** Mozilla Public License 2.0 (`MPL-2.0`)
- **Usage:** Bundled in `app/src/main/assets/extensions/etched_shield/autoconsent.js` (build adapted from Tara Browser, `GPL-3.0`) for automatic cookie banner rejection.
