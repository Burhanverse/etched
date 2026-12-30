// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.etched.browser.EtchedSyncJobService
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.PlacesSchema
import com.etched.browser.browser.sync.EtchedSyncManager
import com.etched.browser.browser.sync.KeyVaultLoadResult
import com.etched.browser.browser.sync.LoadedMasterKey
import com.etched.browser.browser.sync.MasterKeyVault
import com.etched.browser.browser.sync.SyncCrypto
import com.etched.browser.browser.sync.SyncFileEntry
import com.etched.browser.browser.sync.SyncFolderBackend
import com.etched.browser.browser.sync.SyncOpenTab
import com.etched.browser.browser.sync.SyncStatusKind
import com.etched.browser.browser.sync.SyncStorageException
import com.etched.browser.browser.sync.SyncVaultStorage
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.ShortcutRecord
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private class DebugMemoryKeyVault : MasterKeyVault {
    private var stored: Pair<String, ByteArray>? = null
    override fun hasStoredKey(): Boolean = stored != null
    override fun saveMasterKey(vaultId: String, masterKey: ByteArray) {
        stored = vaultId to masterKey.copyOf()
    }
    override fun loadMasterKey(): LoadedMasterKey {
        val s = stored ?: return LoadedMasterKey(KeyVaultLoadResult.NOT_CONFIGURED)
        return LoadedMasterKey(KeyVaultLoadResult.OK, vaultId = s.first, masterKey = s.second.copyOf())
    }
    override fun clear() {
        stored = null
    }
}

class FileSyncFolderBackend(
    private val rootDir: File,
    private val delayOnWritePredicate: ((String) -> Long)? = null,
    private val onBeforeDelayedWrite: ((String) -> Unit)? = null,
    private val revokeAccess: (() -> Boolean)? = null,
) : SyncFolderBackend {

    private fun checkAccess() {
        if (revokeAccess?.invoke() == true) {
            throw SyncStorageException.PermissionLost("Etched lost access to the sync folder. Choose the folder again.")
        }
    }

    private fun resolve(rel: String): File {
        val clean = rel.trim('/').replace('\\', '/')
        val f = if (clean.isEmpty()) rootDir else File(rootDir, clean)
        val rootCanon = rootDir.canonicalFile
        val fCanon = f.canonicalFile
        require(fCanon == rootCanon || fCanon.path.startsWith(rootCanon.path + File.separator)) {
            "Path escapes root: $rel"
        }
        return f
    }

    override suspend fun folderDisplayName(): String {
        checkAccess()
        return rootDir.name.ifBlank { "SyncFolder" }
    }

    override suspend fun list(dirPath: String): List<SyncFileEntry> {
        checkAccess()
        val dir = resolve(dirPath)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()?.map {
            SyncFileEntry(
                name = it.name,
                isDirectory = it.isDirectory,
                sizeBytes = if (it.isDirectory) 0L else it.length(),
                lastModifiedMs = it.lastModified(),
            )
        }.orEmpty()
    }

    override suspend fun stat(filePath: String): SyncFileEntry? {
        checkAccess()
        val f = resolve(filePath)
        if (!f.exists()) return null
        return SyncFileEntry(
            name = f.name,
            isDirectory = f.isDirectory,
            sizeBytes = if (f.isDirectory) 0L else f.length(),
            lastModifiedMs = f.lastModified(),
        )
    }

    override suspend fun readBytes(filePath: String, maxBytes: Int): ByteArray? {
        checkAccess()
        val f = resolve(filePath)
        if (!f.isFile) return null
        val bytes = f.readBytes()
        if (bytes.size > maxBytes) throw SyncStorageException.VaultCorrupt("Sync file exceeds $maxBytes bytes")
        return bytes
    }

    override suspend fun writeBytes(filePath: String, bytes: ByteArray) {
        checkAccess()
        val delayMs = delayOnWritePredicate?.invoke(filePath) ?: 0L
        if (delayMs > 0L) {
            onBeforeDelayedWrite?.invoke(filePath)
            kotlinx.coroutines.delay(delayMs)
        }
        val f = resolve(filePath)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
    }

    override suspend fun rename(filePath: String, newName: String): Boolean {
        checkAccess()
        val src = resolve(filePath)
        if (!src.exists()) return false
        val dst = File(src.parentFile, newName)
        if (dst.exists()) dst.delete()
        return src.renameTo(dst)
    }

    override suspend fun delete(filePath: String): Boolean {
        checkAccess()
        val f = resolve(filePath)
        return if (f.exists()) f.delete() else false
    }

    override suspend fun mkdirs(dirPath: String) {
        checkAccess()
        resolve(dirPath).mkdirs()
    }
}

object SyncDebugHarness {

    @Volatile
    private var activeDelayPredicate: ((String) -> Long)? = null

    @Volatile
    private var activeBeforeDelay: ((String) -> Unit)? = null

    @Volatile
    private var activeRevokeCheck: (() -> Boolean)? = null

    @JvmStatic
    fun createDebugBackend(uri: Uri): SyncFolderBackend? {
        if (uri.scheme != "file") return null
        val path = uri.path ?: return null
        return FileSyncFolderBackend(
            rootDir = File(path),
            delayOnWritePredicate = activeDelayPredicate,
            onBeforeDelayedWrite = activeBeforeDelay,
            revokeAccess = activeRevokeCheck,
        )
    }

    @JvmStatic
    fun handleDebugIntent(
        context: Context,
        intent: Intent,
        syncManager: EtchedSyncManager,
        placesDb: HistoryBookmarkDb,
        settingsStore: BrowserSettingsStore,
    ) {
        val cmd = intent.getStringExtra("debug_sync_cmd")
        val uiMode = intent.getStringExtra("debug_sync_ui")
        if (uiMode != null) {
            thread(name = "sync-debug-ui") {
                prepareUiState(context, uiMode, syncManager, placesDb, settingsStore)
            }
            return
        }
        if (cmd.isNullOrBlank()) return
        thread(name = "sync-debug-cmd") {
            when (cmd) {
                "inspect_db" -> runInspectDb(context, placesDb)
                "suite" -> runTwoDeviceSuite(context, syncManager, placesDb, settingsStore)
                "midwrite_start" -> runMidwriteStart(context, syncManager, placesDb)
                "midwrite_verify" -> runMidwriteVerify(context, syncManager, placesDb, settingsStore)
                "privacy" -> runPrivacyTest(context, syncManager, placesDb)
                "bench5k" -> runBench5k(context, syncManager, placesDb, settingsStore)
                "repro_reinstall_seed" -> runReproReinstallSeed(context, syncManager, placesDb)
                "repro_reinstall_restore" -> runReproReinstallRestore(context, syncManager, placesDb)
            }
        }
    }

    private fun prepareUiState(
        context: Context,
        mode: String,
        syncManager: EtchedSyncManager,
        placesDb: HistoryBookmarkDb,
        settingsStore: BrowserSettingsStore,
    ) {
        val sharedDir = File(context.filesDir, "sync_ui_shared")
        if (mode == "setup") {
            val latch = CountDownLatch(1)
            syncManager.turnOff(deleteRemote = false) { latch.countDown() }
            latch.await(10, TimeUnit.SECONDS)
            sharedDir.deleteRecursively()
            File(context.filesDir, "sync_ui_ready.txt").writeText("setup")
            return
        }
        sharedDir.deleteRecursively()
        sharedDir.mkdirs()
        val uri = Uri.fromFile(sharedDir)
        val pass = "Correct-Horse-99!"
        val setupLatch = CountDownLatch(1)
        syncManager.completeSetup(uri, pass) { setupLatch.countDown() }
        setupLatch.await(30, TimeUnit.SECONDS)
        syncManager.setToggle(EtchedSyncManager.KEY_SYNC_TABS, true)
        syncManager.setToggle(EtchedSyncManager.KEY_SYNC_HISTORY, true)

        val peerBDir = "etched_places_ui_b.db"
        context.deleteDatabase(peerBDir)
        context.getSharedPreferences("etched_sync_ui_b", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("etched_settings_ui_b", Context.MODE_PRIVATE).edit().clear().commit()
        val dbB = HistoryBookmarkDb(context, peerBDir)
        val settingsB = BrowserSettingsStore(context, "etched_settings_ui_b")
        val mgrB = EtchedSyncManager(
            context = context,
            placesDb = dbB,
            settingsStore = settingsB,
            keyVault = DebugMemoryKeyVault(),
            openTabsProvider = {
                listOf(SyncOpenTab("https://mozilla.org/en-US/", "Mozilla", System.currentTimeMillis()))
            },
            backendFactory = { u -> FileSyncFolderBackend(File(u.path!!)) },
            prefsName = "etched_sync_ui_b",
        )
        mgrB.setDeviceName("Pixel Tablet")
        val bLatch = CountDownLatch(1)
        mgrB.completeSetup(uri, pass) { bLatch.countDown() }
        bLatch.await(30, TimeUnit.SECONDS)

        val aLatch = CountDownLatch(1)
        syncManager.syncNow { aLatch.countDown() }
        aLatch.await(30, TimeUnit.SECONDS)
        dbB.close()
        File(context.filesDir, "sync_ui_ready.txt").writeText(mode)
    }

    private fun runInspectDb(context: Context, placesDb: HistoryBookmarkDb) {
        val bms = placesDb.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID)
        val scs = placesDb.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID)
        val hist = placesDb.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, 50)
        val flds = placesDb.listFoldersForSync(com.etched.browser.browser.sync.HlcTimestamp(1000L, 0, "chk"))
        val dbVer = placesDb.readableDatabase.version
        val sb = StringBuilder()
        sb.appendLine("db_version=$dbVer")
        sb.appendLine("bookmarks=${bms.size} folders=${flds.size} shortcuts=${scs.size} history=${hist.size}")
        bms.forEach { sb.appendLine("bm:${it.url}|${it.title}|${it.folder}") }
        flds.forEach { sb.appendLine("fld:${it.id}|${it.name}|${it.parentId}|${it.deleted}") }
        scs.forEach { sb.appendLine("sc:${it.url}|${it.title}") }
        hist.forEach { sb.appendLine("hist:${it.url}|${it.title}") }
        File(context.filesDir, "sync_inspect_db.txt").writeText(sb.toString())
    }

    private fun runTwoDeviceSuite(
        context: Context,
        mgrA: EtchedSyncManager,
        dbA: HistoryBookmarkDb,
        settingsA: BrowserSettingsStore,
    ) {
        val log = StringBuilder()
        fun record(name: String, ok: Boolean, detail: String = "") {
            log.appendLine("${if (ok) "PASS" else "FAIL"}: $name${if (detail.isNotEmpty()) " ($detail)" else ""}")
        }

        val sharedDir = File(context.filesDir, "sync_debug_shared")
        sharedDir.deleteRecursively()
        sharedDir.mkdirs()
        val uri = Uri.fromFile(sharedDir)

        val offLatch = CountDownLatch(1)
        mgrA.turnOff(deleteRemote = false) { offLatch.countDown() }
        offLatch.await(10, TimeUnit.SECONDS)

        context.deleteDatabase("etched_places_peer_b.db")
        context.getSharedPreferences("etched_sync_peer_b", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("etched_settings_peer_b", Context.MODE_PRIVATE).edit().clear().commit()
        val dbB = HistoryBookmarkDb(context, "etched_places_peer_b.db")
        val settingsB = BrowserSettingsStore(context, "etched_settings_peer_b")
        val tabsB = mutableListOf(SyncOpenTab("https://peer-b.example/tab1", "Peer B Tab", System.currentTimeMillis()))
        val mgrB = EtchedSyncManager(
            context = context,
            placesDb = dbB,
            settingsStore = settingsB,
            keyVault = DebugMemoryKeyVault(),
            openTabsProvider = { tabsB.toList() },
            backendFactory = { u -> FileSyncFolderBackend(File(u.path!!)) },
            prefsName = "etched_sync_peer_b",
        )

        fun syncBlocking(m: EtchedSyncManager) {
            val l = CountDownLatch(1)
            m.syncNow { l.countDown() }
            l.await(30, TimeUnit.SECONDS)
        }

        try {
            val pass1 = "Correct-Horse-99!"
            val wrongPass = "Wrong-Pass-99!"

            // 1. Setup on A + wrong passphrase rejection on B + join on B
            var setupResA: Result<Unit>? = null
            val sLatchA = CountDownLatch(1)
            mgrA.completeSetup(uri, pass1) { setupResA = it; sLatchA.countDown() }
            sLatchA.await(30, TimeUnit.SECONDS)
            record("1_setup_device_a", setupResA?.isSuccess == true && mgrA.uiState.value.enabled)

            var wrongResB: Result<Unit>? = null
            val wLatchB = CountDownLatch(1)
            mgrB.completeSetup(uri, wrongPass) { wrongResB = it; wLatchB.countDown() }
            wLatchB.await(30, TimeUnit.SECONDS)
            record("2_wrong_passphrase_rejected", wrongResB?.isFailure == true && !mgrB.uiState.value.enabled)

            var setupResB: Result<Unit>? = null
            val sLatchB = CountDownLatch(1)
            mgrB.completeSetup(uri, pass1) { setupResB = it; sLatchB.countDown() }
            sLatchB.await(30, TimeUnit.SECONDS)
            if (mgrB.uiState.value.restorePrompt != null) {
                val cLatchB = CountDownLatch(1)
                mgrB.confirmRestoreDevice(null) { setupResB = it; cLatchB.countDown() }
                cLatchB.await(30, TimeUnit.SECONDS)
            }
            record("3_join_device_b", setupResB?.isSuccess == true && mgrB.uiState.value.enabled)

            mgrA.setToggle(EtchedSyncManager.KEY_SYNC_HISTORY, true)
            mgrA.setToggle(EtchedSyncManager.KEY_SYNC_TABS, true)
            mgrB.setToggle(EtchedSyncManager.KEY_SYNC_HISTORY, true)
            mgrB.setToggle(EtchedSyncManager.KEY_SYNC_TABS, true)

            // 2. Bidirectional add/edit/delete/rename/move (bookmarks, nested folders, shortcuts, settings)
            dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://a1.example/", "A1", "Work/Projects")
            dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://a2.example/", "A2", "Personal/Projects")
            dbA.addShortcut(PlacesSchema.DEFAULT_PROFILE_ID, ShortcutRecord.create("Shortcut A", "https://sc-a.example/", System.currentTimeMillis()))
            settingsA.update { it.copy(httpsOnly = true, gpcEnabled = true) }
            mgrA.onUserSettingsChanged(setOf("httpsOnly", "gpcEnabled"))

            dbB.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://b1.example/", "B1", "Reading")
            dbB.addShortcut(PlacesSchema.DEFAULT_PROFILE_ID, ShortcutRecord.create("Shortcut B", "https://sc-b.example/", System.currentTimeMillis()))

            syncBlocking(mgrA)
            syncBlocking(mgrB)
            syncBlocking(mgrA)

            val bmsA = dbA.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID)
            val bmsB = dbB.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID)
            val scsA = dbA.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID)
            val scsB = dbB.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID)
            val addOk = bmsA.any { it.url == "https://b1.example/" } &&
                bmsB.any { it.url == "https://a1.example/" && it.folder == "Work/Projects" } &&
                bmsB.any { it.url == "https://a2.example/" && it.folder == "Personal/Projects" } &&
                scsA.any { it.url == "https://sc-b.example/" } &&
                scsB.any { it.url == "https://sc-a.example/" } &&
                settingsB.state.value.httpsOnly && settingsB.state.value.gpcEnabled
            record("4_bidirectional_add_nested_folders_settings", addOk, "bmsA=${bmsA.size},bmsB=${bmsB.size}")

            // Rename & move & delete
            dbB.updateBookmarkTitle(PlacesSchema.DEFAULT_PROFILE_ID, "https://a1.example/", "A1 Renamed")
            dbB.setBookmarkFolder(PlacesSchema.DEFAULT_PROFILE_ID, "https://a1.example/", "Archive")
            dbA.removeBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://b1.example/")
            syncBlocking(mgrB)
            syncBlocking(mgrA)
            syncBlocking(mgrB)
            val afterMoveA = dbA.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID)
            val afterMoveB = dbB.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID)
            val moveDelOk = afterMoveA.any { it.url == "https://a1.example/" && it.title == "A1 Renamed" && it.folder == "Archive" } &&
                afterMoveA.none { it.url == "https://b1.example/" } &&
                afterMoveB.none { it.url == "https://b1.example/" }
            record("5_rename_move_delete_both_ways", moveDelOk)

            // 3. History sync & clear history propagation
            dbA.recordVisit(PlacesSchema.DEFAULT_PROFILE_ID, "https://hist-a.example/", "Hist A")
            syncBlocking(mgrA)
            syncBlocking(mgrB)
            val histSynced = dbB.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, 20).any { it.url == "https://hist-a.example/" }
            dbB.clearHistory(PlacesSchema.DEFAULT_PROFILE_ID)
            syncBlocking(mgrB)
            syncBlocking(mgrA)
            val histCleared = dbA.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, 20).none { it.url == "https://hist-a.example/" }
            record("6_history_sync_and_clear", histSynced && histCleared)

            // 4. Offline edits while disconnected -> reconnect & converge
            dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://offline-a.example/", "Offline A", "")
            dbB.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://offline-b.example/", "Offline B", "")
            syncBlocking(mgrA)
            syncBlocking(mgrB)
            syncBlocking(mgrA)
            val offlineOk = dbA.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).any { it.url == "https://offline-b.example/" } &&
                dbB.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).any { it.url == "https://offline-a.example/" }
            record("7_offline_edits_converge", offlineOk)

            // 5. Tabs from other devices & Send to device
            val remoteTabsOnA = mgrA.uiState.value.devices.flatMap { it.openTabs }
            val tabsOk = remoteTabsOnA.any { it.url == "https://peer-b.example/tab1" }
            record("8_tabs_from_other_devices", tabsOk)

            mgrB.sendTabToDevice(mgrA.deviceId(), "https://sent-from-b.example/", "Sent From B")
            syncBlocking(mgrB)
            syncBlocking(mgrA)
            val incoming = mgrA.uiState.value.incomingTabs
            val sentOk = incoming.any { it.url == "https://sent-from-b.example/" }
            incoming.firstOrNull { it.url == "https://sent-from-b.example/" }?.let { mgrA.consumeIncomingTab(it.id) }
            record("9_send_to_device", sentOk && mgrA.uiState.value.incomingTabs.none { it.url == "https://sent-from-b.example/" })

            // 6. Revoked folder permission
            var revoked = true
            activeRevokeCheck = { revoked }
            syncBlocking(mgrA)
            val revokedOk = mgrA.uiState.value.status == SyncStatusKind.FOLDER_ACCESS_LOST
            revoked = false
            activeRevokeCheck = null
            syncBlocking(mgrA)
            record("10_revoked_folder_permission", revokedOk && mgrA.uiState.value.status == SyncStatusKind.READY)

            // 7. Change passphrase on A -> B detects NEEDS_PASSPHRASE -> B unlocks with new pass
            val pass2 = "New-Correct-Pass-88!"
            var chRes: Result<Unit>? = null
            val chLatch = CountDownLatch(1)
            mgrA.changePassphrase(pass1, pass2) { chRes = it; chLatch.countDown() }
            chLatch.await(30, TimeUnit.SECONDS)
            syncBlocking(mgrB)
            val bNeedsPass = mgrB.uiState.value.status == SyncStatusKind.NEEDS_PASSPHRASE
            var unlockRes: Result<Unit>? = null
            val uLatch = CountDownLatch(1)
            mgrB.unlockWithPassphrase(pass2) { unlockRes = it; uLatch.countDown() }
            uLatch.await(30, TimeUnit.SECONDS)
            record("11_change_passphrase_and_peer_unlock", chRes?.isSuccess == true && bNeedsPass && unlockRes?.isSuccess == true)

            // 8. Turn off and delete remote data
            val delLatch = CountDownLatch(1)
            mgrA.turnOff(deleteRemote = true) { delLatch.countDown() }
            delLatch.await(15, TimeUnit.SECONDS)
            val remoteGone = !File(sharedDir, SyncVaultStorage.ROOT_DIR).exists()
            syncBlocking(mgrB)
            val peerSeesMissing = mgrB.uiState.value.status == SyncStatusKind.ERROR
            val localIntact = dbA.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).any { it.url == "https://offline-a.example/" }
            record("12_turn_off_delete_remote", remoteGone && peerSeesMissing && localIntact)
        } catch (t: Throwable) {
            record("suite_exception", false, "${t.javaClass.simpleName}: ${t.message}")
        } finally {
            activeRevokeCheck = null
            val cleanB = CountDownLatch(1)
            mgrB.turnOff(deleteRemote = false) { cleanB.countDown() }
            cleanB.await(5, TimeUnit.SECONDS)
            dbB.close()
            EtchedSyncJobService.activeManager = mgrA
            File(context.filesDir, "sync_device_suite.txt").writeText(log.toString())
        }
    }

    private fun runMidwriteStart(
        context: Context,
        mgrA: EtchedSyncManager,
        dbA: HistoryBookmarkDb,
    ) {
        val sharedDir = File(context.filesDir, "sync_midwrite_shared")
        sharedDir.deleteRecursively()
        sharedDir.mkdirs()
        File(context.filesDir, "sync_midwrite_state.txt").delete()
        val uri = Uri.fromFile(sharedDir)

        val offLatch = CountDownLatch(1)
        mgrA.turnOff(deleteRemote = false) { offLatch.countDown() }
        offLatch.await(10, TimeUnit.SECONDS)

        dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://seq1.example/", "Seq 1", "")
        val sLatch = CountDownLatch(1)
        mgrA.completeSetup(uri, "Midwrite-Pass-99!") { sLatch.countDown() }
        sLatch.await(30, TimeUnit.SECONDS)

        // Now trigger seq=2 write and pause right after manifest.2.esync.tmp is written
        dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://seq2.example/", "Seq 2", "")
        activeDelayPredicate = { path -> if (path.endsWith("manifest.2.esync.tmp")) 8000L else 0L }
        activeBeforeDelay = {
            File(context.filesDir, "sync_midwrite_state.txt").writeText("READY_FOR_KILL")
        }
        mgrA.syncNow()
    }

    private fun runMidwriteVerify(
        context: Context,
        mgrA: EtchedSyncManager,
        dbA: HistoryBookmarkDb,
        settingsA: BrowserSettingsStore,
    ) {
        activeDelayPredicate = null
        activeBeforeDelay = null
        val sharedDir = File(context.filesDir, "sync_midwrite_shared")
        val devDir = File(sharedDir, "${SyncVaultStorage.DEVICES_DIR}/${mgrA.deviceId()}")
        val filesBefore = devDir.listFiles()?.map { it.name }.orEmpty()
        val hasManifest1 = filesBefore.contains("manifest.1.esync")
        val noManifest2 = !filesBefore.contains("manifest.2.esync")

        // Peer B reads seq=1 cleanly despite interrupted seq=2
        context.deleteDatabase("etched_places_mid_b.db")
        val dbB = HistoryBookmarkDb(context, "etched_places_mid_b.db")
        val settingsB = BrowserSettingsStore(context, "etched_settings_mid_b")
        val mgrB = EtchedSyncManager(
            context = context,
            placesDb = dbB,
            settingsStore = settingsB,
            keyVault = DebugMemoryKeyVault(),
            backendFactory = { u -> FileSyncFolderBackend(File(u.path!!)) },
            prefsName = "etched_sync_mid_b",
        )
        val bLatch = CountDownLatch(1)
        mgrB.completeSetup(Uri.fromFile(sharedDir), "Midwrite-Pass-99!") { bLatch.countDown() }
        bLatch.await(30, TimeUnit.SECONDS)
        val peerReadSeq1 = dbB.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).any { it.url == "https://seq1.example/" }

        // Now A syncs again cleanly and commits seq=2
        val aLatch = CountDownLatch(1)
        mgrA.syncNow { aLatch.countDown() }
        aLatch.await(30, TimeUnit.SECONDS)
        val filesAfter = devDir.listFiles()?.map { it.name }.orEmpty()
        val noTmpLeft = filesAfter.none { it.endsWith(".tmp") }
        val hasManifest2After = filesAfter.contains("manifest.2.esync")

        dbB.close()
        val ok = hasManifest1 && noManifest2 && peerReadSeq1 && noTmpLeft && hasManifest2After
        val msg = "PASS=$ok hasM1=$hasManifest1 noM2=$noManifest2 peerReadSeq1=$peerReadSeq1 noTmpLeft=$noTmpLeft hasM2After=$hasManifest2After"
        File(context.filesDir, "sync_midwrite_verify.txt").writeText(msg)
    }

    private fun runPrivacyTest(
        context: Context,
        mgrA: EtchedSyncManager,
        dbA: HistoryBookmarkDb,
    ) {
        val url = "https://privacy-sentinel.example/secret-42"
        val title = "Privacy Sentinel Title 42"

        // Case 1: Sync OFF -> real delete
        val offLatch = CountDownLatch(1)
        mgrA.turnOff(deleteRemote = false) { offLatch.countDown() }
        offLatch.await(10, TimeUnit.SECONDS)
        dbA.recordVisit(PlacesSchema.DEFAULT_PROFILE_ID, url, title)
        dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, url, title, "")
        dbA.removeBookmark(PlacesSchema.DEFAULT_PROFILE_ID, url)
        dbA.clearHistory(PlacesSchema.DEFAULT_PROFILE_ID)

        // Case 2: Sync ON -> tombstone + clear_history (no URL/title in tombstones)
        val sharedDir = File(context.filesDir, "sync_privacy_shared")
        sharedDir.deleteRecursively()
        sharedDir.mkdirs()
        val sLatch = CountDownLatch(1)
        mgrA.completeSetup(Uri.fromFile(sharedDir), "Privacy-Pass-99!") { sLatch.countDown() }
        sLatch.await(30, TimeUnit.SECONDS)
        dbA.recordVisit(PlacesSchema.DEFAULT_PROFILE_ID, url, title)
        dbA.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, url, title, "")
        dbA.removeBookmark(PlacesSchema.DEFAULT_PROFILE_ID, url)
        dbA.clearHistory(PlacesSchema.DEFAULT_PROFILE_ID)

        dbA.writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        File(context.filesDir, "sync_privacy_done.txt").writeText("DONE")
    }

    private fun runBench5k(
        context: Context,
        mgrA: EtchedSyncManager,
        dbA: HistoryBookmarkDb,
        settingsA: BrowserSettingsStore,
    ) {
        val sharedDir = File(context.filesDir, "sync_bench5k_shared")
        sharedDir.deleteRecursively()
        sharedDir.mkdirs()
        val uri = Uri.fromFile(sharedDir)

        val offLatch = CountDownLatch(1)
        mgrA.turnOff(deleteRemote = false) { offLatch.countDown() }
        offLatch.await(10, TimeUnit.SECONDS)

        // Seed 5,000 bookmarks directly into placesDb inside a single transaction
        val tSeedStart = System.nanoTime()
        val db = dbA.writableDatabase
        db.beginTransaction()
        try {
            db.delete("bookmarks", null, null)
            db.delete("bookmark_folders", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val tSeed0 = System.nanoTime()
        db.beginTransaction()
        try {
            for (i in 0 until 5000) {
                val folder = "Folder${i % 20}"
                val cv = android.content.ContentValues().apply {
                    put("profile_id", PlacesSchema.DEFAULT_PROFILE_ID)
                    put("url", "https://bench.example/item/$i")
                    put("title", "Benchmark Bookmark $i")
                    put("folder", folder)
                    put("created_at", 1_700_000_000_000L + i)
                }
                db.insert("bookmarks", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val seedMs = (System.nanoTime() - tSeed0) / 1_000_000L

        val sLatch = CountDownLatch(1)
        val tPush0 = System.nanoTime()
        mgrA.completeSetup(uri, "Bench-5k-Pass-99!") { sLatch.countDown() }
        sLatch.await(60, TimeUnit.SECONDS)
        val pushMs = (System.nanoTime() - tPush0) / 1_000_000L

        context.deleteDatabase("etched_places_bench_b.db")
        val dbB = HistoryBookmarkDb(context, "etched_places_bench_b.db")
        val settingsB = BrowserSettingsStore(context, "etched_settings_bench_b")
        val mgrB = EtchedSyncManager(
            context = context,
            placesDb = dbB,
            settingsStore = settingsB,
            keyVault = DebugMemoryKeyVault(),
            backendFactory = { u -> FileSyncFolderBackend(File(u.path!!)) },
            prefsName = "etched_sync_bench_b",
        )
        val bLatch = CountDownLatch(1)
        val tPull0 = System.nanoTime()
        mgrB.completeSetup(uri, "Bench-5k-Pass-99!") { bLatch.countDown() }
        bLatch.await(60, TimeUnit.SECONDS)
        val pullMs = (System.nanoTime() - tPull0) / 1_000_000L

        val countA = dbA.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size
        val countB = dbB.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size
        dbB.close()
        Runtime.getRuntime().gc()
        val msg = "seedMs=$seedMs pushMs=$pushMs pullMs=$pullMs totalSyncMs=${pushMs + pullMs} countA=$countA countB=$countB"
        File(context.filesDir, "sync_bench5k.txt").writeText(msg)
    }

    private fun runReproReinstallSeed(
        context: Context,
        mgr: EtchedSyncManager,
        db: HistoryBookmarkDb,
    ) {
        val dir = File(context.filesDir, "sync_repro_folder")
        dir.deleteRecursively()
        dir.mkdirs()
        val uri = Uri.fromFile(dir)
        val offL = CountDownLatch(1)
        mgr.turnOff(deleteRemote = false) { offL.countDown() }
        offL.await(10, TimeUnit.SECONDS)

        val log = StringBuilder()
        val pass = "Repro-Pass-99!"
        val sL = CountDownLatch(1)
        var setupErr: String? = null
        mgr.completeSetup(uri, pass) { res -> setupErr = res.exceptionOrNull()?.message; sL.countDown() }
        sL.await(30, TimeUnit.SECONDS)
        mgr.setToggle(EtchedSyncManager.KEY_SYNC_HISTORY, true)
        log.appendLine("seed_setup_ok=${setupErr == null} devId=${mgr.deviceId()}")

        db.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://repro1.example/", "R1", "Work/Projects")
        db.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://repro2.example/", "R2", "Work/Projects")
        db.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://repro3.example/", "R3", "Reading")
        db.addShortcut(PlacesSchema.DEFAULT_PROFILE_ID, ShortcutRecord.create("RS1", "https://rs1.example/", System.currentTimeMillis()))
        db.addShortcut(PlacesSchema.DEFAULT_PROFILE_ID, ShortcutRecord.create("RS2", "https://rs2.example/", System.currentTimeMillis()))
        db.recordVisit(PlacesSchema.DEFAULT_PROFILE_ID, "https://rh1.example/", "RH1")
        db.recordVisit(PlacesSchema.DEFAULT_PROFILE_ID, "https://rh2.example/", "RH2")
        db.recordVisit(PlacesSchema.DEFAULT_PROFILE_ID, "https://rh3.example/", "RH3")

        val syncL = CountDownLatch(1)
        mgr.syncNow { syncL.countDown() }
        syncL.await(30, TimeUnit.SECONDS)

        // Also add 1 bookmark and immediately call onAppBackground(false) (within <10 min)
        db.addBookmark(PlacesSchema.DEFAULT_PROFILE_ID, "https://repro4-bg.example/", "R4 BG", "Reading")
        mgr.onAppBackground(clearOnExitEnabled = false)
        Thread.sleep(1500)

        log.appendLine("seed_bm=${db.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size} seed_sc=${db.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID).size} seed_hist=${db.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, 50).size}")
        dir.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(dir).path }.forEach { f ->
            log.appendLine("file:${f.relativeTo(dir).path}:${f.length()}")
        }
        File(context.filesDir, "sync_repro_seed.txt").writeText(log.toString())
    }

    private fun runReproReinstallRestore(
        context: Context,
        mgr: EtchedSyncManager,
        db: HistoryBookmarkDb,
    ) {
        val dir = File(context.filesDir, "sync_repro_folder")
        val log = StringBuilder()
        val pass = "Repro-Pass-99!"

        // Case A: pick parent folder (sync_repro_folder)
        val inspectParentL = CountDownLatch(1)
        var inspectParent: com.etched.browser.browser.sync.SyncFolderInspectResult? = null
        mgr.inspectFolder(Uri.fromFile(dir)) { inspectParent = it; inspectParentL.countDown() }
        inspectParentL.await(15, TimeUnit.SECONDS)
        log.appendLine("caseA_inspect: hasExisting=${inspectParent?.hasExistingVault} err=${inspectParent?.error}")

        val joinAL = CountDownLatch(1)
        var joinAErr: String? = null
        mgr.completeSetup(Uri.fromFile(dir), pass) { joinAErr = it.exceptionOrNull()?.message; joinAL.countDown() }
        joinAL.await(30, TimeUnit.SECONDS)
        val promptA = mgr.uiState.value.restorePrompt
        if (promptA != null) {
            val pickId = promptA.matchedCandidate?.deviceId ?: promptA.candidates.firstOrNull()?.deviceId
            val cL = CountDownLatch(1)
            mgr.confirmRestoreDevice(pickId) { joinAErr = it.exceptionOrNull()?.message; cL.countDown() }
            cL.await(30, TimeUnit.SECONDS)
        }
        log.appendLine("caseA_after_join: matched=${promptA?.matchedCandidate != null} err=$joinAErr status=${mgr.uiState.value.status} msg=${mgr.uiState.value.statusMessage} devices=${mgr.uiState.value.devices.size} histOn=${mgr.uiState.value.syncHistory} bm=${db.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size} sc=${db.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID).size} hist=${db.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, 50).size}")

        // Now turn History toggle ON (triggers syncNow + clears peer cursors); wait for completion
        mgr.setToggle(EtchedSyncManager.KEY_SYNC_HISTORY, true)
        Thread.sleep(1000)
        val histSyncL = CountDownLatch(1)
        mgr.syncNow { histSyncL.countDown() }
        histSyncL.await(30, TimeUnit.SECONDS)
        log.appendLine("caseA_after_hist_toggle: hist=${db.listHistory(PlacesSchema.DEFAULT_PROFILE_ID, 50).size} bm=${db.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size}")

        // Turn off without deleting remote, then Case B: pick EtchedSync directly
        val offL = CountDownLatch(1)
        mgr.turnOff(deleteRemote = false) { offL.countDown() }
        offL.await(10, TimeUnit.SECONDS)
        db.writableDatabase.delete("bookmarks", null, null)
        db.writableDatabase.delete("bookmark_folders", null, null)
        db.writableDatabase.delete("shortcuts", null, null)
        db.writableDatabase.delete("history", null, null)

        val etchedSyncDir = File(dir, "EtchedSync")
        val inspectSelfL = CountDownLatch(1)
        var inspectSelf: com.etched.browser.browser.sync.SyncFolderInspectResult? = null
        mgr.inspectFolder(Uri.fromFile(etchedSyncDir)) { inspectSelf = it; inspectSelfL.countDown() }
        inspectSelfL.await(15, TimeUnit.SECONDS)
        log.appendLine("caseB_inspect_EtchedSync: hasExisting=${inspectSelf?.hasExistingVault} err=${inspectSelf?.error}")

        val joinBL = CountDownLatch(1)
        var joinBErr: String? = null
        mgr.completeSetup(Uri.fromFile(etchedSyncDir), pass) { joinBErr = it.exceptionOrNull()?.message; joinBL.countDown() }
        joinBL.await(30, TimeUnit.SECONDS)
        val promptB = mgr.uiState.value.restorePrompt
        if (promptB != null) {
            val pickId = promptB.matchedCandidate?.deviceId ?: promptB.candidates.firstOrNull()?.deviceId
            val cL = CountDownLatch(1)
            mgr.confirmRestoreDevice(pickId) { joinBErr = it.exceptionOrNull()?.message; cL.countDown() }
            cL.await(30, TimeUnit.SECONDS)
        }
        val nestedCreated = File(etchedSyncDir, "EtchedSync").exists()
        log.appendLine("caseB_after_join: matched=${promptB?.matchedCandidate != null} err=$joinBErr nestedCreated=$nestedCreated bm=${db.listBookmarksForProfile(PlacesSchema.DEFAULT_PROFILE_ID).size} sc=${db.listShortcuts(PlacesSchema.DEFAULT_PROFILE_ID).size}")

        File(context.filesDir, "sync_repro_restore.txt").writeText(log.toString())
    }
}
