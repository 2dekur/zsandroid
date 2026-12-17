package app.zsound.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.data.LibraryPayload
import app.zsound.android.data.YouTubeClient
import app.zsound.android.model.ArtistPage
import app.zsound.android.model.CollectionItem
import app.zsound.android.model.CollectionKind
import app.zsound.android.model.CollectionPage
import app.zsound.android.model.MoodItem
import app.zsound.android.model.Shelf
import app.zsound.android.model.Track
import app.zsound.android.model.ZSMix
import app.zsound.android.model.sizedThumb
import app.zsound.android.ui.components.BatchOfflineDownloadButton
import app.zsound.android.ui.components.OfflineUiSnapshot
import app.zsound.android.ui.components.ShelfSection
import app.zsound.android.ui.components.ShimmerBox
import app.zsound.android.ui.components.TrackRow
import app.zsound.android.ui.theme.ZSPalette
import app.zsound.android.ui.theme.ZsoundLogoMark
import coil.compose.AsyncImage

@Composable
fun CollectionDetailScreen(
    item: CollectionItem,
    isSaved: Boolean,
    likedIds: Set<String>,
    currentTrackId: String?,
    offlineUi: OfflineUiSnapshot,
    bottomPadding: Dp,
    palette: ZSPalette,
    onBack: () -> Unit,
    onToggleSave: (CollectionItem) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDownloadBatch: (List<Track>) -> Unit,
    onPlayTracks: (List<Track>, Int, String, Boolean?) -> Unit,
    onTrackMore: (Track) -> Unit
) {
    var page by remember(item.id) { mutableStateOf<CollectionPage?>(null) }
    var isLoading by remember(item.id) { mutableStateOf(true) }
    var errorMsg by remember(item.id) { mutableStateOf<String?>(null) }
    var retryToken by remember(item.id) { mutableStateOf(0) }

    LaunchedEffect(item.id, retryToken) {
        isLoading = true
        errorMsg = null
        val res = runCatching { YouTubeClient.collection(item) }
        res.onSuccess { fetched ->
            page = fetched
            isLoading = false
            if (fetched == null) errorMsg = "Contenu indisponible."
        }.onFailure { err ->
            isLoading = false
            errorMsg = err.message ?: "Erreur réseau"
        }
    }

    val tracks = page?.tracks.orEmpty()
    val displayTitle = item.zsDisplayTitle

    Column(modifier = Modifier.fillMaxSize()) {
        TopBackBar(title = displayTitle, palette = palette, onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "col_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.cardFillStrong)
                    ) {
                        val thumb = page?.thumbnail?.ifBlank { item.thumbnail } ?: item.thumbnail
                        AsyncImage(
                            model = sizedThumb(thumb, 600),
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (item.isEditorialZS) {
                                        scaleX = 1.07f
                                        scaleY = 1.07f
                                    }
                                }
                        )
                        if (item.isEditorialZS) {
                            ZsoundLogoMark(
                                size = 30.dp,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = displayTitle,
                        color = palette.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    val sub = page?.subtitle?.ifBlank { item.displaySubtitle } ?: item.displaySubtitle
                    if (sub.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sub,
                            color = palette.textMuted,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                    ) {
                        Button(
                            onClick = {
                                if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, displayTitle, false)
                            },
                            enabled = tracks.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Lire", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, displayTitle, true)
                            },
                            enabled = tracks.isNotEmpty(),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.Shuffle, null, tint = palette.textPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Aléatoire", color = palette.textPrimary)
                        }
                        IconButton(onClick = { onToggleSave(item) }) {
                            Icon(
                                imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = "Sauvegarder",
                                tint = if (isSaved) palette.accentLight else palette.textPrimary
                            )
                        }
                        BatchOfflineDownloadButton(
                            tracks = tracks,
                            offlineUi = offlineUi,
                            palette = palette,
                            onDownloadBatch = onDownloadBatch,
                            onCancelDownload = onCancelDownload
                        )
                    }
                }
            }

            if (isLoading) {
                items(5, key = { "cs_$it" }) {
                    ShimmerBox(
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(56.dp)
                    )
                }
            } else if (!errorMsg.isNullOrBlank() && tracks.isEmpty()) {
                item(key = "col_error") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(errorMsg.orEmpty(), color = palette.textSecondary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { retryToken++ },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape
                        ) {
                            Text("Réessayer", color = Color.White)
                        }
                    }
                }
            } else {
                itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                    TrackRow(
                        track = track,
                        indexLabel = "${idx + 1}",
                        isActive = track.id == currentTrackId,
                        isLiked = likedIds.contains(track.id),
                        palette = palette,
                        offlineUi = offlineUi,
                        onDownload = onDownloadTrack,
                        onCancelDownload = onCancelDownload,
                        onDeleteDownload = onDeleteDownload,
                        onPlay = { onPlayTracks(tracks, idx, displayTitle, null) },
                        onMore = { onTrackMore(track) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(
    artistId: String,
    initialName: String,
    isSaved: Boolean,
    likedIds: Set<String>,
    currentTrackId: String?,
    offlineUi: OfflineUiSnapshot,
    bottomPadding: Dp,
    palette: ZSPalette,
    onBack: () -> Unit,
    onToggleSave: (CollectionItem) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onPlayTracks: (List<Track>, Int, String, Boolean?) -> Unit,
    onTrackMore: (Track) -> Unit,
    onOpenCollection: (CollectionItem) -> Unit
) {
    var page by remember(artistId) { mutableStateOf<ArtistPage?>(null) }
    var isLoading by remember(artistId) { mutableStateOf(true) }
    var errorMsg by remember(artistId) { mutableStateOf<String?>(null) }
    var retryToken by remember(artistId) { mutableStateOf(0) }

    LaunchedEffect(artistId, retryToken) {
        isLoading = true
        errorMsg = null
        val res = runCatching { YouTubeClient.artist(artistId) }
        res.onSuccess { fetched ->
            page = fetched
            isLoading = false
            if (fetched == null) errorMsg = "Impossible de charger la page artiste."
        }.onFailure { err ->
            isLoading = false
            errorMsg = err.message ?: "Erreur réseau"
        }
    }

    val artistName = page?.name?.ifBlank { initialName } ?: initialName
    val songs = page?.topSongs.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        TopBackBar(title = artistName, palette = palette, onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "artist_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AsyncImage(
                        model = sizedThumb(page?.thumbnail.orEmpty(), 500),
                        contentDescription = artistName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(164.dp)
                            .clip(CircleShape)
                            .background(palette.cardFillStrong)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = artistName,
                        color = palette.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { if (songs.isNotEmpty()) onPlayTracks(songs, 0, artistName, false) },
                            enabled = songs.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Écouter", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                onToggleSave(
                                    CollectionItem(
                                        id = artistId,
                                        kind = CollectionKind.ARTIST,
                                        title = artistName,
                                        thumbnail = page?.thumbnail.orEmpty()
                                    )
                                )
                            },
                            shape = CircleShape
                        ) {
                            Text(
                                text = if (isSaved) "Abonné" else "S'abonner",
                                color = if (isSaved) palette.accentLight else palette.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (isLoading) {
                items(4, key = { "as_$it" }) {
                    ShimmerBox(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(56.dp)
                    )
                }
            } else if (!errorMsg.isNullOrBlank() && songs.isEmpty()) {
                item(key = "artist_err") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(errorMsg.orEmpty(), color = palette.textSecondary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { retryToken++ },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape
                        ) {
                            Text("Réessayer", color = Color.White)
                        }
                    }
                }
            } else {
                if (songs.isNotEmpty()) {
                    item(key = "artist_top_title") {
                        Text(
                            text = "Titres populaires",
                            color = palette.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    itemsIndexed(songs, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                        TrackRow(
                            track = track,
                            indexLabel = "${idx + 1}",
                            isActive = track.id == currentTrackId,
                            isLiked = likedIds.contains(track.id),
                            palette = palette,
                            offlineUi = offlineUi,
                            onDownload = onDownloadTrack,
                            onCancelDownload = onCancelDownload,
                            onDeleteDownload = onDeleteDownload,
                            onPlay = { onPlayTracks(songs, idx, artistName, null) },
                            onMore = { onTrackMore(track) },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
                itemsIndexed(page?.shelves.orEmpty(), key = { idx, it -> "ashelf_${idx}_${it.id}" }) { _, shelf ->
                    ShelfSection(
                        shelf = shelf,
                        currentTrackId = currentTrackId,
                        palette = palette,
                        offlineUi = offlineUi,
                        onTrackClick = { tr, list, title ->
                            val idx = list.indexOfFirst { it.id == tr.id }.coerceAtLeast(0)
                            onPlayTracks(list.ifEmpty { listOf(tr) }, idx, title, null)
                        },
                        onCollectionClick = onOpenCollection
                    )
                }
            }
        }
    }
}

@Composable
fun LocalTracksDetailScreen(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    likedIds: Set<String>,
    currentTrackId: String?,
    offlineUi: OfflineUiSnapshot,
    isDownloadsScreen: Boolean = false,
    bottomPadding: Dp,
    palette: ZSPalette,
    onBack: () -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDownloadBatch: (List<Track>) -> Unit,
    onDeleteAllDownloads: (() -> Unit)? = null,
    onPlayTracks: (List<Track>, Int, String, Boolean?) -> Unit,
    onTrackMore: (Track) -> Unit
) {
    var askClearAll by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                TopBackBar(title = title, palette = palette, onBack = onBack)
            }
            if (isDownloadsScreen && tracks.isNotEmpty() && onDeleteAllDownloads != null) {
                IconButton(onClick = { askClearAll = true }) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Tout supprimer",
                        tint = Color(0xFFFF6B6B)
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "local_header") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(title, color = palette.textPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(subtitle, color = palette.textMuted, fontSize = 13.5.sp)
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, title, false) },
                            enabled = tracks.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Lire", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, title, true) },
                            enabled = tracks.isNotEmpty(),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.Shuffle, null, tint = palette.textPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Aléatoire", color = palette.textPrimary)
                        }
                        if (!isDownloadsScreen && tracks.isNotEmpty()) {
                            BatchOfflineDownloadButton(
                                tracks = tracks,
                                offlineUi = offlineUi,
                                palette = palette,
                                onDownloadBatch = onDownloadBatch,
                                onCancelDownload = onCancelDownload
                            )
                        }
                    }
                }
            }
            if (isDownloadsScreen && tracks.isEmpty()) {
                item(key = "dl_empty") {
                    Text(
                        text = "Télécharge tes titres, albums ou playlists avec la flèche ↓ pour les écouter sans connexion.",
                        color = palette.textMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp)
                    )
                }
            } else {
                itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                    TrackRow(
                        track = track,
                        indexLabel = "${idx + 1}",
                        isActive = track.id == currentTrackId,
                        isLiked = likedIds.contains(track.id),
                        palette = palette,
                        offlineUi = offlineUi,
                        onDownload = onDownloadTrack,
                        onCancelDownload = onCancelDownload,
                        onDeleteDownload = onDeleteDownload,
                        onPlay = { onPlayTracks(tracks, idx, title, null) },
                        onMore = { onTrackMore(track) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    if (askClearAll && onDeleteAllDownloads != null) {
        AlertDialog(
            onDismissRequest = { askClearAll = false },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text("Tout supprimer ?", fontWeight = FontWeight.Bold) },
            text = { Text("${tracks.size} titre${if (tracks.size > 1) "s" else ""} hors-ligne seront supprimés de cet appareil.") },
            confirmButton = {
                Button(
                    onClick = {
                        askClearAll = false
                        onDeleteAllDownloads()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A))
                ) {
                    Text("Tout supprimer", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { askClearAll = false }) {
                    Text("Annuler", color = palette.textMuted)
                }
            }
        )
    }
}

@Composable
fun MixDetailScreen(
    mix: ZSMix,
    library: LibraryPayload,
    likedIds: Set<String>,
    currentTrackId: String?,
    offlineUi: OfflineUiSnapshot,
    bottomPadding: Dp,
    palette: ZSPalette,
    onBack: () -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDownloadBatch: (List<Track>) -> Unit,
    onPlayTracks: (List<Track>, Int, String, Boolean?) -> Unit,
    onTrackMore: (Track) -> Unit
) {
    var tracks by remember(mix.index) { mutableStateOf<List<Track>>(emptyList()) }
    var isLoading by remember(mix.index) { mutableStateOf(true) }

    LaunchedEffect(mix.index) {
        isLoading = true
        tracks = runCatching {
            YouTubeClient.buildMix(
                seed = mix.seed,
                state = library.recommendationState,
                likedTracks = library.likes,
                playLog = library.playLog,
                dislikedIds = library.dislikedTrackIds.toSet(),
                limit = 30
            )
        }.getOrDefault(listOf(mix.seed))
        isLoading = false
    }

    LocalTracksDetailScreen(
        title = mix.title,
        subtitle = if (isLoading) "Génération du mix intelligent..." else "${mix.subtitle} · ${tracks.size} titres",
        tracks = tracks,
        likedIds = likedIds,
        currentTrackId = currentTrackId,
        offlineUi = offlineUi,
        bottomPadding = bottomPadding,
        palette = palette,
        onBack = onBack,
        onDownloadTrack = onDownloadTrack,
        onCancelDownload = onCancelDownload,
        onDeleteDownload = onDeleteDownload,
        onDownloadBatch = onDownloadBatch,
        onPlayTracks = onPlayTracks,
        onTrackMore = onTrackMore
    )
}

@Composable
fun MoodDetailScreen(
    mood: MoodItem,
    currentTrackId: String?,
    offlineUi: OfflineUiSnapshot,
    bottomPadding: Dp,
    palette: ZSPalette,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>, String) -> Unit,
    onOpenCollection: (CollectionItem) -> Unit
) {
    var shelves by remember(mood.params) { mutableStateOf<List<Shelf>>(emptyList()) }
    var isLoading by remember(mood.params) { mutableStateOf(true) }

    LaunchedEffect(mood.params) {
        isLoading = true
        shelves = runCatching { YouTubeClient.mood(mood.params) }.getOrDefault(emptyList())
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopBackBar(title = mood.title, palette = palette, onBack = onBack)
        if (isLoading) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) {
                    ShimmerBox(palette = palette, modifier = Modifier.fillMaxWidth().height(90.dp))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                itemsIndexed(shelves, key = { idx, it -> "ms_${idx}_${it.id}" }) { _, shelf ->
                    ShelfSection(
                        shelf = shelf,
                        currentTrackId = currentTrackId,
                        palette = palette,
                        offlineUi = offlineUi,
                        onTrackClick = onPlayTrack,
                        onCollectionClick = onOpenCollection
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBackBar(
    title: String,
    palette: ZSPalette,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = palette.textPrimary)
        }
        Text(
            text = title,
            color = palette.textPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
