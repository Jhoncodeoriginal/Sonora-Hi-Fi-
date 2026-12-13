package com.example.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.data.db.ImportedTrackEntity
import com.example.data.db.SonoraDao
import com.example.data.db.TrackMetadataOverrideEntity
import com.example.model.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class LocalMusicRepository(
    private val context: Context,
    private val dao: SonoraDao
) {
    private val supportedExtensions = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "oga", "alac", "wma", "opus"
    )

    suspend fun scanDeviceMediaStore(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<AudioTrack>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.VOLUME_NAME)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.BITRATE)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 5000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        runCatching {
            context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val displayNameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
                } else -1
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                } else -1

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val displayName = cursor.getString(displayNameCol).orEmpty()
                    val mimeType = cursor.getString(mimeCol).orEmpty()
                    val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext.isNotEmpty() && ext !in supportedExtensions && !mimeType.startsWith("audio/")) {
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId
                    )
                    val albumId = cursor.getLong(albumIdCol)
                    val artworkUri = if (albumId > 0) {
                        ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            albumId
                        )
                    } else null

                    val filePath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val volumeName = if (volumeCol >= 0) cursor.getString(volumeCol).orEmpty() else ""

                    val isExternalSd = detectExternalSd(volumeName, filePath)
                    val storageLabel = if (isExternalSd) "Tarjeta SD" else "Almacenamiento interno"

                    val folderPath = when {
                        filePath.isNotBlank() -> File(filePath).parent ?: "/storage"
                        relPath.isNotBlank() -> relPath.trimEnd('/')
                        else -> "Música"
                    }
                    val folderName = folderPath.substringAfterLast('/').ifBlank { storageLabel }

                    val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.').ifBlank { "Pista desconocida" }
                    val rawArtist = cursor.getString(artistCol)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Artista desconocido"
                    val rawAlbum = cursor.getString(albumCol)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: folderName

                    val bitrateBps = if (bitrateCol >= 0) cursor.getInt(bitrateCol) else 0

                    tracks.add(
                        AudioTrack(
                            id = "ms_$mediaId",
                            contentUri = contentUri,
                            title = rawTitle,
                            artist = rawArtist,
                            album = rawAlbum,
                            albumId = albumId,
                            durationMs = cursor.getLong(durationCol).coerceAtLeast(0L),
                            filePath = filePath,
                            folderPath = folderPath,
                            folderName = folderName,
                            storageLabel = storageLabel,
                            isExternalSd = isExternalSd,
                            artworkUri = artworkUri,
                            formatLabel = resolveFormatLabel(ext, mimeType),
                            mimeType = mimeType.ifBlank { "audio/*" },
                            bitrateKbps = if (bitrateBps > 0) bitrateBps / 1000 else 0,
                            dateAddedSec = cursor.getLong(dateAddedCol)
                        )
                    )
                }
            }
        }
        tracks
    }

    suspend fun importAudioDocuments(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val entities = mutableListOf<ImportedTrackEntity>()
        for (uri in uris) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val doc = DocumentFile.fromSingleUri(context, uri)
            val entity = buildImportedEntity(
                uri = uri,
                fileName = doc?.name ?: uri.lastPathSegment ?: "Audio",
                folderPath = "Importados",
                folderName = "Importados",
                isExternalSd = uri.toString().contains("primary", ignoreCase = true).not()
            )
            if (entity != null) entities.add(entity)
        }
        if (entities.isNotEmpty()) {
            dao.upsertImportedTracks(entities)
        }
        entities.size
    }

    suspend fun importSafFolderTree(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext 0
        val rootName = rootDoc.name ?: "Carpeta externa"
        val isSd = !treeUri.toString().contains("primary", ignoreCase = true)
        val collected = mutableListOf<ImportedTrackEntity>()

        fun traverse(dir: DocumentFile, currentPath: String, currentFolderName: String, depth: Int) {
            if (depth > 4) return
            dir.listFiles().forEach { child ->
                if (child.isDirectory) {
                    val subName = child.name ?: "Subcarpeta"
                    traverse(child, "$currentPath/$subName", subName, depth + 1)
                } else if (child.isFile) {
                    val name = child.name.orEmpty()
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val mime = child.type.orEmpty()
                    if (ext in supportedExtensions || mime.startsWith("audio/")) {
                        buildImportedEntity(
                            uri = child.uri,
                            fileName = name,
                            folderPath = currentPath,
                            folderName = currentFolderName,
                            isExternalSd = isSd
                        )?.let { collected.add(it) }
                    }
                }
            }
        }

        traverse(rootDoc, rootName, rootName, 0)
        if (collected.isNotEmpty()) {
            dao.upsertImportedTracks(collected)
        }
        collected.size
    }

    private fun buildImportedEntity(
        uri: Uri,
        fileName: String,
        folderPath: String,
        folderName: String,
        isExternalSd: Boolean
    ): ImportedTrackEntity? {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        var title = fileName.substringBeforeLast('.').ifBlank { fileName }
        var artist = "Artista desconocido"
        var album = folderName
        var durationMs = 0L
        var bitrateKbps = 0
        var mimeType = context.contentResolver.getType(uri) ?: "audio/*"

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { durationMs = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()?.let { bitrateKbps = it / 1000 }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?.takeIf { it.isNotBlank() }?.let { mimeType = it }
        }
        runCatching { retriever.release() }

        return ImportedTrackEntity(
            id = "saf_${uri.toString().hashCode().toUInt()}",
            uriString = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            folderPath = folderPath,
            folderName = folderName,
            storageLabel = if (isExternalSd) "Tarjeta SD / SAF" else "Almacenamiento interno",
            isExternalSd = isExternalSd,
            formatLabel = resolveFormatLabel(ext, mimeType),
            mimeType = mimeType,
            bitrateKbps = bitrateKbps
        )
    }

    suspend fun copyImageToInternalStorage(sourceUri: Uri, subDir: String, filePrefix: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetDir = File(context.filesDir, subDir).apply { mkdirs() }
                val targetFile = File(targetDir, "${filePrefix}_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@runCatching null
                targetFile.absolutePath
            }.getOrNull()
        }

    suspend fun saveTrackTagEdit(
        track: AudioTrack,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        newCoverUri: Uri?,
        resetCover: Boolean
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getMetadataOverride(track.id)
        val savedCoverPath = when {
            resetCover -> null
            newCoverUri != null -> copyImageToInternalStorage(newCoverUri, "covers", "cover_${track.id}")
            else -> existing?.customArtworkPath
        }

        dao.upsertMetadataOverride(
            TrackMetadataOverrideEntity(
                trackId = track.id,
                title = newTitle.trim().ifBlank { track.title },
                artist = newArtist.trim().ifBlank { track.artist },
                album = newAlbum.trim().ifBlank { track.album },
                customArtworkPath = savedCoverPath,
                customLrcUri = existing?.customLrcUri
            )
        )

        // Best-effort MediaStore update for owned entries on Android
        if (track.id.startsWith("ms_")) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.TITLE, newTitle.trim())
                    put(MediaStore.Audio.Media.ARTIST, newArtist.trim())
                    put(MediaStore.Audio.Media.ALBUM, newAlbum.trim())
                }
                context.contentResolver.update(track.contentUri, values, null, null)
            }
        }
    }

    suspend fun saveTrackLrcUri(trackId: String, lrcUri: Uri) = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                lrcUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val existing = dao.getMetadataOverride(trackId)
        dao.upsertMetadataOverride(
            TrackMetadataOverrideEntity(
                trackId = trackId,
                title = existing?.title,
                artist = existing?.artist,
                album = existing?.album,
                customArtworkPath = existing?.customArtworkPath,
                customLrcUri = lrcUri.toString()
            )
        )
    }

    fun applyOverrides(
        rawTracks: List<AudioTrack>,
        imported: List<ImportedTrackEntity>,
        overrides: List<TrackMetadataOverrideEntity>
    ): List<AudioTrack> {
        val overrideMap = overrides.associateBy { it.trackId }
        val importedTracks = imported.map { e ->
            AudioTrack(
                id = e.id,
                contentUri = Uri.parse(e.uriString),
                title = e.title,
                artist = e.artist,
                album = e.album,
                durationMs = e.durationMs,
                folderPath = e.folderPath,
                folderName = e.folderName,
                storageLabel = e.storageLabel,
                isExternalSd = e.isExternalSd,
                formatLabel = e.formatLabel,
                mimeType = e.mimeType,
                bitrateKbps = e.bitrateKbps,
                dateAddedSec = e.addedAt / 1000L
            )
        }

        val combined = LinkedHashMap<String, AudioTrack>()
        rawTracks.forEach { combined[it.id] = it }
        importedTracks.forEach { combined[it.id] = it }

        return combined.values.map { track ->
            val ov = overrideMap[track.id]
            if (ov == null) track else track.copy(
                title = ov.title ?: track.title,
                artist = ov.artist ?: track.artist,
                album = ov.album ?: track.album,
                customArtworkPath = ov.customArtworkPath,
                customLrcUri = ov.customLrcUri
            )
        }.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    private fun detectExternalSd(volumeName: String, filePath: String): Boolean {
        if (volumeName.isNotBlank() && volumeName != MediaStore.VOLUME_EXTERNAL_PRIMARY) {
            return true
        }
        return filePath.startsWith("/storage/") &&
            !filePath.startsWith("/storage/emulated") &&
            !filePath.startsWith("/storage/self")
    }

    private fun resolveFormatLabel(ext: String, mimeType: String): String {
        return when {
            ext == "flac" || mimeType.contains("flac", true) -> "FLAC"
            ext == "wav" || mimeType.contains("wav", true) -> "WAV"
            ext == "opus" || mimeType.contains("opus", true) -> "OPUS"
            ext == "alac" || mimeType.contains("alac", true) -> "ALAC"
            ext == "wma" || mimeType.contains("wma", true) -> "WMA"
            ext == "ogg" || ext == "oga" || mimeType.contains("ogg", true) -> "OGG"
            ext == "aac" || ext == "m4a" || mimeType.contains("mp4", true) || mimeType.contains("aac", true) -> "AAC"
            ext == "mp3" || mimeType.contains("mpeg", true) -> "MP3"
            ext.isNotBlank() -> ext.uppercase(Locale.ROOT)
            else -> "AUDIO"
        }
    }
}
