// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.etched.browser.browser.BoundedMediaSnapshot
import com.etched.browser.browser.MediaIdentityRules
import com.etched.browser.browser.MediaOwnerKey

/**
 * Foreground service keeping media audio alive when Etched is backgrounded,
 * acting as a bounded memory-only adapter over the single already-running Gecko session.
 */
class MediaPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var curTitle: String = "Playing media"
    private var curArtist: String = ""
    private var curAlbum: String = ""
    private var curPlaying: Boolean = true
    private var curPositionMs: Long = PlaybackState.PLAYBACK_POSITION_UNKNOWN
    private var curDurationMs: Long = -1L
    private var curPlaybackRate: Float = 1f
    private var curCanSeek: Boolean = false
    private var isForegroundPosted: Boolean = false
    private var lastNotifiedTitle: String? = null
    private var lastNotifiedArtist: String? = null
    private var lastNotifiedPlaying: Boolean? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        activeInstance = this
        mediaSession = MediaSession(this, "EtchedMedia").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        validatedOwner()?.let { onPlayCallback?.invoke(it) }
                    }

                    override fun onPause() {
                        validatedOwner()?.let { onPauseCallback?.invoke(it) }
                    }

                    override fun onStop() {
                        validatedOwner()?.let { onStopPlayback?.invoke(it) }
                        clearPublicationAndStop(notifyEngineTeardown = false)
                    }

                    override fun onSeekTo(pos: Long) {
                        if (!curCanSeek || curDurationMs <= 0L) return
                        validatedOwner()?.let { onSeekToCallback?.invoke(it, pos.coerceIn(0L, curDurationMs)) }
                    }

                    override fun onSkipToNext() {
                        validatedOwner()?.let { onNextTrack?.invoke(it) }
                    }

                    override fun onSkipToPrevious() {
                        validatedOwner()?.let { onPreviousTrack?.invoke(it) }
                    }
                },
            )
            isActive = true
        }
    }

    private fun validatedOwner(): MediaOwnerKey? {
        val owner = activeCapturedOwner ?: return null
        if (owner.isPrivate || !owner.isValid) return null
        return if (ownerValidator?.invoke(owner) == true) owner else null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        clearPublicationAndStop(notifyEngineTeardown = true)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        isRunning = false
        isForegroundPosted = false
        publishedSnapshot = null
        activeCapturedOwner = null
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        when (intent?.action) {
            ACTION_TOGGLE_PLAY -> {
                validatedOwner()?.let { owner ->
                    curPlaying = !curPlaying
                    onTogglePlayPause?.invoke(owner)
                    updateMediaSessionState()
                    val notification = buildNotification()
                    if (curPlaying) {
                        startMediaForeground(notification)
                    } else {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            stopForeground(STOP_FOREGROUND_DETACH)
                        }
                        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                validatedOwner()?.let { owner ->
                    onNextTrack?.invoke(owner)
                    updateMediaSessionState()
                    val notification = buildNotification()
                    if (curPlaying) {
                        startMediaForeground(notification)
                    } else {
                        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                validatedOwner()?.let { owner ->
                    onStopPlayback?.invoke(owner)
                }
                clearPublicationAndStop(notifyEngineTeardown = false)
                return START_NOT_STICKY
            }
            ACTION_UPDATE_PAUSED -> {
                val snap = publishedSnapshot
                if (snap == null || snap.owner.isPrivate) {
                    clearPublicationAndStop(notifyEngineTeardown = false)
                    return START_NOT_STICKY
                }
                applySnapshotFields(snap, playingOverride = false)
                updateMediaSessionState()
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                }
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
                return START_NOT_STICKY
            }
            else -> {
                val snap = publishedSnapshot
                if (snap == null || snap.owner.isPrivate) {
                    clearPublicationAndStop(notifyEngineTeardown = false)
                    return START_NOT_STICKY
                }
                applySnapshotFields(snap)
                updateMediaSessionState()
                startMediaForeground(buildNotification())
                return START_NOT_STICKY
            }
        }
    }

    private fun applySnapshotDirect(snap: BoundedMediaSnapshot) {
        if (snap.owner.isPrivate) {
            clearPublicationAndStop(notifyEngineTeardown = false)
            return
        }
        ensureChannel()
        val chromeChanged = lastNotifiedTitle != snap.title ||
            lastNotifiedArtist != snap.origin ||
            lastNotifiedPlaying != snap.isPlaying ||
            !isForegroundPosted
        applySnapshotFields(snap)
        updateMediaSessionState()
        if (!chromeChanged) return
        lastNotifiedTitle = curTitle
        lastNotifiedArtist = curArtist
        lastNotifiedPlaying = curPlaying
        val notification = buildNotification()
        if (curPlaying) {
            startMediaForeground(notification)
        } else {
            if (isForegroundPosted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_DETACH)
                isForegroundPosted = false
            }
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun applySnapshotFields(snap: BoundedMediaSnapshot, playingOverride: Boolean? = null) {
        curTitle = snap.title
        curArtist = snap.origin
        curAlbum = ""
        curPlaying = playingOverride ?: snap.isPlaying
        curDurationMs = snap.durationMs
        curPositionMs = snap.positionMs
        curPlaybackRate = snap.playbackRate
        curCanSeek = snap.canSeek && snap.durationMs > 0L
    }

    private fun startMediaForeground(notification: Notification) {
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.isSuccess
        isForegroundPosted = started
        if (!started) {
            runCatching {
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun clearPublicationAndStop(notifyEngineTeardown: Boolean) {
        if (notifyEngineTeardown) {
            isRunning = false
            onTeardownEnginePlayback?.invoke()
            clearCommandSinks()
        }
        publishedSnapshot = null
        activeCapturedOwner = null
        curPlaying = false
        isForegroundPosted = false
        lastNotifiedTitle = null
        lastNotifiedArtist = null
        lastNotifiedPlaying = null
        runCatching {
            mediaSession?.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                    .build(),
            )
            mediaSession?.isActive = false
            if (notifyEngineTeardown) {
                mediaSession?.release()
                mediaSession = null
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    private fun updateMediaSessionState() {
        val session = mediaSession ?: return
        session.isActive = true
        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, curTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, curArtist.ifBlank { "Etched" })
            .putString(MediaMetadata.METADATA_KEY_ALBUM, curAlbum)
        if (curDurationMs > 0L) {
            metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, curDurationMs)
        }
        session.setMetadata(metaBuilder.build())
        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (curCanSeek && curDurationMs > 0L) {
            actions = actions or PlaybackState.ACTION_SEEK_TO
        }
        val stateCode = if (curPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val pos = if (curPositionMs >= 0L) curPositionMs else PlaybackState.PLAYBACK_POSITION_UNKNOWN
        val rate = if (curPlaying) curPlaybackRate.coerceAtLeast(0.25f) else 0f
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(stateCode, pos, rate)
                .build(),
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Media Playback",
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MediaPlaybackService::class.java).setAction(ACTION_TOGGLE_PLAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val nextIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MediaPlaybackService::class.java).setAction(ACTION_NEXT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, MediaPlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggleIcon = Icon.createWithResource(
            this,
            if (curPlaying) com.etched.browser.coreui.R.drawable.ic_solar_pause
            else com.etched.browser.coreui.R.drawable.ic_solar_play,
        )
        val nextIcon = Icon.createWithResource(
            this,
            com.etched.browser.coreui.R.drawable.ic_solar_skip_next,
        )
        val stopIcon = Icon.createWithResource(
            this,
            com.etched.browser.coreui.R.drawable.ic_solar_outline_close,
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(curTitle)
            .setContentText(curArtist.ifBlank { "Etched background media" })
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentIntent(openIntent)
            .setOngoing(curPlaying)
            .addAction(
                Notification.Action.Builder(
                    toggleIcon,
                    if (curPlaying) "Pause" else "Play",
                    toggleIntent,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    nextIcon,
                    "Next",
                    nextIntent,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    stopIcon,
                    "Stop",
                    stopIntent,
                ).build(),
            )
        mediaSession?.sessionToken?.let { token ->
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(token)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "etched_media"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_TOGGLE_PLAY = "${BuildConfig.APPLICATION_ID}.media.TOGGLE"
        private const val ACTION_NEXT = "${BuildConfig.APPLICATION_ID}.media.NEXT"
        private const val ACTION_STOP = "${BuildConfig.APPLICATION_ID}.media.STOP"
        private const val ACTION_UPDATE_PAUSED = "${BuildConfig.APPLICATION_ID}.media.UPDATE_PAUSED"

        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var activeInstance: MediaPlaybackService? = null

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var publishedSnapshot: BoundedMediaSnapshot? = null
            private set

        @Volatile
        var activeCapturedOwner: MediaOwnerKey? = null
            private set

        @Volatile
        var ownerValidator: ((MediaOwnerKey) -> Boolean)? = null

        @Volatile
        var onTogglePlayPause: ((MediaOwnerKey) -> Unit)? = null

        @Volatile
        var onPlayCallback: ((MediaOwnerKey) -> Unit)? = null

        @Volatile
        var onPauseCallback: ((MediaOwnerKey) -> Unit)? = null

        @Volatile
        var onNextTrack: ((MediaOwnerKey) -> Unit)? = null

        @Volatile
        var onPreviousTrack: ((MediaOwnerKey) -> Unit)? = null

        @Volatile
        var onSeekToCallback: ((MediaOwnerKey, Long) -> Unit)? = null

        @Volatile
        var onStopPlayback: ((MediaOwnerKey) -> Unit)? = null

        @Volatile
        var onTeardownEnginePlayback: (() -> Unit)? = null

        fun clearCommandSinks() {
            ownerValidator = null
            onTogglePlayPause = null
            onPlayCallback = null
            onPauseCallback = null
            onNextTrack = null
            onPreviousTrack = null
            onSeekToCallback = null
            onStopPlayback = null
            onTeardownEnginePlayback = null
            publishedSnapshot = null
            activeCapturedOwner = null
        }

        fun syncSnapshot(context: Context, snapshot: BoundedMediaSnapshot) {
            if (!MediaIdentityRules.canExposeExternally(snapshot.owner.isPrivate) || !snapshot.owner.isValid) {
                stop(context)
                return
            }
            publishedSnapshot = snapshot
            activeCapturedOwner = snapshot.owner
            val running = activeInstance
            if (running != null && isRunning) {
                mainHandler.post {
                    if (activeInstance === running && isRunning) {
                        running.applySnapshotDirect(snapshot)
                    }
                }
                return
            }
            if (!snapshot.isPlaying) return
            val intent = Intent(context, MediaPlaybackService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            publishedSnapshot = null
            activeCapturedOwner = null
            val running = activeInstance
            if (running != null && isRunning) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    running.clearPublicationAndStop(notifyEngineTeardown = false)
                } else {
                    mainHandler.post {
                        if (activeInstance === running) {
                            running.clearPublicationAndStop(notifyEngineTeardown = false)
                        }
                    }
                }
                return
            }
            runCatching {
                context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            }
            if (!isRunning) return
            runCatching {
                context.stopService(Intent(context, MediaPlaybackService::class.java))
            }
        }
    }
}
