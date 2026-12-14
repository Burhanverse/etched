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
import android.os.IBinder

/**
 * Foreground service keeping media audio alive when Etched is backgrounded,
 * backed by a real Android MediaSession and MediaStyle notification.
 */
class MediaPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var curTitle: String = "Playing media"
    private var curArtist: String = ""
    private var curAlbum: String = ""
    private var curPlaying: Boolean = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        mediaSession = MediaSession(this, "EtchedMedia").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        this@MediaPlaybackService.onPlay?.invoke() ?: onPlayCallback?.invoke()
                    }

                    override fun onPause() {
                        onPauseCallback?.invoke()
                    }

                    override fun onStop() {
                        onStopPlayback?.invoke()
                        stopServiceAndSession()
                    }

                    override fun onSkipToNext() {
                        onNextTrack?.invoke()
                    }

                    override fun onSkipToPrevious() {
                        onPreviousTrack?.invoke()
                    }
                },
            )
            isActive = true
        }
    }

    private val onPlay: (() -> Unit)? get() = onPlayCallback

    override fun onDestroy() {
        isRunning = false
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        when (intent?.action) {
            ACTION_TOGGLE_PLAY -> {
                curPlaying = !curPlaying
                onTogglePlayPause?.invoke()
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
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                onNextTrack?.invoke()
                updateMediaSessionState()
                val notification = buildNotification()
                if (curPlaying) {
                    startMediaForeground(notification)
                } else {
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
                }
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                onStopPlayback?.invoke()
                stopServiceAndSession()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_PAUSED -> {
                curTitle = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: curTitle
                curArtist = intent.getStringExtra(EXTRA_ARTIST) ?: curArtist
                curAlbum = intent.getStringExtra(EXTRA_ALBUM) ?: curAlbum
                curPlaying = false
                updateMediaSessionState()
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                }
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
                return START_NOT_STICKY
            }
            else -> {
                curTitle = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: curTitle
                curArtist = intent?.getStringExtra(EXTRA_ARTIST) ?: curArtist
                curAlbum = intent?.getStringExtra(EXTRA_ALBUM) ?: curAlbum
                curPlaying = intent?.getBooleanExtra(EXTRA_PLAYING, true) ?: true
                updateMediaSessionState()
                startMediaForeground(buildNotification())
                return START_NOT_STICKY
            }
        }
    }

    private fun startMediaForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopServiceAndSession() {
        runCatching {
            mediaSession?.isActive = false
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateMediaSessionState() {
        val session = mediaSession ?: return
        session.isActive = true
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, curTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, curArtist.ifBlank { "Etched" })
                .putString(MediaMetadata.METADATA_KEY_ALBUM, curAlbum)
                .build(),
        )
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS
        val stateCode = if (curPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(stateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (curPlaying) 1f else 0f)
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
        private const val ACTION_TOGGLE_PLAY = "com.etched.browser.media.TOGGLE"
        private const val ACTION_NEXT = "com.etched.browser.media.NEXT"
        private const val ACTION_STOP = "com.etched.browser.media.STOP"
        private const val ACTION_UPDATE_PAUSED = "com.etched.browser.media.UPDATE_PAUSED"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_ALBUM = "album"
        private const val EXTRA_PLAYING = "playing"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var onTogglePlayPause: (() -> Unit)? = null

        @Volatile
        var onPlayCallback: (() -> Unit)? = null

        @Volatile
        var onPauseCallback: (() -> Unit)? = null

        @Volatile
        var onNextTrack: (() -> Unit)? = null

        @Volatile
        var onPreviousTrack: (() -> Unit)? = null

        @Volatile
        var onStopPlayback: (() -> Unit)? = null

        fun sync(context: Context, title: String, artist: String, album: String, isPlaying: Boolean) {
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_PLAYING, isPlaying)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun updatePaused(context: Context, title: String, artist: String, album: String) {
            if (!isRunning) return
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                action = ACTION_UPDATE_PAUSED
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            runCatching {
                context.stopService(Intent(context, MediaPlaybackService::class.java))
            }
        }
    }
}
