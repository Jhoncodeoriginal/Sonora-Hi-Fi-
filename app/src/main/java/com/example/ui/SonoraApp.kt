package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AudioTrack
import com.example.model.LibraryTab
import com.example.ui.components.FloatingMiniPlayer
import com.example.ui.dialogs.AddToPlaylistDialog
import com.example.ui.dialogs.CreatePlaylistDialog
import com.example.ui.dialogs.SleepTimerDialog
import com.example.ui.dialogs.TagEditorDialog
import com.example.ui.screens.AlbumsTabView
import com.example.ui.screens.AppearanceScreen
import com.example.ui.screens.ArtistsTabView
import com.example.ui.screens.DetailTrackListScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.FoldersTabView
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistsTabView
import com.example.ui.screens.SongsTabView
import com.example.ui.theme.SonoraTheme
import com.example.viewmodel.ActiveOverlay
import com.example.viewmodel.LibraryDetail
import com.example.viewmodel.SonoraViewModel

private data class NavTabSpec(
    val tab: LibraryTab,
    val labelRes: Int,
    val icon: ImageVector,
    val testTag: String
)

private val NAV_TABS = listOf(
    NavTabSpec(LibraryTab.SONGS, R.string.tab_songs, Icons.Rounded.MusicNote, "nav_songs"),
    NavTabSpec(LibraryTab.ALBUMS, R.string.tab_albums, Icons.Rounded.Album, "nav_albums"),
    NavTabSpec(LibraryTab.ARTISTS, R.string.tab_artists, Icons.Rounded.Person, "nav_artists"),
    NavTabSpec(LibraryTab.PLAYLISTS, R.string.tab_playlists, Icons.Rounded.QueueMusic, "nav_playlists"),
    NavTabSpec(LibraryTab.FOLDERS, R.string.tab_folders, Icons.Rounded.Folder, "nav_folders")
)

@Composable
fun SonoraApp(viewModel: SonoraViewModel = viewModel()) {
    val context = LocalContext.current

    val appearance by viewModel.appearanceSettings.collectAsStateWithLifecycle()
    val dynamicColors by viewModel.dynamicColors.collectAsStateWithLifecycle()
    val dspSettings by viewModel.dspSettings.collectAsStateWithLifecycle()
    val eqPresets by viewModel.allEqPresets.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val activeOverlay by viewModel.activeOverlay.collectAsStateWithLifecycle()
    val libraryDetail by viewModel.libraryDetail.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val filteredTracks by viewModel.filteredTracks.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    // Dialog states
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var trackForTagEdit by remember { mutableStateOf<AudioTrack?>(null) }
    var trackForAddToPlaylist by remember { mutableStateOf<AudioTrack?>(null) }
    var showSearchBar by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    // Runtime permissions (audio + Android 13+ notification)
    val requiredAudioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioGranted = results[requiredAudioPermission] == true ||
            ContextCompat.checkSelfPermission(context, requiredAudioPermission) == PackageManager.PERMISSION_GRANTED
        viewModel.onPermissionResult(audioGranted)
    }

    val requestPermissionsAction = {
        val perms = buildList {
            add(requiredAudioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionsLauncher.launch(perms)
    }

    LaunchedEffect(Unit) {
        val alreadyGranted = ContextCompat.checkSelfPermission(
            context,
            requiredAudioPermission
        ) == PackageManager.PERMISSION_GRANTED
        if (alreadyGranted) {
            viewModel.onPermissionResult(true)
        } else {
            requestPermissionsAction()
        }
    }

    // SAF Pickers for local audio files, folders (Internal / SD Card), and .lrc lyrics
    val audioFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.importAudioFiles(uris)
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importSafFolder(treeUri)
        }
    }

    val lrcFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachLrcFileToCurrentTrack(uri)
        }
    }

    val launchAudioPicker = {
        audioFilesLauncher.launch(arrayOf("audio/*"))
    }
    val launchFolderPicker = {
        safFolderLauncher.launch(null)
    }

    SonoraTheme(
        appearance = appearance,
        dynamicColors = dynamicColors,
        currentArtworkModel = playback.currentTrack?.effectiveArtworkModel
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.navigationBarsPadding()
                    )
                },
                bottomBar = {
                    if (!isWideScreen && activeOverlay == ActiveOverlay.None) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (playback.currentTrack != null) {
                                FloatingMiniPlayer(
                                    playback = playback,
                                    onOpenNowPlaying = { viewModel.openOverlay(ActiveOverlay.NowPlaying) },
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSkipNext = viewModel::skipNext
                                )
                            }
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                tonalElevation = 0.dp
                            ) {
                                NAV_TABS.forEach { item ->
                                    NavigationBarItem(
                                        selected = selectedTab == item.tab,
                                        onClick = { viewModel.selectTab(item.tab) },
                                        icon = { Icon(item.icon, contentDescription = null) },
                                        label = {
                                            Text(
                                                text = stringResource(item.labelRes),
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isWideScreen && activeOverlay == ActiveOverlay.None) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            NAV_TABS.forEach { item ->
                                NavigationRailItem(
                                    selected = selectedTab == item.tab,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(stringResource(item.labelRes)) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                        ) {
                            // Top App Header
                            SonoraTopHeader(
                                showSearchBar = showSearchBar,
                                searchQuery = searchQuery,
                                sleepTimerActive = sleepTimer.isActive,
                                onToggleSearch = {
                                    showSearchBar = !showSearchBar
                                    if (!showSearchBar) viewModel.updateSearchQuery("")
                                },
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onOpenEqualizer = { viewModel.openOverlay(ActiveOverlay.Equalizer) },
                                onOpenAppearance = { viewModel.openOverlay(ActiveOverlay.Appearance) },
                                onOpenSleepTimer = { showSleepTimerDialog = true },
                                onRescan = viewModel::rescanLibrary
                            )

                            if (isScanning) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                )
                            }

                            // Main Library Content OR Detail Drill-down
                            Box(modifier = Modifier.weight(1f)) {
                                when (val detail = libraryDetail) {
                                    LibraryDetail.None -> {
                                        when (selectedTab) {
                                            LibraryTab.SONGS -> SongsTabView(
                                                tracks = filteredTracks,
                                                currentTrackId = playback.currentTrack?.id,
                                                hasAudioPermission = hasAudioPermission,
                                                onRequestPermission = requestPermissionsAction,
                                                onImportAudioFiles = launchAudioPicker,
                                                onImportFolder = launchFolderPicker,
                                                onPlayTrack = viewModel::playTrackList,
                                                onShuffleAll = { list ->
                                                    if (list.isNotEmpty()) {
                                                        viewModel.playTrackList(list.shuffled(), 0)
                                                    }
                                                },
                                                onEditTags = { trackForTagEdit = it },
                                                onAddToPlaylist = { trackForAddToPlaylist = it }
                                            )

                                            LibraryTab.ALBUMS -> AlbumsTabView(
                                                albums = albums,
                                                onAlbumClick = { viewModel.openDetail(LibraryDetail.Album(it.id)) }
                                            )

                                            LibraryTab.ARTISTS -> ArtistsTabView(
                                                artists = artists,
                                                onArtistClick = { viewModel.openDetail(LibraryDetail.Artist(it.name)) }
                                            )

                                            LibraryTab.PLAYLISTS -> PlaylistsTabView(
                                                playlists = playlists,
                                                onCreatePlaylist = { showCreatePlaylistDialog = true },
                                                onOpenPlaylist = { viewModel.openDetail(LibraryDetail.Playlist(it.id)) },
                                                onDeletePlaylist = viewModel::deletePlaylist
                                            )

                                            LibraryTab.FOLDERS -> FoldersTabView(
                                                folders = folders,
                                                onOpenFolder = { viewModel.openDetail(LibraryDetail.Folder(it.path)) },
                                                onPickSafFolder = launchFolderPicker,
                                                onPickAudioFiles = launchAudioPicker
                                            )
                                        }
                                    }

                                    is LibraryDetail.Album -> {
                                        val album = albums.firstOrNull { it.id == detail.albumId }
                                        DetailTrackListScreen(
                                            title = album?.name ?: "Álbum",
                                            subtitle = "${album?.artist.orEmpty()} · ${album?.tracks?.size ?: 0} pistas",
                                            artworkModel = album?.artworkModel,
                                            tracks = album?.tracks ?: emptyList(),
                                            currentTrackId = playback.currentTrack?.id,
                                            onBack = viewModel::closeDetail,
                                            onPlayTrack = viewModel::playTrackList,
                                            onShufflePlay = { list -> viewModel.playTrackList(list.shuffled(), 0) },
                                            onEditTags = { trackForTagEdit = it },
                                            onAddToPlaylist = { trackForAddToPlaylist = it }
                                        )
                                    }

                                    is LibraryDetail.Artist -> {
                                        val artist = artists.firstOrNull { it.name == detail.artistName }
                                        DetailTrackListScreen(
                                            title = artist?.name ?: detail.artistName,
                                            subtitle = "${artist?.albumCount ?: 0} álbum(es) · ${artist?.tracks?.size ?: 0} pistas",
                                            artworkModel = artist?.artworkModel,
                                            tracks = artist?.tracks ?: emptyList(),
                                            currentTrackId = playback.currentTrack?.id,
                                            onBack = viewModel::closeDetail,
                                            onPlayTrack = viewModel::playTrackList,
                                            onShufflePlay = { list -> viewModel.playTrackList(list.shuffled(), 0) },
                                            onEditTags = { trackForTagEdit = it },
                                            onAddToPlaylist = { trackForAddToPlaylist = it }
                                        )
                                    }

                                    is LibraryDetail.Playlist -> {
                                        val pl = playlists.firstOrNull { it.id == detail.playlistId }
                                        val trackById = allTracks.associateBy { it.id }
                                        val plTracks = pl?.trackIds?.mapNotNull { trackById[it] } ?: emptyList()
                                        DetailTrackListScreen(
                                            title = pl?.name ?: "Lista",
                                            subtitle = "${plTracks.size} pistas",
                                            artworkModel = plTracks.firstOrNull()?.effectiveArtworkModel,
                                            tracks = plTracks,
                                            currentTrackId = playback.currentTrack?.id,
                                            onBack = viewModel::closeDetail,
                                            onPlayTrack = viewModel::playTrackList,
                                            onShufflePlay = { list -> viewModel.playTrackList(list.shuffled(), 0) },
                                            onEditTags = { trackForTagEdit = it },
                                            onAddToPlaylist = { trackForAddToPlaylist = it },
                                            onRemoveFromPlaylist = { track ->
                                                viewModel.removeTrackFromPlaylist(detail.playlistId, track.id)
                                            }
                                        )
                                    }

                                    is LibraryDetail.Folder -> {
                                        val folder = folders.firstOrNull { it.path == detail.folderPath }
                                        DetailTrackListScreen(
                                            title = folder?.name ?: "Carpeta",
                                            subtitle = "${folder?.storageLabel.orEmpty()} · ${folder?.path.orEmpty()}",
                                            artworkModel = folder?.tracks?.firstOrNull()?.effectiveArtworkModel,
                                            tracks = folder?.tracks ?: emptyList(),
                                            currentTrackId = playback.currentTrack?.id,
                                            onBack = viewModel::closeDetail,
                                            onPlayTrack = viewModel::playTrackList,
                                            onShufflePlay = { list -> viewModel.playTrackList(list.shuffled(), 0) },
                                            onEditTags = { trackForTagEdit = it },
                                            onAddToPlaylist = { trackForAddToPlaylist = it }
                                        )
                                    }
                                }
                            }
                        }

                        // Wide-screen floating Mini Player pinned at bottom
                        if (isWideScreen && activeOverlay == ActiveOverlay.None && playback.currentTrack != null) {
                            FloatingMiniPlayer(
                                playback = playback,
                                onOpenNowPlaying = { viewModel.openOverlay(ActiveOverlay.NowPlaying) },
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSkipNext = viewModel::skipNext,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = 8.dp)
                            )
                        }
                    }
                }
            }

            // Full-Screen Overlays (Now Playing, Equalizer, Appearance)
            AnimatedVisibility(
                visible = activeOverlay == ActiveOverlay.NowPlaying,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
            ) {
                NowPlayingScreen(
                    playback = playback,
                    sleepTimer = sleepTimer,
                    crossfadeSeconds = dspSettings.crossfadeSeconds,
                    onClose = viewModel::closeOverlay,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSkipNext = viewModel::skipNext,
                    onSkipPrevious = viewModel::skipPrevious,
                    onSeekTo = viewModel::seekTo,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onOpenEqualizer = { viewModel.openOverlay(ActiveOverlay.Equalizer) },
                    onOpenAppearance = { viewModel.openOverlay(ActiveOverlay.Appearance) },
                    onOpenSleepTimer = { showSleepTimerDialog = true },
                    onOpenTagEditor = { trackForTagEdit = it },
                    onAddToPlaylist = { trackForAddToPlaylist = it },
                    onLoadLrcFile = { lrcFileLauncher.launch(arrayOf("*/*")) }
                )
            }

            AnimatedVisibility(
                visible = activeOverlay == ActiveOverlay.Equalizer,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                EqualizerScreen(
                    dspSettings = dspSettings,
                    presets = eqPresets,
                    onClose = viewModel::closeOverlay,
                    onToggleEq = viewModel::setEqualizerEnabled,
                    onSelectPreset = viewModel::selectEqPreset,
                    onBandChanged = viewModel::setEqBandLevel,
                    onSaveCustomPreset = viewModel::saveCustomEqPreset,
                    onDeleteCustomPreset = viewModel::deleteCustomEqPreset,
                    onBassBoostChanged = viewModel::setBassBoost,
                    onVirtualizerChanged = viewModel::setVirtualizer,
                    onBalanceChanged = viewModel::setChannelBalance,
                    onCrossfadeChanged = viewModel::setCrossfadeSeconds
                )
            }

            AnimatedVisibility(
                visible = activeOverlay == ActiveOverlay.Appearance,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                AppearanceScreen(
                    settings = appearance,
                    dynamicColors = dynamicColors,
                    onClose = viewModel::closeOverlay,
                    onSelectTheme = viewModel::setThemeMode,
                    onPickCustomBackground = viewModel::setCustomBackgroundImage,
                    onClearCustomBackground = viewModel::clearCustomBackgroundImage,
                    onOpacityChanged = viewModel::setBackgroundOpacity,
                    onBlurChanged = viewModel::setBackgroundBlur
                )
            }
        }

        // Modal Dialogs
        if (showSleepTimerDialog) {
            SleepTimerDialog(
                sleepTimer = sleepTimer,
                onSetMinutes = viewModel::startSleepTimerMinutes,
                onSetEndOfTrack = viewModel::startSleepTimerEndOfTrack,
                onCancelTimer = viewModel::cancelSleepTimer,
                onDismiss = { showSleepTimerDialog = false }
            )
        }

        if (showCreatePlaylistDialog) {
            CreatePlaylistDialog(
                onCreate = viewModel::createPlaylist,
                onDismiss = { showCreatePlaylistDialog = false }
            )
        }

        trackForTagEdit?.let { track ->
            TagEditorDialog(
                track = track,
                onSave = { title, artist, album, coverUri, resetCover ->
                    viewModel.saveTrackMetadata(track, title, artist, album, coverUri, resetCover)
                },
                onDismiss = { trackForTagEdit = null }
            )
        }

        trackForAddToPlaylist?.let { track ->
            AddToPlaylistDialog(
                playlists = playlists,
                onSelectPlaylist = { plId -> viewModel.addTrackToPlaylist(plId, track.id) },
                onCreateAndAdd = { name -> viewModel.createPlaylistAndAddTrack(name, track.id) },
                onDismiss = { trackForAddToPlaylist = null }
            )
        }
    }
}

@Composable
private fun SonoraTopHeader(
    showSearchBar: Boolean,
    searchQuery: String,
    sleepTimerActive: Boolean,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onRescan: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Sonora",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "HI-FI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleSearch,
                    modifier = Modifier.testTag("top_search_btn")
                ) {
                    Icon(
                        imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.search_hint)
                    )
                }
                IconButton(
                    onClick = onOpenEqualizer,
                    modifier = Modifier.testTag("top_eq_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = stringResource(R.string.action_equalizer)
                    )
                }
                IconButton(
                    onClick = onOpenAppearance,
                    modifier = Modifier.testTag("top_appearance_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = stringResource(R.string.action_appearance)
                    )
                }
                IconButton(
                    onClick = onOpenSleepTimer,
                    modifier = Modifier.testTag("top_sleep_timer_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = stringResource(R.string.action_sleep_timer),
                        tint = if (sleepTimerActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onRescan,
                    modifier = Modifier.testTag("top_rescan_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_rescan),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = showSearchBar) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input")
            )
        }
    }
}
