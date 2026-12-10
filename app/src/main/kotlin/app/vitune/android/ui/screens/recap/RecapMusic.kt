package app.vitune.android.ui.screens.recap

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.vitune.android.models.Song
import app.vitune.android.service.PlayerService
import app.vitune.android.utils.asMediaItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private const val VOLUME = 0.8f
private const val FADE_STEPS = 12
private const val FADE_STEP_MS = 30L
private const val READY_TIMEOUT_MS = 8_000L
private const val READY_POLL_MS = 50L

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

    fun release() = players.values.forEach { it.release() }

    private fun playerFor(song: Song) = players[song.id]?.takeIf { it.playerError == null }
        ?: players.values.firstOrNull { it.playerError == null }

    private fun activate(player: ExoPlayer) {
        player.setAudioAttributes(attributes, true)
        if (!paused) player.play()
    }

    private fun createPlayer(context: Context, song: Song): ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(sourceFactory)
        .build()
        .apply {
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

    private fun String?.toMillis(): Long = this
        ?.split(":")
        ?.fold(0L) { total, part -> total * 60 + (part.toLongOrNull() ?: 0L) }
        ?.times(1000)
        ?: 0L
}
