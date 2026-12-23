package app.vitune.android.utils

import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.vitune.android.Database
import app.vitune.android.models.Song
import app.vitune.core.ui.utils.activityIntentBundle
import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.MusicShelfRenderer
import app.vitune.providers.innertube.models.NavigationEndpoint
import app.vitune.providers.innertube.models.bodies.BrowseBody
import app.vitune.providers.innertube.models.bodies.SearchBody
import app.vitune.providers.innertube.requests.albumPage
import app.vitune.providers.innertube.requests.artistPage
import app.vitune.providers.innertube.requests.playlistPage
import app.vitune.providers.innertube.requests.searchPage
import app.vitune.providers.innertube.utils.from
import kotlinx.coroutines.flow.first

private const val SONG_FOCUS = "vnd.android.cursor.item/audio"

sealed interface PlayRequest {
    data object Anything : PlayRequest
    data class Search(val query: String) : PlayRequest
    data class Artist(val name: String) : PlayRequest
    data class Album(val query: String) : PlayRequest
    data class Playlist(val name: String) : PlayRequest
    data class Genre(val name: String) : PlayRequest

    companion object {
        fun from(query: String?, extras: Bundle?): PlayRequest {
            val hints = extras?.activityIntentBundle
            val artist = hints?.artist?.takeIf { it.isNotBlank() }

            @Suppress("DEPRECATION")
            val focused = when (hints?.mediaFocus) {
                MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE -> artist?.let(::Artist)

                MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE ->
                    joinHints(hints.album, artist).takeIf { !hints.album.isNullOrBlank() }?.let(::Album)

                MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE ->
                    (hints.playlist ?: hints.title)?.takeIf { it.isNotBlank() }?.let(::Playlist)

                MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE ->
                    hints.genre?.takeIf { it.isNotBlank() }?.let(::Genre)

                SONG_FOCUS ->
                    joinHints(hints.title, artist, hints.album).takeIf { it.isNotBlank() }?.let(::Search)

                else -> null
            }

            return focused ?: query?.takeIf { it.isNotBlank() }?.let(::Search) ?: Anything
        }

        private fun joinHints(vararg hints: String?) =
            hints.filterNot { it.isNullOrBlank() }.joinToString(separator = " ")
    }
}

sealed interface PlayTarget {
    data class Radio(val endpoint: NavigationEndpoint.Endpoint.Watch) : PlayTarget
    data class Queue(val items: List<MediaItem>) : PlayTarget
}

suspend fun PlayRequest.resolve(): PlayTarget? = when (this) {
    PlayRequest.Anything -> null
    is PlayRequest.Search -> songRadio(query)
    is PlayRequest.Artist -> artistRadio(name) ?: songRadio(name)
    is PlayRequest.Album -> albumQueue(query) ?: songRadio(query)
    is PlayRequest.Playlist -> localPlaylistQueue(name) ?: onlinePlaylistQueue(name) ?: songRadio(name)
    is PlayRequest.Genre -> onlinePlaylistQueue(name) ?: songRadio(name)
}

private suspend fun <T : Innertube.Item> firstResult(
    query: String,
    filter: Innertube.SearchFilter,
    mapper: (MusicShelfRenderer.Content) -> T?
) = Innertube.searchPage(
    body = SearchBody(query = query, params = filter.value),
    fromMusicShelfRendererContent = mapper
)?.getOrNull()?.items?.firstOrNull()

private suspend fun songRadio(query: String) =
    firstResult(query, Innertube.SearchFilter.Song, Innertube.SongItem.Companion::from)
        ?.info
        ?.endpoint
        ?.let(PlayTarget::Radio)

private suspend fun artistRadio(name: String) =
    firstResult(name, Innertube.SearchFilter.Artist, Innertube.ArtistItem.Companion::from)
        ?.info
        ?.endpoint
        ?.browseId
        ?.let { Innertube.artistPage(BrowseBody(browseId = it))?.getOrNull() }
        ?.let { it.shuffleEndpoint ?: it.radioEndpoint }
        ?.let(PlayTarget::Radio)

private suspend fun albumQueue(query: String) =
    firstResult(query, Innertube.SearchFilter.Album, Innertube.AlbumItem.Companion::from)
        ?.info
        ?.endpoint
        ?.browseId
        ?.let { Innertube.albumPage(BrowseBody(browseId = it))?.getOrNull() }
        ?.toQueue()

private suspend fun onlinePlaylistQueue(name: String) = firstResult(
    query = name,
    filter = Innertube.SearchFilter.CommunityPlaylist,
    mapper = Innertube.PlaylistItem.Companion::from
)
    ?.info
    ?.endpoint
    ?.browseId
    ?.let { Innertube.playlistPage(BrowseBody(browseId = it))?.getOrNull() }
    ?.toQueue()

private suspend fun localPlaylistQueue(name: String) = Database
    .playlistPreviewsByDateAddedDesc()
    .first()
    .firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
    ?.let { Database.playlistSongs(it.id).first() }
    ?.map(Song::asMediaItem)
    ?.toQueue()

@OptIn(UnstableApi::class)
private suspend fun Innertube.PlaylistOrAlbumPage.toQueue() = songsPage
    ?.items
    ?.map(Innertube.SongItem::asMediaItem)
    ?.toQueue()

private suspend fun List<MediaItem>.toQueue() = Database
    .filterBlacklistedSongs(this)
    .takeIf { it.isNotEmpty() }
    ?.let(PlayTarget::Queue)
