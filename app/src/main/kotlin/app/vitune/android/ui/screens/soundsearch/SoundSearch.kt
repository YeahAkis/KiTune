package app.vitune.android.ui.screens.soundsearch

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.vitune.android.LocalPlayerAwareWindowInsets
import app.vitune.android.LocalPlayerServiceBinder
import app.vitune.android.R
import app.vitune.android.preferences.DataPreferences
import app.vitune.android.ui.components.LocalMenuState
import app.vitune.android.ui.components.themed.Header
import app.vitune.android.ui.components.themed.NonQueuedMediaItemMenu
import app.vitune.android.ui.components.themed.PrimaryButton
import app.vitune.android.ui.components.themed.SecondaryTextButton
import app.vitune.android.ui.items.SongItem
import app.vitune.android.utils.asMediaItem
import app.vitune.android.utils.audioLevel
import app.vitune.android.utils.center
import app.vitune.android.utils.forcePlay
import app.vitune.android.utils.hasPermission
import app.vitune.android.utils.medium
import app.vitune.android.utils.microphoneAudio
import app.vitune.android.utils.playingSong
import app.vitune.android.utils.secondary
import app.vitune.android.utils.semiBold
import app.vitune.android.utils.thumbnail
import app.vitune.compose.persist.persist
import app.vitune.core.ui.Dimensions
import app.vitune.core.ui.LocalAppearance
import app.vitune.core.ui.utils.px
import app.vitune.core.ui.utils.roundedShape
import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.bodies.QueueBody
import app.vitune.providers.innertube.requests.queue
import app.vitune.providers.soundsearch.SoundSearch
import coil3.compose.AsyncImage
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.onEach

private const val MAX_SECONDS = 15

@Immutable
private data class FoundSong(
    val song: Innertube.SongItem,
    val score: Int?
)

@Immutable
private sealed interface SoundSearchState {
    data object Idle : SoundSearchState
    data object Listening : SoundSearchState
    data object Searching : SoundSearchState
    data object NoMatch : SoundSearchState
    data object Failed : SoundSearchState
    data class Found(val songs: ImmutableList<FoundSong>) : SoundSearchState
}

private val SoundSearchState.isRunning
    get() = this == SoundSearchState.Listening || this == SoundSearchState.Searching

private suspend fun recognize(
    onLevel: (Float) -> Unit,
    onHeardEnough: () -> Unit
): SoundSearchState {
    val matches = SoundSearch.search(
        audio = microphoneAudio(
            sampleRate = SoundSearch.SAMPLE_RATE,
            seconds = MAX_SECONDS
        ).onEach { onLevel(it.audioLevel) },
        onHeardEnough = onHeardEnough
    )?.getOrNull() ?: return SoundSearchState.Failed

    if (matches.isEmpty()) return SoundSearchState.NoMatch

    val songs = Innertube.queue(QueueBody(videoIds = matches.map { it.videoId }))
        ?.getOrNull()
        ?.associateBy { it.key }
        ?: return SoundSearchState.Failed

    val found = matches.mapNotNull { match ->
        songs[match.videoId]?.let { FoundSong(song = it, score = match.score) }
    }

    return if (found.isEmpty()) SoundSearchState.NoMatch
    else SoundSearchState.Found(found.toImmutableList())
}

@Composable
fun SoundSearch(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current

    var state by persist<SoundSearchState>("soundSearch/state", SoundSearchState.Idle)
    var attempt by remember { mutableIntStateOf(0) }
    var level by remember { mutableFloatStateOf(0f) }
    var denied by remember { mutableStateOf(false) }

    val start: () -> Unit = {
        DataPreferences.soundSearchNoticeSeen = true
        denied = false
        attempt++
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> if (granted) start() else denied = true }
    )

    val listen = {
        if (context.hasPermission(Manifest.permission.RECORD_AUDIO)) start()
        else launcher.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(Unit) {
        if (state == SoundSearchState.Idle && DataPreferences.soundSearchNoticeSeen) listen()
    }

    LifecycleStartEffect(Unit) {
        onStopOrDispose { attempt = 0 }
    }

    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect

        val player = binder?.player
        val wasPlaying = player?.isPlaying == true
        if (wasPlaying) player.pause()

        state = SoundSearchState.Listening
        try {
            state = recognize(
                onLevel = { level = it },
                onHeardEnough = { state = SoundSearchState.Searching }
            )
        } finally {
            level = 0f
            if (state.isRunning) state = SoundSearchState.Idle
            if (wasPlaying && state !is SoundSearchState.Found) player.play()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
            )
    ) {
        Header(title = stringResource(R.string.sound_search)) {
            if (state is SoundSearchState.Found) SecondaryTextButton(
                text = stringResource(R.string.sound_search_again),
                onClick = listen
            )
        }

        when (val current = state) {
            is SoundSearchState.Found -> {
                val single = current.songs.singleOrNull()?.takeIf { it.score == null }

                if (single != null) FoundSongDetails(song = single.song)
                else FoundSongList(songs = current.songs)
            }

            else -> Recorder(
                state = current,
                level = level,
                denied = denied,
                onClick = { if (current.isRunning) attempt = 0 else listen() }
            )
        }
    }
}

@StringRes
private fun SoundSearchState.message(denied: Boolean) = when {
    denied -> R.string.sound_search_permission_declined
    this == SoundSearchState.Listening -> R.string.sound_search_listening
    this == SoundSearchState.Searching -> R.string.sound_search_searching
    this == SoundSearchState.NoMatch -> R.string.sound_search_no_match
    this == SoundSearchState.Failed -> R.string.sound_search_failed
    else -> R.string.sound_search_start
}

@Composable
private fun Recorder(
    state: SoundSearchState,
    level: Float,
    denied: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
    modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 48.dp)
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current

    val ring by animateFloatAsState(
        targetValue = if (state == SoundSearchState.Listening) level else 0f,
        label = ""
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(all = 40.dp)
            .drawBehind {
                drawCircle(
                    color = colorPalette.accent.copy(alpha = 0.25f),
                    radius = size.minDimension / 2 + ring * 40.dp.toPx()
                )
            }
            .size(96.dp)
            .clip(CircleShape)
            .background(if (state.isRunning) colorPalette.accent else colorPalette.background2)
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(R.drawable.mic),
            contentDescription = stringResource(R.string.sound_search),
            colorFilter = ColorFilter.tint(
                if (state.isRunning) colorPalette.onAccent else colorPalette.text
            ),
            modifier = Modifier.size(36.dp)
        )
    }

    BasicText(
        text = stringResource(state.message(denied)),
        style = typography.m.medium.center
    )

    if (denied) SecondaryTextButton(
        text = stringResource(R.string.open_settings),
        onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            )
        }
    ) else BasicText(
        text = stringResource(R.string.sound_search_notice),
        style = typography.xs.secondary.center
    )
}

@Composable
private fun FoundSongDetails(
    song: Innertube.SongItem,
    modifier: Modifier = Modifier
) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
    modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 24.dp)
) {
    val (_, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val thumbnailSize = 200.dp

    AsyncImage(
        model = song.thumbnail?.url?.thumbnail(thumbnailSize.px),
        contentDescription = null,
        modifier = Modifier
            .clip(8.dp.roundedShape)
            .size(thumbnailSize)
    )

    BasicText(
        text = song.info?.name.orEmpty(),
        style = typography.l.semiBold.center,
        modifier = Modifier.padding(top = 16.dp)
    )

    BasicText(
        text = song.authors?.joinToString("") { it.name.orEmpty() }.orEmpty(),
        style = typography.s.semiBold.secondary.center
    )

    PrimaryButton(
        icon = R.drawable.play,
        onClick = {
            binder?.stopRadio()
            binder?.player?.forcePlay(song.asMediaItem)
            binder?.setupRadio(song.info?.endpoint)
        },
        modifier = Modifier.padding(top = 16.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FoundSongList(
    songs: ImmutableList<FoundSong>,
    modifier: Modifier = Modifier
) = Column(modifier = modifier) {
    val (_, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val [currentMediaId, playing] = playingSong(binder)

    songs.forEach { (song, score) ->
        SongItem(
            song = song.asMediaItem,
            thumbnailSize = Dimensions.thumbnails.song,
            trailingContent = score?.let {
                {
                    BasicText(
                        text = stringResource(R.string.sound_search_score, it),
                        style = typography.xs.semiBold.secondary
                    )
                }
            },
            showDuration = false,
            isPlaying = playing && currentMediaId == song.key,
            modifier = Modifier.combinedClickable(
                onLongClick = {
                    menuState.display {
                        NonQueuedMediaItemMenu(
                            onDismiss = menuState::hide,
                            mediaItem = song.asMediaItem
                        )
                    }
                },
                onClick = {
                    binder?.stopRadio()
                    binder?.player?.forcePlay(song.asMediaItem)
                    binder?.setupRadio(song.info?.endpoint)
                }
            )
        )
    }
}
