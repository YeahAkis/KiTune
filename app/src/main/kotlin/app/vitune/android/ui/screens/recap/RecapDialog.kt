package app.vitune.android.ui.screens.recap

import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.vitune.android.LocalPlayerServiceBinder
import app.vitune.android.R
import app.vitune.android.ui.components.HappyFox

@Composable
fun RecapDialog(
    range: RecapRange,
    onDismiss: () -> Unit
) = Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false
    )
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current

    var result by remember(range) { mutableStateOf<Result<Recap?>?>(null) }
    var music by remember(range) { mutableStateOf<RecapMusic?>(null) }

    LaunchedEffect(range) {
        result = runCatching {
            loadRecap(range)?.also { recap ->
                val songs = Slide.entries.mapNotNull { it.song(recap, revealed = true) }
                music = binder?.let { RecapMusic(context, it.cache, songs) }
                Slide.Intro.song(recap, revealed = false)?.let { music?.awaitReady(it) }
            }
        }.onFailure { Log.e("Recap", "Couldn't load the recap", it) }
    }

    DisposableEffect(range) {
        onDispose { music?.release() }
    }

    val recap = result?.getOrNull()

    when {
        recap != null -> RecapStory(recap = recap, music = music, onDismiss = onDismiss)

        else -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(RecapColors.Charcoal)
                .clickable(enabled = result != null, onClick = onDismiss)
                .padding(32.dp)
        ) {
            if (result == null) HappyFox(modifier = Modifier.size(160.dp))
            else Image(
                painter = painterResource(R.drawable.fox_sad),
                contentDescription = null,
                modifier = Modifier.size(144.dp)
            )

            Spacer(modifier = Modifier.height(32.dp))

            BasicText(
                text = stringResource(
                    when {
                        result == null -> R.string.recap_loading
                        result?.isFailure == true -> R.string.recap_failed
                        else -> R.string.recap_empty
                    }
                ),
                style = recapStyle(18, RecapColors.Cream, bold = false)
            )
        }
    }
}

@Composable
private fun RecapStory(
    recap: Recap,
    music: RecapMusic?,
    onDismiss: () -> Unit
) {
    val binder = LocalPlayerServiceBinder.current
    val slides = remember(recap) { slidesFor(recap) }
    val reveals = remember(slides) { slides.associateWith { RecapReveal() } }

    var index by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    var stopped by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var guessed by remember { mutableStateOf<String?>(null) }
    val progress = remember { Animatable(0f) }

    val slide = slides[index]
    val paused = held || stopped

    fun show(target: Int) {
        reveals.getValue(slides[target]).skipped = false
        index = target
    }

    DisposableEffect(binder) {
        val resume = binder?.player?.playWhenReady == true
        binder?.player?.pause()

        onDispose {
            if (resume) binder?.player?.play()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stopped = true }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { stopped = false }

    LaunchedEffect(music, index, guessed) {
        music?.play(slide.song(recap, guessed != null))
    }

    LaunchedEffect(music, stopped) { music?.paused = stopped }
    LaunchedEffect(music, muted) { music?.muted = muted }

    LaunchedEffect(index) { progress.snapTo(0f) }

    LaunchedEffect(index, paused, guessed) {
        val waiting = slide == Slide.Guess && guessed == null
        if (paused || waiting || slide == Slide.Summary) return@LaunchedEffect

        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = ((1f - progress.value) * slide.durationMs).toInt(),
                easing = LinearEasing
            )
        )
        if (index < slides.lastIndex) show(index + 1)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(slide.background)
            .pointerInput(slides) {
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    },
                    onLongPress = { },
                    onTap = { offset ->
                        when {
                            offset.x < size.width / 3 -> if (index > 0) show(index - 1)
                            !reveals.getValue(slides[index]).finished ->
                                reveals.getValue(slides[index]).skipped = true
                            slides[index] == Slide.Guess && guessed == null -> Unit
                            index < slides.lastIndex -> show(index + 1)
                        }
                    }
                )
            }
    ) {
        AnimatedContent(
            targetState = slide,
            transitionSpec = {
                (fadeIn(tween(450)) + scaleIn(tween(450), initialScale = 0.92f)) togetherWith
                    fadeOut(tween(250))
            },
            label = "recap slide"
        ) { current ->
            RecapSlide(
                slide = current,
                recap = recap,
                music = music,
                reveal = reveals.getValue(current),
                guessed = guessed,
                onGuess = { guessed = it },
                onReplay = {
                    guessed = null
                    show(0)
                },
                onClose = onDismiss
            )
        }

        Column(
            modifier = Modifier
                .systemBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                slides.indices.forEach { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(slide.foreground.copy(alpha = 0.3f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(
                                    when {
                                        i < index -> 1f
                                        i > index -> 0f
                                        else -> progress.value
                                    }
                                )
                                .background(slide.foreground)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row {
                Spacer(modifier = Modifier.weight(1f))
                RecapButton(
                    icon = if (muted) R.drawable.volume_off else R.drawable.volume_up,
                    tint = ColorFilter.tint(slide.foreground),
                    onClick = { muted = !muted }
                )
                RecapButton(
                    icon = R.drawable.close,
                    tint = ColorFilter.tint(slide.foreground),
                    onClick = onDismiss
                )
            }
        }
    }
}

@Composable
private fun RecapButton(
    icon: Int,
    tint: ColorFilter,
    onClick: () -> Unit
) = Image(
    painter = painterResource(icon),
    contentDescription = null,
    colorFilter = tint,
    modifier = Modifier
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .padding(10.dp)
        .size(22.dp)
)
