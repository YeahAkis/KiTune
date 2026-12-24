package app.vitune.android.ui.screens.recap

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vitune.android.R
import app.vitune.android.models.RecapSong
import app.vitune.android.models.Song
import app.vitune.android.ui.components.HappyFox
import app.vitune.android.utils.thumbnail
import coil3.compose.AsyncImage
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

object RecapColors {
    val Charcoal = Color(0xFF1D1B1A)
    val Cream = Color(0xFFF7EFE4)
    val Orange = Color(0xFFF0762B)
    val Plum = Color(0xFF452240)
    val Teal = Color(0xFF16524E)
    val Mustard = Color(0xFFF2B134)
}

private val Bold = FontFamily(Font(R.font.poppins_w700))
private val Medium = FontFamily(Font(R.font.poppins_w500))

fun recapStyle(size: Int, color: Color, bold: Boolean = true) = TextStyle(
    color = color,
    fontFamily = if (bold) Bold else Medium,
    fontSize = size.sp,
    lineHeight = (size * 1.2f).sp,
    textAlign = TextAlign.Center
)

enum class Slide(
    val background: Color,
    val foreground: Color,
    val accent: Color,
    val durationMs: Int = 7_000
) {
    Intro(RecapColors.Orange, RecapColors.Charcoal, RecapColors.Cream, durationMs = 5_000),
    Minutes(RecapColors.Charcoal, RecapColors.Cream, RecapColors.Orange),
    Variety(RecapColors.Cream, RecapColors.Charcoal, RecapColors.Orange, durationMs = 6_000),
    Guess(RecapColors.Plum, RecapColors.Cream, RecapColors.Mustard, durationMs = 3_500),
    TopSong(RecapColors.Orange, RecapColors.Charcoal, RecapColors.Cream, durationMs = 9_000),
    TopSongs(RecapColors.Charcoal, RecapColors.Cream, RecapColors.Orange, durationMs = 8_000),
    TopArtist(RecapColors.Teal, RecapColors.Cream, RecapColors.Mustard, durationMs = 9_000),
    Hours(RecapColors.Plum, RecapColors.Cream, RecapColors.Orange, durationMs = 8_000),
    Months(RecapColors.Mustard, RecapColors.Charcoal, RecapColors.Cream, durationMs = 8_000),
    Age(RecapColors.Teal, RecapColors.Cream, RecapColors.Mustard, durationMs = 8_000),
    Summary(RecapColors.Charcoal, RecapColors.Cream, RecapColors.Orange);

    fun song(recap: Recap, revealed: Boolean): Song? {
        val songs = recap.topSongs
        fun pick(i: Int) = songs.getOrElse(i) { songs.last() }.song

        return when (this) {
            Intro, Minutes -> pick(2)
            Variety -> pick(1)
            Guess -> if (revealed) pick(0) else null
            TopSong, TopSongs, Summary -> pick(0)
            TopArtist -> recap.topArtists.firstOrNull()?.song?.song ?: pick(0)
            Hours -> pick(3)
            Months, Age -> pick(4)
        }
    }
}

fun slidesFor(recap: Recap) = Slide.entries.filter {
    when (it) {
        Slide.Guess -> recap.guesses.isNotEmpty()
        Slide.TopArtist -> recap.topArtists.isNotEmpty()
        Slide.Months -> recap.months.size > 1
        Slide.Age -> recap.musicAge != null
        else -> true
    }
}

@Composable
fun RecapSlide(
    slide: Slide,
    recap: Recap,
    reveal: RecapReveal,
    guessed: String?,
    onGuess: (String) -> Unit,
    onReplay: () -> Unit,
    onClose: () -> Unit
) = CompositionLocalProvider(LocalRecapReveal provides reveal) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(slide.background)
    ) {
        Ears(color = slide.foreground)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 28.dp)
                .padding(top = 48.dp, bottom = 16.dp)
        ) {
            when (slide) {
                Slide.Intro -> Intro(slide, recap)
                Slide.Minutes -> Minutes(slide, recap)
                Slide.Variety -> Variety(slide, recap)
                Slide.Guess -> Guess(slide, recap, guessed, onGuess)
                Slide.TopSong -> TopSong(slide, recap)
                Slide.TopSongs -> TopSongs(slide, recap)
                Slide.TopArtist -> TopArtist(slide, recap)
                Slide.Hours -> Hours(slide, recap)
                Slide.Months -> Months(slide, recap)
                Slide.Age -> Age(slide, recap)
                Slide.Summary -> Summary(slide, recap, onReplay, onClose)
            }
        }
    }
}

class RecapReveal {
    var skipped by mutableStateOf(false)
    val parts = mutableSetOf<Animatable<Float, AnimationVector1D>>()
    val finished get() = skipped || parts.all { it.value == 1f }
}

private val LocalRecapReveal = compositionLocalOf { RecapReveal() }

@Composable
private fun reveal(
    spec: AnimationSpec<Float>,
    from: Float = 0f
): Animatable<Float, AnimationVector1D> {
    val reveal = LocalRecapReveal.current
    val value = remember { Animatable(from) }

    DisposableEffect(reveal) {
        reveal.parts += value
        onDispose { reveal.parts -= value }
    }

    LaunchedEffect(reveal, reveal.skipped) {
        if (reveal.skipped) value.snapTo(1f) else value.animateTo(1f, spec)
    }

    return value
}

@Composable
private fun Ears(color: Color) {
    val transition = rememberInfiniteTransition(label = "ears")
    val turn by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(40_000, easing = LinearEasing)),
        label = "turn"
    )
    val drift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(5_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drift"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        fun ear(x: Float, y: Float, radius: Float, angle: Float) {
            val center = Offset(x, y)

            rotate(degrees = angle, pivot = center) {
                drawPath(
                    path = Path().apply {
                        moveTo(x, y - radius)
                        lineTo(x + radius * 0.87f, y + radius * 0.5f)
                        lineTo(x - radius * 0.87f, y + radius * 0.5f)
                        close()
                    },
                    color = color.copy(alpha = 0.07f)
                )
            }
        }

        ear(size.width * 0.95f, size.height * 0.16f + drift * 40f, size.width * 0.4f, turn)
        ear(size.width * 0.05f, size.height * 0.82f - drift * 60f, size.width * 0.55f, -turn)
        ear(size.width * 0.8f, size.height * 0.95f, size.width * 0.2f, turn * 2)
    }
}

@Composable
private fun Entrance(
    delayMs: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shown = reveal(tween(durationMillis = 600, delayMillis = delayMs, easing = FastOutSlowInEasing))

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.graphicsLayer {
            alpha = shown.value
            translationY = (1f - shown.value) * 80f
        }
    ) {
        content()
    }
}

@Composable
private fun Line(
    text: String,
    size: Int,
    color: Color,
    delayMs: Int,
    bold: Boolean = true,
    maxLines: Int = 4
) = Entrance(delayMs = delayMs) {
    BasicText(
        text = text,
        style = recapStyle(size, color, bold),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Gap(height: Dp = 16.dp) = Spacer(modifier = Modifier.height(height))

@Composable
private fun Count(
    target: Long,
    size: Int,
    color: Color,
    delayMs: Int = 300
) {
    val value = reveal(tween(durationMillis = 1_800, delayMillis = delayMs, easing = FastOutSlowInEasing))
    val format = remember { NumberFormat.getIntegerInstance() }

    BasicText(
        text = format.format((target * value.value.toDouble()).toLong()),
        style = recapStyle(size, color),
        maxLines = 1
    )
}

@Composable
private fun Cover(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    round: Boolean = false
) = AsyncImage(
    model = url?.thumbnail(720),
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = modifier
        .size(size)
        .clip(if (round) CircleShape else RoundedCornerShape(size / 12))
        .background(RecapColors.Charcoal.copy(alpha = 0.25f))
)

@Composable
private fun Pop(content: @Composable () -> Unit) {
    val scale = reveal(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), from = 0.3f)

    Box(modifier = Modifier.scale(scale.value).rotate((1f - scale.value) * -40f)) {
        content()
    }
}

@Composable
private fun periodName(recap: Recap) = recap.range.year?.toString() ?: run {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    "${recap.range.from.format(format)} - ${recap.range.to.format(format)}"
}

@Composable
private fun ColumnScope.Intro(slide: Slide, recap: Recap) {
    Pop { HappyFox(modifier = Modifier.size(200.dp)) }
    Gap(32.dp)
    Line(stringResource(R.string.recap_your), 26, slide.foreground, delayMs = 300)
    Line(
        text = periodName(recap),
        size = if (recap.range.year != null) 88 else 26,
        color = slide.accent,
        delayMs = 600
    )
    Line(stringResource(R.string.recap_title), 40, slide.foreground, delayMs = 900)
    Gap(24.dp)
    Line(stringResource(R.string.recap_intro), 16, slide.foreground, delayMs = 1_600, bold = false)
}

@Composable
private fun ColumnScope.Minutes(slide: Slide, recap: Recap) {
    Line(stringResource(R.string.recap_minutes_before), 24, slide.foreground, delayMs = 0)
    Gap()
    Count(target = recap.minutes, size = 80, color = slide.accent)
    Line(stringResource(R.string.recap_minutes_after), 28, slide.foreground, delayMs = 600)
    Gap(40.dp)

    val days = recap.minutes / 1_440f
    Line(
        text = if (days >= 1f) stringResource(R.string.recap_minutes_days, days)
        else stringResource(R.string.recap_minutes_hours, recap.minutes / 60f),
        size = 18,
        color = slide.foreground,
        delayMs = 2_400,
        bold = false
    )
}

@Composable
private fun ColumnScope.Variety(slide: Slide, recap: Recap) {
    Count(target = recap.songCount.toLong(), size = 96, color = slide.accent)
    Line(
        pluralStringResource(R.plurals.recap_different_songs, recap.songCount),
        26,
        slide.foreground,
        delayMs = 300
    )
    Gap(48.dp)
    Count(target = recap.artistCount.toLong(), size = 96, color = slide.accent, delayMs = 1_500)
    Line(
        pluralStringResource(R.plurals.recap_artists, recap.artistCount),
        26,
        slide.foreground,
        delayMs = 1_500
    )
}

@Composable
private fun ColumnScope.Guess(
    slide: Slide,
    recap: Recap,
    guessed: String?,
    onGuess: (String) -> Unit
) {
    val answer = recap.topSongs.first().song.id

    Line(
        text = stringResource(
            when (guessed) {
                null -> R.string.recap_guess
                answer -> R.string.recap_guess_right
                else -> R.string.recap_guess_wrong
            }
        ),
        size = 28,
        color = slide.foreground,
        delayMs = 0
    )
    Gap(32.dp)

    recap.guesses.forEachIndexed { i, entry ->
        val id = entry.song.id

        Entrance(delayMs = 300 + i * 200) {
            SongRow(
                entry = entry,
                color = if (guessed != null && id == answer) RecapColors.Charcoal else slide.foreground,
                modifier = Modifier
                    .alpha(if (guessed == null || id == answer || id == guessed) 1f else 0.35f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        if (guessed != null && id == answer) slide.accent
                        else slide.foreground.copy(alpha = 0.1f)
                    )
                    .border(
                        width = 2.dp,
                        color = if (guessed == id) slide.accent else Color.Transparent,
                        shape = RoundedCornerShape(20.dp)
                    )
                    .clickable(enabled = guessed == null) { onGuess(id) }
                    .padding(12.dp)
            )
        }
        Gap(12.dp)
    }
}

@Composable
private fun SongRow(
    entry: RecapSong,
    color: Color,
    modifier: Modifier = Modifier,
    rank: Int? = null
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    modifier = modifier.fillMaxWidth()
) {
    if (rank != null) BasicText(
        text = rank.toString(),
        style = recapStyle(24, color),
        modifier = Modifier.width(24.dp)
    )

    Cover(url = entry.song.thumbnailUrl, size = 56.dp)

    Column(modifier = Modifier.weight(1f)) {
        BasicText(
            text = entry.song.title,
            style = recapStyle(16, color).copy(textAlign = TextAlign.Start),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        BasicText(
            text = entry.song.artistsText.orEmpty(),
            style = recapStyle(13, color, bold = false).copy(textAlign = TextAlign.Start),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColumnScope.TopSong(slide: Slide, recap: Recap) {
    val top = recap.topSongs.first()

    Line(stringResource(R.string.recap_top_song), 24, slide.foreground, delayMs = 0)
    Gap(28.dp)
    Pop { Cover(url = top.song.thumbnailUrl, size = 260.dp) }
    Gap(28.dp)
    Line(top.song.title, 30, slide.foreground, delayMs = 700, maxLines = 2)
    Line(top.song.artistsText.orEmpty(), 18, slide.foreground, delayMs = 900, bold = false, maxLines = 1)
    Gap(24.dp)
    Line(
        pluralStringResource(R.plurals.recap_played_times, top.plays, top.plays),
        22,
        slide.accent,
        delayMs = 1_800
    )
}

@Composable
private fun ColumnScope.TopSongs(slide: Slide, recap: Recap) {
    Line(stringResource(R.string.recap_top_songs), 28, slide.accent, delayMs = 0)
    Gap(28.dp)

    recap.topSongs.forEachIndexed { i, entry ->
        Entrance(delayMs = 300 + i * 350) {
            SongRow(entry = entry, color = slide.foreground, rank = i + 1)
        }
        Gap()
    }
}

@Composable
private fun ColumnScope.TopArtist(slide: Slide, recap: Recap) {
    val top = recap.topArtists.first()

    Line(stringResource(R.string.recap_top_artist), 22, slide.foreground, delayMs = 0)
    Gap(20.dp)
    Pop {
        Cover(url = top.thumbnailUrl ?: top.song.song.thumbnailUrl, size = 200.dp, round = true)
    }
    Gap(20.dp)
    Line(top.name, 38, slide.accent, delayMs = 700, maxLines = 2)
    Line(
        pluralStringResource(R.plurals.recap_plays, top.plays, top.plays),
        16,
        slide.foreground,
        delayMs = 900,
        bold = false
    )
    Gap(32.dp)

    recap.topArtists.drop(1).forEachIndexed { i, artist ->
        Line("${i + 2}  ${artist.name}", 18, slide.foreground, delayMs = 1_600 + i * 250, maxLines = 1)
        Gap(6.dp)
    }
}

@Composable
private fun Bars(
    values: List<Long>,
    highlight: Int,
    color: Color,
    accent: Color,
    gap: Dp
) {
    val grown = reveal(tween(durationMillis = 1_400, delayMillis = 400, easing = FastOutSlowInEasing))
    val max = values.max().coerceAtLeast(1)

    Row(
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
    ) {
        values.forEachIndexed { i, value ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight((value.toFloat() / max * grown.value).coerceAtLeast(0.02f))
                    .clip(CircleShape)
                    .background(if (i == highlight) accent else color.copy(alpha = 0.45f))
            )
        }
    }
}

@Composable
private fun ColumnScope.Hours(slide: Slide, recap: Recap) {
    val peak = recap.hours.indices.maxBy { recap.hours[it] }
    val (title, description) = when (peak) {
        in 5..10 -> R.string.recap_early_bird to R.string.recap_early_bird_description
        in 11..16 -> R.string.recap_daytime to R.string.recap_daytime_description
        in 17..21 -> R.string.recap_evening to R.string.recap_evening_description
        else -> R.string.recap_night_owl to R.string.recap_night_owl_description
    }

    Line(stringResource(R.string.recap_you_are), 22, slide.foreground, delayMs = 0)
    Line(stringResource(title), 44, slide.accent, delayMs = 500)
    Gap(36.dp)
    Bars(values = recap.hours, highlight = peak, color = slide.foreground, accent = slide.accent, gap = 3.dp)
    Gap(8.dp)
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        listOf("00:00", "06:00", "12:00", "18:00", "23:00").forEach {
            BasicText(text = it, style = recapStyle(11, slide.foreground, bold = false))
        }
    }
    Gap(28.dp)
    Line(stringResource(description, "%02d:00".format(peak)), 17, slide.foreground, delayMs = 1_800, bold = false)
}

@Composable
private fun ColumnScope.Months(slide: Slide, recap: Recap) {
    val peak = recap.months.indices.maxBy { recap.months[it].second }
    val (month, minutes) = recap.months[peak]

    Line(
        text = month.month.getDisplayName(DateTextStyle.FULL_STANDALONE, Locale.getDefault()),
        size = 48,
        color = slide.foreground,
        delayMs = 0
    )
    Line(stringResource(R.string.recap_your_month), 24, slide.foreground, delayMs = 400)
    Gap(36.dp)
    Bars(
        values = recap.months.map { it.second },
        highlight = peak,
        color = slide.foreground,
        accent = slide.accent,
        gap = 8.dp
    )
    Gap(8.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        recap.months.forEach { (entry, _) ->
            BasicText(
                text = entry.month.getDisplayName(DateTextStyle.NARROW_STANDALONE, Locale.getDefault()),
                style = recapStyle(12, slide.foreground, bold = false),
                modifier = Modifier.weight(1f)
            )
        }
    }
    Gap(28.dp)
    Line(
        stringResource(R.string.recap_month_minutes, NumberFormat.getIntegerInstance().format(minutes)),
        17,
        slide.foreground,
        delayMs = 1_600,
        bold = false
    )

    recap.biggestDay?.let { (day, dayMinutes) ->
        Gap(8.dp)
        Line(
            stringResource(
                R.string.recap_biggest_day,
                day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)),
                NumberFormat.getIntegerInstance().format(dayMinutes)
            ),
            17,
            slide.foreground,
            delayMs = 2_400,
            bold = false
        )
    }
}

@Composable
private fun ColumnScope.Age(slide: Slide, recap: Recap) {
    val age = recap.musicAge ?: return

    Line(stringResource(R.string.recap_age_before), 24, slide.foreground, delayMs = 0)
    Gap()
    Count(target = age.age.toLong(), size = 140, color = slide.accent, delayMs = 1_200)
    Gap()
    Line(stringResource(R.string.recap_age_after, age.year), 18, slide.foreground, delayMs = 3_000, bold = false)
    Gap(32.dp)
    Line(stringResource(R.string.recap_age_disclaimer), 12, slide.foreground, delayMs = 3_800, bold = false)
}

@Composable
private fun ColumnScope.Summary(
    slide: Slide,
    recap: Recap,
    onReplay: () -> Unit,
    onClose: () -> Unit
) {
    Entrance(delayMs = 0) {
        Cover(url = recap.topSongs.first().song.thumbnailUrl, size = 150.dp)
    }
    Gap(20.dp)
    Line(periodName(recap), if (recap.range.year != null) 36 else 20, slide.accent, delayMs = 200)
    Gap(24.dp)

    Entrance(delayMs = 500) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            SummaryList(
                title = stringResource(R.string.recap_songs),
                items = recap.topSongs.map { it.song.title },
                slide = slide,
                modifier = Modifier.weight(1f)
            )
            SummaryList(
                title = stringResource(R.string.recap_artists_title),
                items = recap.topArtists.map { it.name },
                slide = slide,
                modifier = Modifier.weight(1f)
            )
        }
    }
    Gap(24.dp)
    Line(
        stringResource(R.string.recap_total_minutes, NumberFormat.getIntegerInstance().format(recap.minutes)),
        22,
        slide.foreground,
        delayMs = 900
    )
    Gap(32.dp)

    Entrance(delayMs = 1_200) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill(stringResource(R.string.recap_replay), slide.foreground.copy(alpha = 0.12f), slide.foreground, onReplay)
            Pill(stringResource(R.string.recap_done), slide.accent, RecapColors.Charcoal, onClose)
        }
    }
}

@Composable
private fun SummaryList(
    title: String,
    items: List<String>,
    slide: Slide,
    modifier: Modifier = Modifier
) = Column(
    verticalArrangement = Arrangement.spacedBy(6.dp),
    modifier = modifier
) {
    val style = recapStyle(13, slide.foreground, bold = false).copy(textAlign = TextAlign.Start)

    BasicText(text = title, style = recapStyle(15, slide.accent).copy(textAlign = TextAlign.Start))

    items.forEachIndexed { i, item ->
        BasicText(
            text = "${i + 1}  $item",
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Pill(
    text: String,
    background: Color,
    foreground: Color,
    onClick: () -> Unit
) = BasicText(
    text = text,
    style = recapStyle(15, foreground),
    modifier = Modifier
        .clip(CircleShape)
        .background(background)
        .clickable(onClick = onClick)
        .padding(horizontal = 24.dp, vertical = 12.dp)
)
