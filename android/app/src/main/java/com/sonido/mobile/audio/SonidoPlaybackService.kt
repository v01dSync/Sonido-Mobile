package com.sonido.mobile.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.sonido.mobile.MainActivity
import com.sonido.mobile.R
import com.sonido.mobile.SonidoApp
import com.sonido.mobile.data.SonidoRepository
import java.util.concurrent.atomic.AtomicBoolean

class SonidoPlaybackService : MediaSessionService() {

    companion object {
        private const val SAMPLE_RATE = 48_000
        private const val PCM_FRAMES_PER_PULL = 1024
        private const val CHANNEL_ID = "sonido_playback"
    }

    private lateinit var repo: SonidoRepository
    private lateinit var audioManager: AudioManager
    private var mediaSession: MediaSession? = null
    private var player: SonidoMedia3Player? = null

    private val running = AtomicBoolean(false)
    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                repo.setPlaying(false)
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> repo.setPlaying(false)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> repo.setVolume(0.3f)
            AudioManager.AUDIOFOCUS_GAIN -> repo.setVolume(0.85f)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        repo = (application as SonidoApp).repository
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        createNotificationChannel()

        val customPlayer = SonidoMedia3Player(Looper.getMainLooper())
        player = customPlayer

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, customPlayer)
            .setSessionActivity(launchIntent)
            .build()

        repo.onServiceStateInvalidated = {
            Handler(Looper.getMainLooper()).post {
                player?.notifyStateChanged()
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            registerReceiver(
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            )
        }
        noisyRegistered = true

        startAudioPumpThread()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val snap = repo.playback.value
        if (!snap.isPlaying) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        repo.onServiceStateInvalidated = null
        running.set(false)
        audioThread?.join(500)
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
        abandonAudioFocus()
        if (noisyRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyRegistered = false
        }
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun startAudioPumpThread() {
        if (running.getAndSet(true)) return

        repo.core.setOutputSampleRate(SAMPLE_RATE.toUInt())

        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(PCM_FRAMES_PER_PULL * 2 * 2 * 4)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(minBufBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        track.play()

        audioThread = Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val shortBuf = ShortArray(PCM_FRAMES_PER_PULL * 2)
            while (running.get()) {
                val snap = repo.playback.value
                if (!snap.isPlaying) {
                    Thread.sleep(20)
                    continue
                }

                val samples = repo.core.renderPcmI16(PCM_FRAMES_PER_PULL.toUInt())
                val count = samples.size.coerceAtMost(shortBuf.size)
                var allZero = true
                for (i in 0 until count) {
                    val v = samples[i]
                    shortBuf[i] = v
                    if (v != 0.toShort()) allZero = false
                }

                if (allZero) {
                    Thread.sleep(10)
                } else {
                    track.write(shortBuf, 0, count, AudioTrack.WRITE_BLOCKING)
                }
            }
        }.apply {
            name = "sonido-audiotrack-pump"
            start()
        }
    }

    private fun requestAudioFocus(): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        focusRequest = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.playback_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.playback_channel_description)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    @OptIn(UnstableApi::class)
    private inner class SonidoMedia3Player(looper: Looper) : SimpleBasePlayer(looper) {

        fun notifyStateChanged() {
            if (repo.playback.value.isPlaying) {
                requestAudioFocus()
            }
            invalidateState()
        }

        override fun getState(): State {
            val snap = repo.playback.value
            val track = snap.currentTrack
            val commands = Player.Commands.Builder()
                .addAll(
                    COMMAND_PLAY_PAUSE,
                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_STOP,
                    COMMAND_GET_CURRENT_MEDIA_ITEM,
                    COMMAND_GET_METADATA
                )
                .build()

            val builder = State.Builder()
                .setAvailableCommands(commands)
                .setPlayWhenReady(snap.isPlaying, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(if (snap.hasSource) STATE_READY else STATE_IDLE)
                .setContentPositionMs { snap.positionMs.toLong() }

            if (track != null) {
                val meta = MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .apply {
                        track.coverUrl?.let { setArtworkUri(Uri.parse(it)) }
                    }
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setMediaMetadata(meta)
                    .build()

                val itemData = MediaItemData.Builder(track.id)
                    .setMediaItem(mediaItem)
                    .setDurationUs(snap.durationMs.toLong() * 1000L)
                    .build()

                builder
                    .setPlaylist(listOf(itemData))
                    .setCurrentMediaItemIndex(0)
            } else {
                builder.setPlaylist(emptyList())
            }

            return builder.build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            if (playWhenReady) {
                requestAudioFocus()
            }
            repo.setPlaying(playWhenReady)
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int
        ): ListenableFuture<*> {
            when (seekCommand) {
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> repo.nextTrack()
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> repo.previousTrack()
                else -> repo.seekTo(positionMs)
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            abandonAudioFocus()
            repo.stop()
            return Futures.immediateVoidFuture()
        }
    }
}
