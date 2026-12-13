package com.example.model

import android.net.Uri

enum class LibraryTab {
    SONGS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FOLDERS
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class AudioTrack(
    val id: String,
    val contentUri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long = -1L,
    val durationMs: Long = 0L,
    val filePath: String = "",
    val folderPath: String = "",
    val folderName: String = "Música",
    val storageLabel: String = "Almacenamiento interno",
    val isExternalSd: Boolean = false,
    val artworkUri: Uri? = null,
    val customArtworkPath: String? = null,
    val formatLabel: String = "MP3",
    val mimeType: String = "audio/mpeg",
    val bitrateKbps: Int = 0,
    val customLrcUri: String? = null,
    val dateAddedSec: Long = 0L
) {
    val effectiveArtworkModel: Any?
        get() = customArtworkPath?.let { java.io.File(it) }?.takeIf { it.exists() } ?: artworkUri
}

data class AlbumGroup(
    val id: String,
    val name: String,
    val artist: String,
    val artworkModel: Any?,
    val tracks: List<AudioTrack>
)

data class ArtistGroup(
    val name: String,
    val albumCount: Int,
    val artworkModel: Any?,
    val tracks: List<AudioTrack>
)

data class FolderGroup(
    val path: String,
    val name: String,
    val storageLabel: String,
    val isExternalSd: Boolean,
    val tracks: List<AudioTrack>
)

data class PlaylistModel(
    val id: Long,
    val name: String,
    val trackIds: List<String>,
    val createdAt: Long
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class SleepTimerState(
    val isActive: Boolean = false,
    val stopAfterCurrentTrack: Boolean = false,
    val remainingMs: Long = 0L
)
