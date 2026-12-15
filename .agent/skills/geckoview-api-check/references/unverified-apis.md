# Known Unverified GeckoView Runtime Behaviors

From `docs/api-notes.md` and `docs/ROADMAP.md` (require live hardware verification on `00323662L001973`):

1. **AMO `.xpi` install & popup (`GeckoExtensionsManager`):** `https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi` download/install prompt and `setAllowedInPrivateBrowsing` across cold starts. *Resolve:* install uBlock from Extensions screen on phone, toggle private mode, force-stop & relaunch.
2. **Site permissions & Autofill (`GeckoEngine`):** `GeckoSession.PermissionDelegate` (Camera/Mic/Location/Notifications) and `Autofill.Delegate` virtual node IDs on live web forms. *Resolve:* test permission prompt on `permission.site` and form autofill on device.
3. **DoH TRR resolution (`GeckoRuntimeSettings.setTrustedRecursiveResolverMode`):** Live DNS-over-HTTPS resolution with Cloudflare/Custom URL. *Resolve:* enable Strict DoH and test page load + DNS leak check.
4. **Storage clear & Text zoom (`StorageController.clearData`, `setFontSizeFactor`):** Verify visual scaling and cookie/cache wipe on device.
5. **Link Peek (`onContextMenu`):** Long-press link preview sheet on live webpages. *Resolve:* long-press a link on Wikipedia and test Open Tab / Background / Copy / Share.
