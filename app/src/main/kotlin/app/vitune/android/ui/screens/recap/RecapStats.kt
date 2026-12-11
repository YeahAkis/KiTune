package app.vitune.android.ui.screens.recap

import androidx.compose.runtime.Immutable
import app.vitune.android.Database
import app.vitune.android.models.RecapSong
import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.bodies.BrowseBody
import app.vitune.providers.innertube.requests.albumPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private const val MINIMUM_PLAYS = 10
private const val AGE_SAMPLE_SIZE = 40
private const val AGE_MINIMUM_SONGS = 5
private const val AGE_TIMEOUT_MS = 8_000L
private const val AGE_PARALLEL_REQUESTS = 4
private const val FORMATIVE_AGE = 18

@Immutable
data class RecapRange(
    val from: LocalDate,
    val to: LocalDate
) {
    val year: Int?
        get() = from.year.takeIf {
            from == LocalDate.of(from.year, 1, 1) &&
                (to == LocalDate.of(from.year, 12, 31) || (to == LocalDate.now() && to.year == from.year))
        }

    val startMillis get() = from.startMillis()
    val endMillis get() = to.plusDays(1).startMillis()

    private fun LocalDate.startMillis() = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        fun ofYear(year: Int) = RecapRange(
            from = LocalDate.of(year, 1, 1),
            to = minOf(LocalDate.of(year, 12, 31), LocalDate.now())
        )
    }
}

@Immutable
data class TopArtist(
    val name: String,
    val plays: Int,
    val song: RecapSong,
    val thumbnailUrl: String?
)

@Immutable
data class MusicAge(
    val age: Int,
    val year: Int
)

@Immutable
data class Recap(
    val range: RecapRange,
    val minutes: Long,
    val songCount: Int,
    val artistCount: Int,
    val topSongs: List<RecapSong>,
    val topArtists: List<TopArtist>,
    val guesses: List<RecapSong>,
    val hours: List<Long>,
    val months: List<Pair<YearMonth, Long>>,
    val biggestDay: Pair<LocalDate, Long>?,
    val musicAge: MusicAge?
)

suspend fun loadRecap(range: RecapRange): Recap? = withContext(Dispatchers.IO) {
    val start = range.startMillis
    val end = range.endMillis
    val songs = Database.recapSongs(start, end)
    if (songs.sumOf { it.plays } < MINIMUM_PLAYS) return@withContext null

    val knownArtists = Database.recapArtists(start, end).groupBy { it.songId }
    val artists = songs
        .flatMap { entry ->
            val known = knownArtists[entry.song.id]
                ?.mapNotNull { artist -> artist.name?.let { it to artist.thumbnailUrl } }
                .orEmpty()

            known
                .ifEmpty { entry.song.artistsText.splitArtists().map { it to null } }
                .map { (name, thumbnail) -> Triple(name, thumbnail, entry) }
        }
        .groupBy { it.first }
        .map { (name, entries) ->
            TopArtist(
                name = name,
                plays = entries.sumOf { it.third.plays },
                song = entries.maxBy { it.third.plays }.third,
                thumbnailUrl = entries.firstNotNullOfOrNull { it.second }
            )
        }
        .sortedByDescending { it.plays }

    val hours = Database.recapBuckets("%H", start, end).associate { it.bucket.toInt() to it.playTime }

    Recap(
        range = range,
        minutes = hours.values.sum() / 60_000,
        songCount = songs.size,
        artistCount = artists.size,
        topSongs = songs.take(5),
        topArtists = artists.take(5),
        guesses = if (songs.size < 3) emptyList()
        else (songs.take(1) + songs.drop(1).take(8).shuffled().take(2)).shuffled(),
        hours = List(24) { hours[it] ?: 0L },
        months = Database
            .recapBuckets("%Y-%m", start, end)
            .map { YearMonth.parse(it.bucket) to it.playTime / 60_000 },
        biggestDay = Database
            .recapBuckets("%Y-%m-%d", start, end)
            .maxByOrNull { it.playTime }
            ?.let { LocalDate.parse(it.bucket) to it.playTime / 60_000 },
        musicAge = guessMusicAge(songs.take(AGE_SAMPLE_SIZE), range.to.year)
    )
}

private fun String?.splitArtists(): List<String> {
    val text = this?.trim().orEmpty()
    if (text.isEmpty()) return emptyList()
    return if (", " in text) text.split(", ", " & ").filter { it.isNotBlank() } else listOf(text)
}

private suspend fun guessMusicAge(songs: List<RecapSong>, recapYear: Int): MusicAge? {
    val albums = Database.recapAlbums(songs.map { it.song.id }).associateBy { it.songId }
    val years = mutableMapOf<String, Int>()

    albums.values.forEach { album ->
        album.year?.toIntOrNull()?.let { years[album.albumId] = it }
    }

    withTimeoutOrNull(AGE_TIMEOUT_MS) {
        coroutineScope {
            val limit = Semaphore(AGE_PARALLEL_REQUESTS)

            albums.values
                .map { it.albumId }
                .distinct()
                .filterNot { it in years }
                .map { albumId ->
                    async {
                        limit.withPermit {
                            val year = Innertube
                                .albumPage(BrowseBody(browseId = albumId))
                                ?.getOrNull()
                                ?.year
                                ?.toIntOrNull()
                                ?: return@withPermit

                            synchronized(years) { years[albumId] = year }
                            Database.updateAlbumYear(albumId, year.toString())
                        }
                    }
                }
                .awaitAll()
        }
    }

    val weighted = synchronized(years) {
        songs
            .mapNotNull { entry ->
                val year = albums[entry.song.id]?.albumId?.let(years::get) ?: return@mapNotNull null
                year to entry.plays
            }
    }
    if (weighted.size < AGE_MINIMUM_SONGS) return null

    val sorted = weighted.sortedBy { it.first }
    var remaining = sorted.sumOf { it.second } / 2
    val median = sorted.first {
        remaining -= it.second
        remaining < 0
    }.first

    return MusicAge(
        age = recapYear - median + FORMATIVE_AGE,
        year = median
    )
}
