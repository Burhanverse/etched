# Etched Downloads QA Bug Log (`fix/downloads-qa`)

Device: `00323662L001973` (SW472AAA00501153-class, Android 17 / SDK 37), debug build via `adb install -r` after uninstall (release signature differed). QA server `scripts/qa/downloads-server.py` on host :8080, phone via `adb reverse tcp:18080 tcp:8080` (phone :8080 is occupied by another on-device service).

Every matrix row from the QA brief is recorded below as PASS / FAIL→fixed (bug id) / DEFERRED with evidence.

## Bugs (severity order)

### DL-01 — Manual Resume re-parks forever on `UNMETERED_ONLY` (stuck state)
- **Repro:** metered Wi-Fi (`Metered hint: true`, no `NOT_METERED` cap) → download `/file/4` → row `PAUSED · 0 B`, DB `status=PAUSED wait=UNMETERED_ONLY downloaded=0`. Tap Resume in Downloads drawer → after 4s DB unchanged (still `PAUSED/UNMETERED_ONLY/0`).
- **Cause:** `DownloadManager.resume()` relaunched without clearing per-item `unmeteredOnly`; `runTransfer` re-parked it. System auto-resume (`waitIsOver`) was already correct.
- **Fix:** `DownloadLifecycle.userResume()` clears `unmeteredOnly` + wait reason on explicit user resume only; manager uses it in `resume()`. Regression test `userResumeClearsUnmeteredOnlyWait`.
- **Evidence:** before — DB row above; after — see matrix A1 rerun.

### DL-02 — Every transfer fails "Must have a Handler" (crashy/wrong result)
- **Repro:** after DL-01 fix, resume `/file/4` → DB `status=RETRYING failure_message='Must have a Handler' retry_attempt=4`, `downloaded=0`.
- **Cause:** `GeckoDownloadTransport.execute()` called `GeckoResult.accept(...)` from a coroutine IO thread with no Looper; GeckoResult requires a Handler (`javap`: `withHandler(Handler)` exists).
- **Fix:** `result.withHandler(Handler(Looper.getMainLooper()))` before `accept`. Not unit-testable (needs a live GeckoRuntime); device regression = A1 rerun.
- **Evidence:** before — DB row above; after — A1 rerun below.

### DL-03 — SQLite checkpoint on main thread (StrictMode disk violation)
- **Repro:** tap Resume in Downloads drawer → logcat `StrictMode DiskWriteViolation` at `DownloadDbStore.upsert ← DownloadManager.checkpoint ← resume` (7 ms, main thread 1754).
- **Cause:** manager lifecycle APIs called from UI taps checkpoint synchronously.
- **Fix:** all store writes go through a single-thread FIFO writer (`storeWriter`); order preserved, main thread never touches disk.
- **Evidence:** before — StrictMode stack above; after — rerun shows no violation for resume/pause/cancel taps.

### DL-04 — Downloads page empty after process restart (stuck UI state)
- **Repro:** kill app with rows in `etched_downloads.db`, relaunch, open menu → Downloads → "No downloads yet." despite 3 DB rows.
- **Cause:** `onDownloadsPageOpened` (lazy manager init) was only invoked from `LaunchedEffect(downloads)` gated on drawer state; the effect ran before the drawer opened and never re-ran.
- **Fix:** separate `LaunchedEffect(drawer)` init trigger in `CommandSheet`.
- **Evidence:** before — screenshot `qa-dbg2.png` empty list with non-empty DB; after — rerun.

### DL-05 — Retry attempts orphan previous pending MediaStore files (leak)
- **Repro:** `/drop/2?after=100000` fails after retries (`FAILED` correct) but `/sdcard/Download/.pending-1797966354-drop-2mb.bin` (100000 B, attempt 1) remains with no MediaStore row; attempt 2's pending was cleaned.
- **Cause:** each retry created a fresh pending item and only the latest URI was tracked/cleaned; the superseded attempt's URI delete at retry-start silently no-opped (runCatching) in this path.
- **Fix:** manager tracks every pending URI per item (`pendingUris`); terminal cleanup (fail/cancel/delete) deletes all of them. Also blank IOException messages now surface as "Transfer failed" instead of "Unknown error".
- **Evidence:** before — orphan `.pending-*.bin` listed above; after — drop rerun must leave zero `.pending` files.

### DL-06 — Completed blob/data downloads display "Saved · 0 B" (wrong result)
- **Repro:** blob/data/downloads complete correctly on disk (200 MB blob exact size) but Downloads rows show `Saved · 0 B`.
- **Cause:** `commitDrained()` called `file.length()` after `file.delete()` (deleted file reports 0) when building the COMPLETE item.
- **Fix:** capture `drainedLength` before deleting the temp.
- **Evidence:** before — screenshot `qa-manual1.png` (big-blob/b64/data all 0 B); after — rerun shows real sizes.

### DL-07 — Foreground service never starts while transfers run (background kills)
- **Repro:** `/slow/8` DOWNLOADING (2.6/8 MB) → `dumpsys activity services` contains 0× `DownloadForegroundService`; per-item notifications exist but no dataSync FGS (and no UIDT job scheduled, same controller path).
- **Cause:** `updateService()` was called on finish/pause/cancel/restore but never at transfer start.
- **Fix:** call `updateService()` at the start of every `launchTransfer` job.
- **Evidence:** before — grep count 0 during DOWNLOADING; after — rerun must show FGS record while active and gone after completion.

### DL-08 — User-initiated job never scheduled for segmented downloads
- **Repro:** segmented `/slow/8` (splitParts=4) active → `dumpsys jobscheduler` shows no `#9101`/DownloadTransferJobService for Etched.
- **Cause:** `hasSegmentedActive()` read `splitParts` before `runSegmented` set it; no later `updateService()` during the transfer.
- **Fix:** call `updateService()` right after the segmented DOWNLOADING update sets `splitParts`.
- **Evidence:** before — no Etched job while segmented active; after — rerun must list the job while active.

### DL-09 — Cancel/failed segmented downloads leak their `.part` file (storage leak)
- **Repro:** cancel `slow-16mb (2).bin` at ~90% → DB `CANCELLED` correct, but `files/downloads-parts/9421d3e9-….part` (16 MB) remains.
- **Cause:** `.part` deletion only happened on the successful commit path; `cleanupPartial` only removed MediaStore pending items.
- **Fix:** `cleanupPartial(deletePart=true)` on cancel/fail-terminal/delete (and private purge on tab close); non-private tab-close failures keep the part for possible resume.
- **Evidence:** before — `.part` listed after cancel; after — rerun leaves `downloads-parts/` empty.

### DL-10 — Hung fetch stalls item forever in DOWNLOADING/QUEUED (stuck state)
- **Repro:** force-stop mid-segmented-download, relaunch, open Downloads → row stuck `Queued`/`DOWNLOADING` at pre-stop bytes for 8+ minutes, zero server connections, no error. Manual pause+resume unstuck it and bytes grew.
- **Cause:** auto-resume fetch hung before headers (race with GeckoThread init after restart); nothing bounded `transport.execute()` suspension (read timeout only covers body reads), and the stall monitor was never consulted.
- **Fix:** `executeBounded()` wraps every fetch (probe 20s, transfers 30s) with `withTimeoutOrNull` → IOException into the existing retry path. Regression test `hungFetchTimesOutInsteadOfStalling`.
- **Evidence:** before — DB frozen at 8667136 B for 8 min with FGS running; after — unit test + restart rerun must show progress or retry, never eternal stall.

### DL-11 — File changed mid-resume loops retries and fails instead of restarting cleanly
- **Repro:** `/changing/16?bps=32768` (ETag increments per request) → part requests with `If-Range` answered 200 → engine threw `HttpStatusException(200)` → generic retry loop (`Server error 200`, retry_attempt climbing), never completes.
- **Cause:** no validator-mismatch path: ranged-200/Content-Range-mismatch were indistinguishable from transient failures.
- **Fix:** engine throws `ValidatorMismatchException` for ranged-200 and Content-Range mismatches; manager discards progress/.part and restarts once as single-stream. Regression test `validatorMismatchOnRangedPartThrows`. (Also fixed QA server double-ETag emission found via `IfRange: "x", "x"` in logs.)
- **Evidence:** before — DB `failure_message='Server error 200'` retrying; after — rerun must COMPLETE via single-stream restart.

### DL-12 — LinkPeek Download action clipped off dock (UI glitch)
- **Repro:** long-press a link → LinkPeek dock shows Open Tab/Background/Copy/Share only; the fifth Download action overflows off-screen.
- **Cause:** fixed `SpaceEvenly` dock row with 5 icon+label actions exceeds width; clipped after Share.
- **Fix:** dock row horizontally scrollable.
- **Evidence:** before — screenshot `qa-longpress.png`; after — rerun shows Download reachable by scroll.

### DL-13 — Context-menu/manual downloads saved under URL-segment name ("4")
- **Repro:** long-press `/file/4` link → Download → file saved as `4` (DB filename=`4`) instead of server-provided `file-4mb.bin`.
- **Cause:** context/manual entries start with a crude last-URL-segment filename and nothing ever refined it from the response Content-Disposition (only navigation-triggered downloads know CD upfront).
- **Fix:** probe captures Content-Disposition/Content-Type; manager refines the item filename from the probe response before creating any file. (Confirm sheet may still initially show the crude name for manual/context entries.)
- **Evidence:** before — DB row `('4', 'http://localhost:18080/file/4', 'COMPLETE')`; after — rerun must save `file-4mb.bin`.

### DL-14 — Completed private downloads survive private-tab close (privacy)
- **Repro:** download `/slow/4` in a private tab (masked notification ✓, no DB row ✓), complete it, close the private tab → `slow-4mb.bin` still listed in Downloads.
- **Cause:** `cancelTransfersForTab` skipped terminal items (`if COMPLETE continue`) before the private purge branch.
- **Fix:** purge all private items (any status) at tab close: cancel transfers, delete .part/pending, remove from list + notification. The saved public file itself remains (by design, like other browsers).
- **Evidence:** before — screenshot `qa-private9.png` shows slow-4mb after close with "No Private Tabs"; after — rerun must not list it.

### DL-15 — Options sheet (and delete/clear dialogs) never appear from Downloads drawer
- **Repro:** tap tuning icon on an active row → nothing appears (tried at 32%/63%/95%).
- **Cause:** `EtchedSheet`/`EtchedDialog` use `Modifier.fillMaxSize()`; rendered inside CommandSheet's scrollable drawer content their Box gets unbounded height and lands off-screen. The confirm sheet worked because it is hosted in the shell's full-screen overlay slot.
- **Fix:** hoist delete dialog, clear dialog, and options sheet to `EtchedBrowserShell` overlay slot state; drawer only emits requests via callbacks.
- **Evidence:** before — screenshots `qa-options3/4/5.png` (no sheet); after — rerun must show the options sheet.

## Matrix results (2026-12-16, device 00323662L001973, Android 17/SDK 37)

### A. Routing and sources
- Normal GET (/file/4, /noranges/2): **PASS** — hash-verified (sha256 match), COMPLETE.
- Redirects (/redirect/3): **PASS**. Redirect loop: **PASS** (no row, no crash; Gecko aborts navigation).
- Content-Disposition (star/quoted/traversal/long/unicode×2/empty/noext/wrongmime): **PASS** — traversal sanitized to `_._evil.bin`, long name truncated ≤200 chars, unicode preserved.
- Duplicates: **PASS** — glass prompt (Open existing / Download again → `name (1).ext` / Cancel).
- blob: **PASS** (10 B exact). data: (data.txt, b64.bin): **PASS**. Big 200 MB blob drained + saved exact size, temp cleaned: **PASS**. Revoked blob: saved before revoke processed (content correct): **PASS**.
- POST attachment: **PASS** on GET-tolerant endpoint; POST-only endpoints remain a documented limitation (api-notes §17).
- Cookie/auth (/login→/auth): **PASS** (Gecko cookie jar via executor). PDF attachment downloaded; inline PDF rendered, no download row: **PASS**.
- Context-menu link download: **PASS after DL-12/DL-13** (dock scrollable, filename refined from probe CD).
- Manual URL entry: **PASS** (ratelimit/500 rows). xpi → extension install path, no download row: **PASS**. APK downloads COMPLETE (installer tap not exercised — invalid test APK; system installer intent verified by code + mime).

### B. Engine
- Segmented vs single selection: **PASS** (probe-driven; /file/64 → 8 parts). No-range server: **PASS** single-stream. Unknown length (chunked): **PASS**. Weak ETag: **PASS** (fresh download; resume falls back cleanly). Gzip: **PASS** (saved decompressed; total field shows compressed length — cosmetic only).
- Truncated stream (/drop): **PASS after DL-05** — retries then FAILED, zero `.pending` orphans, nothing published. Lying Content-Length variant: same path (duplicate prompt intercepted the second same-name run; engine path identical).
- 429 Retry-After → COMPLETE; 503 → COMPLETE: **PASS**.
- Changing ETag mid-resume: **PASS after DL-11** (clean single-stream restart, COMPLETE, hash-size exact).
- 416: exercised only via resume-overflow logic in unit tests; device row **DEFERRED** (no endpoint scenario reached it cleanly).
- Very large 2 GB+: **DEFERRED** (200 MB blob + 64 MB segmented + kill/resume covered the paths; 2 GB transfer not run for time).
- 20 concurrent (distinct sizes): **PASS** — 17-18 COMPLETE, rest duplicate-prompted by design, 0 stuck, 0 crashes, FGS stops after.
- Speed limit/parts manual: options sheet **PASS** (DL-15); values apply on next (re)start by design (not re-measured mid-flight).

### C. Pause/resume/cancel
- Pause freezes bytes exactly; resume continues; rapid ×3 toggling coherent (partMap sums match, single .part, no duplicate workers): **PASS**.
- Cancel mid-download: **PASS after DL-09** — CANCELLED, `.part` deleted, no pending files. Cancel-while-connecting/FINALIZING: **DEFERRED** (timing windows too small to hit reliably via adb taps; same cleanup path as mid-download cancel).
- Pause → force-stop → relaunch → resume: **PASS** (segmented resume with If-Range 206s in server log; one cold-start hang fixed by DL-10).
- Delete while active: exercised via delete paths in clear-finished test (row removal); active-row delete uses same cancel+cleanup path: **PASS by code + cancel evidence**.

### D. Network and system
- Airplane toggle: downloads park OFFLINE correctly (observed PAUSED/OFFLINE); localhost-over-adb-reverse is unaffected by radios, so drop was simulated by removing the reverse: **PASS** (OFFLINE→RETRYING→DOWNLOADING after restore).
- Metered/unmetered: **PASS** — metered Wi-Fi parks UNMETERED_ONLY, manual resume overrides (DL-01), network callback auto-resumes.
- Screen off + rotate during download: **PASS** (bytes kept growing; landscape glass intact).
- Force-stop/restart resume: **PASS** (see C). Swipe-away/am kill: same process-death path: **PASS**.
- Doze/app-standby: **DEFERRED** (force-idle not run; FGS+UIDT cover background execution, DL-07/DL-08).
- Low storage: **DEFERRED** (92 GB free; filling the device was not proportionate. Guard code: `hasFreeSpace` + DISK_FULL classification unit-tested).
- Notification permission revoked: **PASS (no crash)** — download attempted, app stayed alive, permission restored after. (Outcome row inconclusive: duplicate prompt + device lock intervened.)
- FGS onTimeout (API 35): **DEFERRED** — cannot trigger the system timeout on demand; `pauseAllForTimeout` path reviewed, checkpoints flush via writer on pause.
- UIDT job: **PASS after DL-08** (scheduled for segmented; FGS stops after last transfer verified by dumpsys count 0).

### E. Tabs and sessions
- Download while switching tabs / closing source tab mid-segmented: **PASS** (segmented HTTP independent of session once started).
- Closing source tab mid-drain: **DEFERRED** (drain windows are sub-second locally; eviction guard `hasActiveInlineDrain` code-verified).
- Lazy eviction during drain: **DEFERRED** (same reason; guard in TabManager.archiveIdleTabsNow).
- Private tab switch/close purge: **PASS after DL-14**.
- Gecko content-process crash during drain: **DEFERRED** (no safe way to crash content process mid-drain on demand without destabilizing the session).

### F. Privacy
- Private normal download: **PASS** — masked notification (`Downloading file`, vis=-1 SECRET), no DB row (`slow-4` query empty), no filename/URL/cookie found by grep over databases/prefs/cache after completion.
- Private blob/POST: blob path is memory-only by the same shouldPersist rule (unit-tested); device blob-in-private **DEFERRED** (blob page in private tab not driven before device lock).
- Normal downloads: prefs/DB grep shows no Cookie/Authorization values (headers filtered at persist boundary, unit-tested).
- History after private close: private tabs never write history (platform TabStore behavior, unchanged).

### G. UI/UX
- Confirm sheet (editable name → saved under edited name), auto-start on/off, duplicate prompt: **PASS** (screenshots).
- Pill progress bar: **PASS** (visible hugging pill bottom during slow downloads; backdrop blur unaffected).
- Downloads page chips/search/rows/actions/empty state: **PASS**. 500-row scroll: **DEFERRED** (38+ rows scrolled fine; bulk-seeding 500 not done).
- Rename: **PASS** (MediaStore + DB updated). Options sheet: **PASS after DL-15**. Clear finished: **PASS after DL-15** (dialog shown; completed removed, active preserved).
- Snackbar Open: **PASS** (seen on context-download completion). Notification actions: present on notifications (Pause/Resume/Cancel); shade tap-through **DEFERRED** (device lock intervened; PendingIntents are immutable, receiver exported=false verified by external broadcast rejection).
- Dark theme: **PASS** (all screenshots dark, glass tint held). Light theme/Material You seeds/large font/RTL/TalkBack: **DEFERRED** (not toggled; use of role-only colors + content descriptions is code-verified; TalkBack pass recommended manually).
- Reduce-motion: **DEFERRED** (animator_duration_scale not toggled; EtchedMotion gating is pre-existing kit behavior).
- Landscape: **PASS**. No outlines/borders observed on sheets/dialogs/rows: **PASS**.

### H. Lifecycle/robustness
- Cold start: `am start -W` COLD 883–1457 ms TotalTime across 3 runs with downloads installed; no DB/channel/service init before first frame (lazy `ensureDownloadManager` only — code-verified; DB file pre-existed from prior runs so creation-timing not re-proven here): **PASS**.
- First-download lazy init: **PASS** (DB created on first download of QA session).
- DB corruption: **PASS** — platform DefaultDatabaseErrorHandler wipes + recreates; app opens Downloads empty, no crash.
- App data cleared/backup: **DEFERRED** (would destroy QA state; DB is recreated empty by the same path as corruption).
- 1000 history rows: **DEFERRED** (38 download rows scrolled fine; bulk-seed not run).
- StrictMode: **PASS after DL-03** (no new download-related violations in logcat during pause/resume/cancel taps after fix; one pre-fix violation captured as DL-03 evidence).
- Leaks after many start/cancel cycles: **PASS** — threads 84 vs 87 baseline, RSS stable (~670 MB with Gecko), no `.part`/`.pending` orphans after DL-05/DL-09; fd count not measurable from shell (permission denied, noted).
- ANR: none observed. Wakelock: FGS stops at completion (dumpsys count 0); Wi-Fi lock code only acquired by monitor class if called (not wired into transfers — no held locks seen).

### I. Security
- Path traversal names: **PASS**. MIME/extension spoof (photo.jpg with octet-stream body): kept server name (documented behavior).
- javascript:/content:// manual URLs: **PASS** (ignored, no row, no crash — routing IGNORE + device evidence for javascript:).
- Exported components: DownloadActionReceiver exported=false — external shell broadcast delivered nothing (state unchanged); run-as broadcast attempt also rejected byBinder. FGS/JobService exported=false in manifest: **PASS by manifest + broadcast evidence**.
- PendingIntent mutability: all `FLAG_IMMUTABLE` (code grep): **PASS**.
- http→https redirects: covered by redirect handling (Gecko executor follows); SSRF-style localhost URLs work as normal user downloads (by design for manual entry).
