package app.vitune.android.models

import androidx.compose.runtime.Immutable
import androidx.room.Embedded

@Immutable
data class RecapSong(
    @Embedded val song: Song,
    val plays: Int,
    val playTime: Long
)

data class RecapBucket(
    val bucket: String,
    val playTime: Long
)

data class RecapArtist(
    val songId: String,
    val name: String?,
    val thumbnailUrl: String?
)

data class RecapAlbum(
    val songId: String,
    val albumId: String,
    val year: String?
)
