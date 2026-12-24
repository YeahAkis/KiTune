package app.vitune.android.ui.screens.recap

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.vitune.android.models.Song
import app.vitune.android.service.PlayerService
import app.vitune.android.utils.asMediaItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private const val VOLUME = 0.8f
private const val FADE_STEPS = 12
private const val FADE_STEP_MS = 30L
private const val READY_TIMEOUT_MS = 8_000L
private const val READY_POLL_MS = 50L
private const val SCREEN_DELAY_MS = 25L
private const val CLOCK_SNAP_MS = 80f
private const val CLOCK_CORRECTION = 0.3f

private class PlaybackClock {
    private var player: Player? = null
    private var reported = 0L
    private var position = 0f
    private var frameNanos = 0L

    fun positionAt(player: Player, frameNanos: Long): Long {
        val current = player.currentPosition

        if (player !== this.player || !player.isPlaying) position = current.toFloat()
        else {
            position += (frameNanos - this.frameNanos) / 1e6f

            if (current != reported) {
                val error = current - position
                position += if (abs(error) > CLOCK_SNAP_MS) error else error * CLOCK_CORRECTION
            }
        }

        this.player = player
        this.frameNanos = frameNanos
        reported = current
        return position.toLong()
    }
}

@OptIn(UnstableApi::class)
class RecapMusic(context: Context, cache: Cache, songs: List<Song>) {
    private val attributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private val sourceFactory = DefaultMediaSourceFactory(
        PlayerService.createYouTubeDataSourceResolverFactory(context, cache)
    )

    private var active: ExoPlayer? = null
    private val clock = PlaybackClock()
    private val spectrums = mutableMapOf<ExoPlayer, RecapSpectrum>()

    private val players: Map<String, ExoPlayer> = songs
        .distinctBy { it.id }
        .associate { it.id to createPlayer(context, it) }

    var paused = false
        set(value) {
            field = value
            if (value) active?.pause() else active?.play()
        }

    var muted = false
        set(value) {
            field = value
            active?.volume = targetVolume
        }

    private val targetVolume get() = if (muted) 0f else VOLUME

    suspend fun awaitReady(song: Song) {
        withTimeoutOrNull(READY_TIMEOUT_MS) {
            while (playerFor(song)?.let { it.playbackState != Player.STATE_READY } == true) delay(READY_POLL_MS)
        }
    }

    suspend fun play(song: Song?) {
        val next = song?.let(::playerFor)
        val previous = active
        if (next === previous) return

        previous?.setAudioAttributes(attributes, false)
        active = next
        next?.let(::activate)

        val from = previous?.volume ?: 0f
        try {
            repeat(FADE_STEPS) {
                val progress = (it + 1f) / FADE_STEPS
                previous?.volume = from * (1f - progress)
                next?.volume = targetVolume * progress
                delay(FADE_STEP_MS)
            }
        } finally {
            if (previous !== active) previous?.pause()
        }
    }

    fun levels(frameNanos: Long): FloatArray? {
        val player = active ?: return null
        return spectrums[player]?.levelsAt(clock.positionAt(player, frameNanos) + SCREEN_DELAY_MS)
    }

    fun release() = players.values.forEach { it.release() }

    private fun playerFor(song: Song) = players[song.id]?.takeIf { it.playerError == null }
        ?: players.values.firstOrNull { it.playerError == null }

    private fun activate(player: ExoPlayer) {
        player.setAudioAttributes(attributes, true)
        if (!paused) player.play()
    }

    private fun renderersFactory(context: Context, spectrum: RecapSpectrum) =
        object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(spectrum))
                .build()
        }

    private fun createPlayer(context: Context, song: Song): ExoPlayer {
        val spectrum = RecapSpectrum()

        return ExoPlayer.Builder(context, renderersFactory(context, spectrum))
            .setMediaSourceFactory(sourceFactory)
            .build()
            .apply {
                spectrums[this] = spectrum
                repeatMode = Player.REPEAT_MODE_ONE
                volume = 0f
                addListener(
                    object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            if (active !== this@apply) return

                            active = players.values.firstOrNull { it.playerError == null }
                            active?.let {
                                activate(it)
                                it.volume = targetVolume
                            }
                        }
                    }
                )
                setMediaItem(song.asMediaItem, song.durationText.toMillis() / 3)
                prepare()
            }
    }

    private fun String?.toMillis(): Long = this
        ?.split(":")
        ?.fold(0L) { total, part -> total * 60 + (part.toLongOrNull() ?: 0L) }
        ?.times(1000)
        ?: 0L
}
