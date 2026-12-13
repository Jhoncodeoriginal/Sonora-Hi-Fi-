package com.example.viewmodel

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import com.example.data.LocalMusicRepository
import com.example.data.LrcParser
import com.example.data.PreferencesRepository
import com.example.data.db.CustomEqPresetEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.PlaylistTrackEntity
import com.example.data.db.SonoraDatabase
import com.example.model.AlbumGroup
import com.example.model.AppThemeMode
import com.example.model.AppearanceSettings
import com.example.model.ArtistGroup
import com.example.model.AudioDspSettings
import com.example.model.AudioTrack
import com.example.model.EqConstants
import com.example.model.EqPreset
import com.example.model.FolderGroup
import com.example.model.LibraryTab
import com.example.model.LyricLine
import com.example.model.PlaylistModel
import com.example.model.RepeatMode
import com.example.model.SleepTimerState
import com.example.player.PlaybackService
import com.example.player.PlaybackServiceBridge
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class DynamicPaletteColors(
    val dominant: Color = Color(0xFFF59E0B),
    val darkMuted: Color = Color(0xFF14110E),
    val surfaceTint: Color = Color(0xFF221B14)
)

data class PlaybackUiState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val lyrics: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1
)

sealed interface ActiveOverlay {
    data object None : ActiveOverlay
    data object NowPlaying : ActiveOverlay
    data object Equalizer : ActiveOverlay
    data object Appearance : ActiveOverlay
}

sealed interface LibraryDetail {
    data object None : LibraryDetail
    data class Album(val albumId: String) : LibraryDetail
    data class Artist(val artistName: String) : LibraryDetail
    data class Playlist(val playlistId: Long) : LibraryDetail
    data class Folder(val folderPath: String) : LibraryDetail
}

class SonoraViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val db = SonoraDatabase.getInstance(appContext)
    private val dao = db.sonoraDao()
    private val prefsRepo = PreferencesRepository(appContext)
    private val musicRepo = LocalMusicRepository(appContext, dao)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private val _mediaStoreTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _hasAudioPermission = MutableStateFlow(false)
    val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTab = MutableStateFlow(LibraryTab.SONGS)
    val selectedTab: StateFlow<LibraryTab> = _selectedTab.asStateFlow()

    private val _activeOverlay = MutableStateFlow<ActiveOverlay>(ActiveOverlay.None)
    val activeOverlay: StateFlow<ActiveOverlay> = _activeOverlay.asStateFlow()

    private val _libraryDetail = MutableStateFlow<LibraryDetail>(LibraryDetail.None)
    val libraryDetail: StateFlow<LibraryDetail> = _libraryDetail.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _dynamicColors = MutableStateFlow(DynamicPaletteColors())
    val dynamicColors: StateFlow<DynamicPaletteColors> = _dynamicColors.asStateFlow()

    private var sleepTimerJob: Job? = null
    private var positionTickerJob: Job? = null

    val appearanceSettings: StateFlow<AppearanceSettings> = prefsRepo.appearanceSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppearanceSettings())

    val dspSettings: StateFlow<AudioDspSettings> = prefsRepo.dspSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AudioDspSettings())

    val allTracks: StateFlow<List<AudioTrack>> = combine(
        _mediaStoreTracks,
        dao.observeImportedTracks(),
        dao.observeMetadataOverrides()
    ) { msTracks, imported, overrides ->
        musicRepo.applyOverrides(msTracks, imported, overrides)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredTracks: StateFlow<List<AudioTrack>> = combine(allTracks, _searchQuery) { tracks, q ->
        val query = q.trim()
        if (query.isEmpty()) tracks
        else tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true) ||
                it.album.contains(query, ignoreCase = true) ||
                it.folderName.contains(query, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<AlbumGroup>> = filteredTracks.combine(_searchQuery) { tracks, _ ->
        tracks.groupBy { "${it.album}__${it.artist}" }
            .map { (key, list) ->
                AlbumGroup(
                    id = key,
                    name = list.first().album,
                    artist = list.first().artist,
                    artworkModel = list.firstNotNullOfOrNull { it.effectiveArtworkModel },
                    tracks = list
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val artists: StateFlow<List<ArtistGroup>> = filteredTracks.combine(_searchQuery) { tracks, _ ->
        tracks.groupBy { it.artist }
            .map { (artistName, list) ->
                ArtistGroup(
                    name = artistName,
                    albumCount = list.map { it.album }.distinct().size,
                    artworkModel = list.firstNotNullOfOrNull { it.effectiveArtworkModel },
                    tracks = list
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<FolderGroup>> = filteredTracks.combine(_searchQuery) { tracks, _ ->
        tracks.groupBy { it.folderPath }
            .map { (path, list) ->
                val first = list.first()
                FolderGroup(
                    path = path,
                    name = first.folderName,
                    storageLabel = first.storageLabel,
                    isExternalSd = first.isExternalSd,
                    tracks = list
                )
            }
            .sortedWith(compareBy<FolderGroup> { it.isExternalSd }.thenBy { it.name.lowercase() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistModel>> = combine(
        dao.observePlaylists(),
        dao.observeAllPlaylistTracks()
    ) { lists, entries ->
        val byPlaylist = entries.groupBy { it.playlistId }
        lists.map { p ->
            PlaylistModel(
                id = p.id,
                name = p.name,
                trackIds = byPlaylist[p.id]?.map { it.trackId } ?: emptyList(),
                createdAt = p.createdAt
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allEqPresets: StateFlow<List<EqPreset>> = dao.observeCustomEqPresets()
        .combine(dspSettings) { customs, _ ->
            val customModels = customs.map { c ->
                val bands = c.bandsCsv.split(",").mapNotNull { it.trim().toFloatOrNull() }
                    .let { if (it.size == 10) it else List(10) { 0f } }
                EqPreset(id = c.id, name = c.name, bandsDb = bands, isCustom = true)
            }
            EqConstants.BUILT_IN_PRESETS + customModels
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EqConstants.BUILT_IN_PRESETS)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
            if (isPlaying) startPositionTicker() else stopPositionTicker()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Check "stop after current track" sleep timer
            if (_sleepTimer.value.isActive && _sleepTimer.value.stopAfterCurrentTrack &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            ) {
                mediaController?.pause()
                cancelSleepTimer()
                showMessage("Temporizador: reproducción pausada al finalizar la pista")
            }
            syncCurrentTrackFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED &&
                _sleepTimer.value.isActive && _sleepTimer.value.stopAfterCurrentTrack
            ) {
                cancelSleepTimer()
            }
            syncDurationAndPosition()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _playbackState.value = _playbackState.value.copy(shuffleEnabled = shuffleModeEnabled)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            }
            _playbackState.value = _playbackState.value.copy(repeatMode = mapped)
        }
    }

    init {
        connectToPlaybackService()
        viewModelScope.launch {
            dspSettings.collect { settings ->
                PlaybackServiceBridge.updateDspSettings(settings)
            }
        }
        // Keep current track metadata fresh when ID3 tags or artwork are edited
        viewModelScope.launch {
            allTracks.collect { updatedTracks ->
                val activeId = _playbackState.value.currentTrack?.id ?: return@collect
                val refreshed = updatedTracks.firstOrNull { it.id == activeId } ?: return@collect
                if (refreshed != _playbackState.value.currentTrack) {
                    _playbackState.value = _playbackState.value.copy(currentTrack = refreshed)
                    loadLyricsFor(refreshed)
                    extractDynamicPaletteFor(refreshed)
                }
            }
        }
    }

    private fun connectToPlaybackService() {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    syncCurrentTrackFromController()
                    syncDurationAndPosition()
                    if (controller.isPlaying) startPositionTicker()
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    fun onPermissionResult(granted: Boolean) {
        _hasAudioPermission.value = granted
        if (granted) {
            rescanLibrary()
        }
    }

    fun rescanLibrary() {
        viewModelScope.launch {
            _isScanning.value = true
            val found = musicRepo.scanDeviceMediaStore()
            _mediaStoreTracks.value = found
            _isScanning.value = false
        }
    }

    fun importAudioFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = musicRepo.importAudioDocuments(uris)
            if (count > 0) {
                showMessage("Se importaron $count pistas locales")
            }
        }
    }

    fun importSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            val count = musicRepo.importSafFolderTree(treeUri)
            _isScanning.value = false
            showMessage(
                if (count > 0) "Carpeta añadida: $count pistas encontradas"
                else "No se encontraron archivos de audio compatibles en esa carpeta"
            )
        }
    }

    fun playTrackList(tracks: List<AudioTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(tracks.indices)
        val controller = mediaController ?: return

        PlaybackServiceBridge.cancelCrossfade()
        val mediaItems = tracks.map { it.toMediaItem() }
        controller.setMediaItems(mediaItems, safeIndex, 0L)
        controller.prepare()
        controller.play()

        val selected = tracks[safeIndex]
        _playbackState.value = _playbackState.value.copy(
            currentTrack = selected,
            queue = tracks,
            isPlaying = true,
            positionMs = 0L,
            durationMs = selected.durationMs
        )
        loadLyricsFor(selected)
        extractDynamicPaletteFor(selected)
        startPositionTicker()
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.mediaItemCount == 0 && allTracks.value.isNotEmpty()) {
                playTrackList(allTracks.value, 0)
            } else {
                controller.play()
            }
        }
    }

    fun skipNext() {
        PlaybackServiceBridge.cancelCrossfade()
        mediaController?.let {
            if (it.hasNextMediaItem()) it.seekToNextMediaItem() else it.seekTo(0, 0L)
        }
    }

    fun skipPrevious() {
        PlaybackServiceBridge.cancelCrossfade()
        mediaController?.let {
            if (it.currentPosition > 3000L) {
                it.seekTo(0L)
            } else if (it.hasPreviousMediaItem()) {
                it.seekToPreviousMediaItem()
            } else {
                it.seekTo(0L)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        val lyrics = _playbackState.value.lyrics
        _playbackState.value = _playbackState.value.copy(
            positionMs = clamped,
            activeLyricIndex = LrcParser.findActiveLineIndex(lyrics, clamped)
        )
    }

    fun toggleShuffle() {
        mediaController?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeatMode() {
        mediaController?.let { controller ->
            controller.repeatMode = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    // Navigation helpers
    fun selectTab(tab: LibraryTab) {
        _selectedTab.value = tab
        _libraryDetail.value = LibraryDetail.None
    }

    fun openOverlay(overlay: ActiveOverlay) {
        _activeOverlay.value = overlay
    }

    fun closeOverlay() {
        _activeOverlay.value = ActiveOverlay.None
    }

    fun openDetail(detail: LibraryDetail) {
        _libraryDetail.value = detail
    }

    fun closeDetail() {
        _libraryDetail.value = LibraryDetail.None
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private fun showMessage(msg: String) {
        _statusMessage.value = msg
    }

    // Appearance controls
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            prefsRepo.updateAppearance { it.copy(themeMode = mode) }
        }
    }

    fun setCustomBackgroundImage(uri: Uri) {
        viewModelScope.launch {
            val savedPath = musicRepo.copyImageToInternalStorage(uri, "backgrounds", "bg")
            if (savedPath != null) {
                prefsRepo.updateAppearance { it.copy(customBackgroundPath = savedPath) }
                showMessage("Imagen de fondo actualizada")
            }
        }
    }

    fun clearCustomBackgroundImage() {
        viewModelScope.launch {
            prefsRepo.updateAppearance { it.copy(customBackgroundPath = null) }
        }
    }

    fun setBackgroundOpacity(opacity: Float) {
        viewModelScope.launch {
            prefsRepo.updateAppearance { it.copy(backgroundOpacity = opacity) }
        }
    }

    fun setBackgroundBlur(blurDp: Float) {
        viewModelScope.launch {
            prefsRepo.updateAppearance { it.copy(backgroundBlurDp = blurDp) }
        }
    }

    // Equalizer & Audio DSP controls
    fun setEqualizerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateDspSettings { it.copy(equalizerEnabled = enabled) }
        }
    }

    fun selectEqPreset(preset: EqPreset) {
        viewModelScope.launch {
            prefsRepo.updateDspSettings {
                it.copy(
                    equalizerEnabled = true,
                    selectedPresetId = preset.id,
                    bandLevelsDb = preset.bandsDb
                )
            }
        }
    }

    fun setEqBandLevel(bandIndex: Int, levelDb: Float) {
        if (bandIndex !in 0..9) return
        viewModelScope.launch {
            prefsRepo.updateDspSettings { current ->
                val updatedBands = current.bandLevelsDb.toMutableList()
                updatedBands[bandIndex] = levelDb.coerceIn(-12f, 12f)
                current.copy(
                    equalizerEnabled = true,
                    selectedPresetId = "custom_unsaved",
                    bandLevelsDb = updatedBands
                )
            }
        }
    }

    fun saveCustomEqPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = "custom_${System.currentTimeMillis()}"
            val bands = dspSettings.value.bandLevelsDb
            dao.upsertEqPreset(
                CustomEqPresetEntity(
                    id = id,
                    name = trimmed,
                    bandsCsv = bands.joinToString(",")
                )
            )
            prefsRepo.updateDspSettings { it.copy(selectedPresetId = id) }
            showMessage("Perfil \"$trimmed\" guardado")
        }
    }

    fun deleteCustomEqPreset(presetId: String) {
        viewModelScope.launch {
            dao.deleteEqPreset(presetId)
            if (dspSettings.value.selectedPresetId == presetId) {
                prefsRepo.updateDspSettings { it.copy(selectedPresetId = "flat") }
            }
        }
    }

    fun setBassBoost(strength: Int) {
        viewModelScope.launch {
            prefsRepo.updateDspSettings { it.copy(bassBoostStrength = strength.coerceIn(0, 1000)) }
        }
    }

    fun setVirtualizer(strength: Int) {
        viewModelScope.launch {
            prefsRepo.updateDspSettings { it.copy(virtualizerStrength = strength.coerceIn(0, 1000)) }
        }
    }

    fun setChannelBalance(balance: Float) {
        viewModelScope.launch {
            val snapped = if (kotlin.math.abs(balance) < 0.04f) 0f else balance.coerceIn(-1f, 1f)
            prefsRepo.updateDspSettings { it.copy(channelBalance = snapped) }
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch {
            prefsRepo.updateDspSettings { it.copy(crossfadeSeconds = seconds.coerceIn(0, 12)) }
        }
    }

    // Sleep Timer
    fun startSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val totalMs = minutes * 60_000L
        _sleepTimer.value = SleepTimerState(
            isActive = true,
            stopAfterCurrentTrack = false,
            remainingMs = totalMs
        )
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalMs
            while (isActive && remaining > 0L) {
                delay(1000L)
                remaining = (remaining - 1000L).coerceAtLeast(0L)
                _sleepTimer.value = _sleepTimer.value.copy(remainingMs = remaining)
            }
            if (isActive) {
                mediaController?.pause()
                _sleepTimer.value = SleepTimerState()
                showMessage("Temporizador finalizado: reproducción pausada")
            }
        }
    }

    fun startSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        _sleepTimer.value = SleepTimerState(
            isActive = true,
            stopAfterCurrentTrack = true,
            remainingMs = 0L
        )
        showMessage("La música se detendrá al terminar esta canción")
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimer.value = SleepTimerState()
    }

    // Playlists CRUD
    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            dao.insertPlaylist(PlaylistEntity(name = trimmed))
            showMessage("Lista \"$trimmed\" creada")
        }
    }

    fun createPlaylistAndAddTrack(name: String, trackId: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newId = dao.insertPlaylist(PlaylistEntity(name = trimmed))
            dao.addTrackToPlaylist(PlaylistTrackEntity(playlistId = newId, trackId = trackId))
            showMessage("Pista añadida a \"$trimmed\"")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            dao.deleteTracksForPlaylist(playlistId)
            dao.deletePlaylist(playlistId)
            if (_libraryDetail.value is LibraryDetail.Playlist) {
                _libraryDetail.value = LibraryDetail.None
            }
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.addTrackToPlaylist(PlaylistTrackEntity(playlistId = playlistId, trackId = trackId))
            showMessage("Pista añadida a la lista")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    // ID3 Tag & Cover Editor + Manual .lrc loader
    fun saveTrackMetadata(
        track: AudioTrack,
        title: String,
        artist: String,
        album: String,
        newCoverUri: Uri?,
        resetCover: Boolean
    ) {
        viewModelScope.launch {
            musicRepo.saveTrackTagEdit(track, title, artist, album, newCoverUri, resetCover)
            showMessage("Etiquetas ID3 actualizadas")
        }
    }

    fun attachLrcFileToCurrentTrack(lrcUri: Uri) {
        val track = _playbackState.value.currentTrack ?: return
        viewModelScope.launch {
            musicRepo.saveTrackLrcUri(track.id, lrcUri)
            val updated = track.copy(customLrcUri = lrcUri.toString())
            loadLyricsFor(updated)
            showMessage("Archivo .lrc cargado")
        }
    }

    // Internal playback sync helpers
    private fun syncCurrentTrackFromController() {
        val controller = mediaController ?: return
        val currentMediaId = controller.currentMediaItem?.mediaId
        val matched = allTracks.value.firstOrNull { it.id == currentMediaId }
            ?: _playbackState.value.queue.firstOrNull { it.id == currentMediaId }
        if (matched != null && matched.id != _playbackState.value.currentTrack?.id) {
            _playbackState.value = _playbackState.value.copy(
                currentTrack = matched,
                durationMs = controller.duration.takeIf { it > 0L } ?: matched.durationMs
            )
            loadLyricsFor(matched)
            extractDynamicPaletteFor(matched)
        }
    }

    private fun syncDurationAndPosition() {
        val controller = mediaController ?: return
        val pos = controller.currentPosition.coerceAtLeast(0L)
        val dur = controller.duration.takeIf { it > 0L }
            ?: _playbackState.value.currentTrack?.durationMs ?: 0L
        val lyrics = _playbackState.value.lyrics
        _playbackState.value = _playbackState.value.copy(
            positionMs = pos,
            durationMs = dur,
            isPlaying = controller.isPlaying,
            activeLyricIndex = LrcParser.findActiveLineIndex(lyrics, pos)
        )
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = viewModelScope.launch {
            while (isActive) {
                syncDurationAndPosition()
                delay(250L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun loadLyricsFor(track: AudioTrack) {
        viewModelScope.launch {
            val lines = LrcParser.loadLyricsForTrack(appContext, track)
            val pos = _playbackState.value.positionMs
            _playbackState.value = _playbackState.value.copy(
                lyrics = lines,
                activeLyricIndex = LrcParser.findActiveLineIndex(lines, pos)
            )
        }
    }

    private fun extractDynamicPaletteFor(track: AudioTrack) {
        viewModelScope.launch(Dispatchers.IO) {
            val bitmap = loadTrackArtworkBitmap(track)
            if (bitmap == null) {
                _dynamicColors.value = DynamicPaletteColors()
                return@launch
            }
            val palette = Palette.from(bitmap).generate()
            val dominantInt = palette.getVibrantColor(
                palette.getDominantColor(0xFFF59E0B.toInt())
            )
            val darkMutedInt = palette.getDarkMutedColor(
                palette.getDarkVibrantColor(0xFF14110E.toInt())
            )
            val mutedInt = palette.getMutedColor(0xFF221B14.toInt())

            _dynamicColors.value = DynamicPaletteColors(
                dominant = Color(dominantInt),
                darkMuted = Color(darkMutedInt),
                surfaceTint = Color(mutedInt)
            )
            bitmap.recycle()
        }
    }

    private fun loadTrackArtworkBitmap(track: AudioTrack): Bitmap? {
        val options = BitmapFactory.Options().apply { inSampleSize = 4 }
        track.customArtworkPath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                return runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull()
            }
        }
        track.artworkUri?.let { uri ->
            return runCatching {
                appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            }.getOrNull()
        }
        return null
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val artUri = customArtworkPath?.let { Uri.fromFile(File(it)) } ?: artworkUri
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artUri)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(contentUri)
            .setMediaMetadata(metadata)
            .build()
    }

    override fun onCleared() {
        stopPositionTicker()
        sleepTimerJob?.cancel()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
