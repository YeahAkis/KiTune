package app.vitune.android.ui.screens.recap

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

private const val LOOP_MS = 60_000
private const val TAU = 2 * PI.toFloat()
private const val FAINT = 0.08f
private const val BAR_RISE = 90f
private const val BAR_FALL = 10f
private val Daytime = 7..18

private class Particle(random: Random) {
    val x = random.nextFloat()
    val y = random.nextFloat()
    val size = random.nextFloat()
    val phase = random.nextFloat()
    val speed = random.nextInt(2, 5)
    val kind = random.nextInt(4)
}

private fun wave(turns: Float) = sin(turns * TAU)

private fun particles(count: Int) = Random(count).let { random -> List(count) { Particle(random) } }

@Composable
fun RecapBackdrop(
    slide: Slide,
    recap: Recap,
    music: RecapMusic?,
    focus: () -> Offset?
) {
    val loop = rememberInfiniteTransition(label = "backdrop").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing)),
        label = "loop"
    )
    val color = slide.foreground
    val path = remember { Path() }

    when (slide) {
        Slide.Intro -> Canvas(Modifier.fillMaxSize()) { sunburst(loop.value, color, focus() ?: center) }
        Slide.Minutes -> Canvas(Modifier.fillMaxSize()) { clock(loop.value, color, slide.accent) }
        Slide.Variety -> {
            val notes = remember { particles(16) }
            Canvas(Modifier.fillMaxSize()) { notes(loop.value, color, notes) }
        }

        Slide.Guess -> {
            val measurer = rememberTextMeasurer()
            val mark = remember(measurer) { measurer.measure("?", recapStyle(220, color)) }
            Canvas(Modifier.fillMaxSize()) { questions(loop.value, color, mark) }
        }

        Slide.TopSong -> Canvas(Modifier.fillMaxSize()) { record(loop.value, color, focus() ?: center) }
        Slide.TopSongs -> {
            val bars = rememberBars(music, loop)
            Canvas(Modifier.fillMaxSize()) { equalizer(bars.value, slide.accent) }
        }

        Slide.TopArtist -> Canvas(Modifier.fillMaxSize()) { ripples(loop.value, color, focus() ?: center) }
        Slide.Hours -> {
            val stars = remember { particles(48) }
            val day = remember(recap) { recap.hours.indices.maxBy { recap.hours[it] } in Daytime }
            Canvas(Modifier.fillMaxSize()) {
                if (day) sun(loop.value, color) else night(loop.value, color, stars)
            }
        }

        Slide.Months -> Canvas(Modifier.fillMaxSize()) { waves(loop.value, color, path) }
        Slide.Age -> Canvas(Modifier.fillMaxSize()) { treeRings(loop.value, color, path) }
        Slide.Summary -> {
            val confetti = remember { particles(36) }
            Canvas(Modifier.fillMaxSize()) { confetti(loop.value, confetti) }
        }
    }
}

private fun DrawScope.sunburst(loop: Float, color: Color, middle: Offset) {
    val radius = size.height

    repeat(12) { i ->
        drawArc(
            color = color.copy(alpha = FAINT),
            startAngle = i * 30f + loop * 360f,
            sweepAngle = 15f,
            useCenter = true,
            topLeft = middle - Offset(radius, radius),
            size = Size(radius * 2, radius * 2)
        )
    }
}

private fun DrawScope.clock(loop: Float, color: Color, accent: Color) {
    val radius = size.height * 0.42f

    repeat(60) { i ->
        val major = i % 5 == 0

        rotate(i * 6f) {
            drawLine(
                color = color.copy(alpha = if (major) 0.22f else 0.1f),
                start = center - Offset(0f, radius),
                end = center - Offset(0f, radius * if (major) 0.9f else 0.95f),
                strokeWidth = (if (major) 6.dp else 3.dp).toPx(),
                cap = StrokeCap.Round
            )
        }
    }

    rotate(loop * 360f) {
        drawLine(
            color = accent.copy(alpha = 0.5f),
            start = center - Offset(0f, radius * 0.6f),
            end = center - Offset(0f, radius * 0.86f),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.notes(loop: Float, color: Color, notes: List<Particle>) = notes.forEach { note ->
    val rise = (note.phase + loop * note.speed) % 1f
    val head = (10 + note.size * 14).dp.toPx()
    val spot = Offset(
        x = note.x * size.width + wave(loop * note.speed * 2 + note.phase) * head,
        y = size.height * 1.1f - rise * size.height * 1.25f
    )
    val tint = color.copy(alpha = FAINT)

    if (note.kind == 0) {
        drawCircle(tint, radius = head * 1.3f, center = spot, style = Stroke(head * 0.9f))
        return@forEach
    }

    val stem = head * 0.28f
    val height = head * 3.4f
    val shape = Path().apply {
        addOval(Rect(spot.x - head, spot.y - head * 0.75f, spot.x + head, spot.y + head * 0.75f))
    }
    val rest = Path().apply {
        addRect(Rect(spot.x + head - stem, spot.y - height, spot.x + head, spot.y))

        if (note.kind == 1) {
            moveTo(spot.x + head, spot.y - height)
            quadraticTo(
                spot.x + head * 1.2f, spot.y - height * 0.7f,
                spot.x + head * 2.1f, spot.y - height * 0.45f
            )
            quadraticTo(
                spot.x + head * 1.5f, spot.y - height * 0.6f,
                spot.x + head, spot.y - height * 0.62f
            )
            close()
        } else {
            val second = spot.x + head * 2.6f
            addRect(Rect(spot.x + head, spot.y - height, second + head, spot.y - height + stem * 2))
            addRect(Rect(second + head - stem, spot.y - height, second + head, spot.y))
            addOval(Rect(second - head, spot.y - head * 0.75f, second + head, spot.y + head * 0.75f))
        }
    }

    rotate(degrees = wave(loop * note.speed + note.phase) * 14f, pivot = spot) {
        drawPath(Path.combine(PathOperation.Union, shape, rest), tint)
    }
}

private fun DrawScope.questions(loop: Float, color: Color, mark: TextLayoutResult) {
    fun question(x: Float, y: Float, phase: Float, tilt: Float) {
        val spot = Offset(x * size.width, y * size.height + wave(loop * 5 + phase) * 14.dp.toPx())

        rotate(degrees = tilt + wave(loop * 7 + phase) * 9f, pivot = spot) {
            drawText(
                textLayoutResult = mark,
                color = color.copy(alpha = FAINT),
                topLeft = spot - Offset(mark.size.width / 2f, mark.size.height / 2f)
            )
        }
    }

    question(0.12f, 0.16f, phase = 0f, tilt = -18f)
    question(0.86f, 0.3f, phase = 0.35f, tilt = 16f)
    question(0.14f, 0.72f, phase = 0.6f, tilt = 12f)
    question(0.82f, 0.9f, phase = 0.85f, tilt = -14f)
}

private fun DrawScope.record(loop: Float, color: Color, middle: Offset) {
    val radius = size.width * 0.95f

    drawCircle(color.copy(alpha = FAINT), radius = radius, center = middle)

    repeat(9) { i ->
        drawCircle(
            color = color.copy(alpha = 0.1f),
            radius = radius * (0.4f + i * 0.065f),
            center = middle,
            style = Stroke(1.5.dp.toPx())
        )
    }

    listOf(0f, 180f).forEach { start ->
        drawArc(
            color = color.copy(alpha = FAINT),
            startAngle = start + loop * 360f * 5,
            sweepAngle = 34f,
            useCenter = true,
            topLeft = middle - Offset(radius, radius),
            size = Size(radius * 2, radius * 2)
        )
    }
}

private fun idleBar(loop: Float, i: Int) =
    abs(wave(loop * (22 + i * 5 % 9) + i * 0.37f)) * 0.6f +
        abs(wave(loop * (13 + i * 7 % 5) + i * 0.21f)) * 0.4f

@Composable
private fun rememberBars(music: RecapMusic?, loop: State<Float>): State<FloatArray> {
    val bars = remember { mutableStateOf(FloatArray(SPECTRUM_BANDS)) }

    LaunchedEffect(music) {
        var last = withFrameNanos { it }

        while (true) withFrameNanos { now ->
            val seconds = (now - last) / 1e9f
            val levels = music?.levels(now)
            last = now

            bars.value = FloatArray(SPECTRUM_BANDS) { i ->
                val target = levels?.get(i) ?: idleBar(loop.value, i)
                val speed = if (target > bars.value[i]) BAR_RISE else BAR_FALL
                bars.value[i] + (target - bars.value[i]) * (1f - exp(-seconds * speed))
            }
        }
    }

    return bars
}

private fun DrawScope.equalizer(bars: FloatArray, color: Color) {
    val gap = 6.dp.toPx()
    val width = (size.width - gap * (bars.size + 1)) / bars.size

    bars.forEachIndexed { i, level ->
        val height = size.height * (0.04f + level * 0.34f)

        drawRoundRect(
            color = color.copy(alpha = 0.16f),
            topLeft = Offset(gap + i * (width + gap), size.height - height),
            size = Size(width, height + width),
            cornerRadius = CornerRadius(width / 3)
        )
    }
}

private fun DrawScope.ripples(loop: Float, color: Color, middle: Offset) = repeat(5) { i ->
    val spread = (i / 5f + loop * 5) % 1f

    drawCircle(
        color = color.copy(alpha = 0.2f * (1f - spread)),
        radius = size.width * (0.2f + spread * 0.9f),
        center = middle,
        style = Stroke((4 + spread * 22).dp.toPx())
    )
}

private fun DrawScope.night(loop: Float, color: Color, stars: List<Particle>) {
    stars.forEach { star ->
        val twinkle = 0.5f + 0.5f * wave(loop * star.speed * 4 + star.phase)

        drawCircle(
            color = color.copy(alpha = 0.08f + twinkle * 0.3f),
            radius = (1 + star.size * 2).dp.toPx(),
            center = Offset(star.x * size.width, star.y * size.height)
        )
    }

    val radius = size.width * 0.2f
    val middle = Offset(size.width * 0.24f, size.height * 0.17f + wave(loop * 4) * 8.dp.toPx())
    val moon = Path().apply { addOval(Rect(middle, radius)) }
    val shadow = Path().apply { addOval(Rect(middle + Offset(radius * 0.5f, -radius * 0.25f), radius * 0.85f)) }

    drawPath(Path.combine(PathOperation.Difference, moon, shadow), color.copy(alpha = 0.14f))
}

private fun DrawScope.sun(loop: Float, color: Color) {
    val middle = Offset(size.width * 0.18f, size.height * 0.14f)
    val radius = size.width * 0.2f

    drawCircle(color.copy(alpha = 0.12f), radius = radius, center = middle)

    repeat(16) { i ->
        val reach = if (i % 2 == 0) 1.9f else 1.6f

        rotate(degrees = i * 22.5f + loop * 360f, pivot = middle) {
            drawLine(
                color = color.copy(alpha = 0.12f),
                start = middle - Offset(0f, radius * 1.3f),
                end = middle - Offset(0f, radius * reach),
                strokeWidth = 8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.waves(loop: Float, color: Color, path: Path) = repeat(4) { layer ->
    val direction = if (layer % 2 == 0) 1 else -1
    val top = size.height * (0.7f + layer * 0.075f)
    val swell = (22 - layer * 3).dp.toPx()

    path.rewind()
    path.moveTo(0f, size.height)
    for (step in 0..48) {
        val x = step / 48f
        val y = wave(x * (1f + layer * 0.3f) + direction * loop * (5 + layer) + layer * 0.3f)
        path.lineTo(x * size.width, top + y * swell)
    }
    path.lineTo(size.width, size.height)
    path.close()

    drawPath(path, color.copy(alpha = 0.07f))
}

private fun DrawScope.treeRings(loop: Float, color: Color, path: Path) = repeat(11) { ring ->
    val radius = size.width * (0.14f + ring * 0.1f)

    path.rewind()
    for (step in 0 until 90) {
        val turn = step / 90f
        val bend = 1f +
            0.035f * wave(turn * 3 + loop * 2 + ring * 0.04f) +
            0.02f * wave(turn * 5 - loop * 3 + ring * 0.09f)
        val x = center.x + cos(turn * TAU) * radius * bend
        val y = center.y + sin(turn * TAU) * radius * bend

        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()

    drawPath(
        path = path,
        color = color.copy(alpha = 0.1f),
        style = Stroke((if (ring % 3 == 0) 7.dp else 3.dp).toPx())
    )
}

private val ConfettiColors = listOf(
    RecapColors.Orange,
    RecapColors.Mustard,
    RecapColors.Cream,
    RecapColors.Teal
)

private fun DrawScope.confetti(loop: Float, pieces: List<Particle>) = pieces.forEachIndexed { i, piece ->
    val fall = (piece.phase + loop * piece.speed) % 1f
    val width = (6 + piece.size * 8).dp.toPx()
    val spot = Offset(
        x = piece.x * size.width + wave(loop * piece.speed * 3 + piece.phase) * 18.dp.toPx(),
        y = (fall * 1.1f - 0.05f) * size.height
    )
    val color = ConfettiColors[i % ConfettiColors.size].copy(alpha = 0.25f)

    if (piece.kind == 0) drawCircle(color, radius = width / 2, center = spot)
    else rotate(degrees = (piece.phase + loop * piece.speed * 4) * 360f, pivot = spot) {
        drawRoundRect(
            color = color,
            topLeft = spot - Offset(width / 2, width),
            size = Size(width, width * 2),
            cornerRadius = CornerRadius(width / 4)
        )
    }
}
