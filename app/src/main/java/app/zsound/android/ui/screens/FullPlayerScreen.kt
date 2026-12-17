package app.zsound.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import java.util.Locale
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.model.LyricsResult
import app.zsound.android.model.RepeatMode
import app.zsound.android.model.Track
import app.zsound.android.model.formatTime
import app.zsound.android.model.sizedThumb
import app.zsound.android.player.PlayerUiState
import app.zsound.android.ui.components.OfflineDownloadButton
import app.zsound.android.ui.components.OfflineUiSnapshot
import app.zsound.android.ui.components.TrackRow
import app.zsound.android.ui.theme.ZSPalette
import coil.compose.AsyncImage

private enum class PlayerSurfaceTab { ARTWORK, LYRICS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    isLiked: Boolean,
    likedIds: Set<String>,
    offlineUi: OfflineUiSnapshot,
    lyrics: LyricsResult?,
    lyricsLoading: Boolean,
    playbackSpeed: Float,
    palette: ZSPalette,
    onClose: () -> Unit,
    onArtistsClick: (Track) -> Unit,
    onToggleLike: () -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Double) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onMoreTrack: (Track) -> Unit
) {
    val track = state.current ?: return
    val haptic = LocalHapticFeedback.current
    var surfaceTab by remember { mutableStateOf(PlayerSurfaceTab.ARTWORK) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    val safeDuration = state.durationSec.takeIf { it.isFinite() && it > 0.0 }
        ?: track.seconds.toDouble().takeIf { it.isFinite() && it > 0.0 }
        ?: 1.0
    val duration = safeDuration.coerceAtLeast(1.0)
    val safeCurrent = state.currentTimeSec.takeIf { it.isFinite() } ?: 0.0
    val safeScrub = scrubValue.toDouble().takeIf { it.isFinite() } ?: 0.0
    val displayPos = (if (isScrubbing) safeScrub else safeCurrent).coerceIn(0.0, duration)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = 0.28f),
                        palette.surface,
                        palette.bg
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Fermer",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "LECTURE EN COURS",
                        color = palette.textMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = state.source?.title ?: "Zsound",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onMoreTrack(track) }) {
                    Icon(
                        imageVector = Icons.Filled.MoreHoriz,
                        contentDescription = "Options",
                        tint = palette.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.5f))

            AnimatedContent(
                targetState = surfaceTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "playerArtworkLyrics",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(5.5f)
            ) { tab ->
                when (tab) {
                    PlayerSurfaceTab.ARTWORK -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = offlineUi.coverModel(track, 800),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(palette.cardFillStrong)
                            )
                        }
                    }
                    PlayerSurfaceTab.LYRICS -> {
                        LyricsPanel(
                            lyrics = lyrics,
                            isLoading = lyricsLoading,
                            currentSec = state.currentTimeSec,
                            palette = palette,
                            onSeek = onSeek
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = palette.textPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    // Multi-artist sheet ONLY opened from this explicit tap in FullPlayerScreen
                    Text(
                        text = track.artist,
                        color = palette.accentLight,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onArtistsClick(track)
                            }
                            .padding(vertical = 2.dp)
                    )
                }
                OfflineDownloadButton(
                    track = track,
                    offlineUi = offlineUi,
                    palette = palette,
                    onDownload = onDownloadTrack,
                    onCancelDownload = onCancelDownload,
                    onDeleteDownload = onDeleteDownload,
                    buttonSize = 42.dp,
                    iconSize = 24.dp
                )
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleLike()
                    }
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Liker",
                        tint = if (isLiked) palette.accentLight else palette.textPrimary,
                        modifier = Modifier.size(27.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val maxRange = duration.toFloat().coerceAtLeast(1f)
            Slider(
                value = displayPos.toFloat().coerceIn(0f, maxRange),
                onValueChange = { raw ->
                    if (raw.isFinite()) {
                        isScrubbing = true
                        scrubValue = raw.coerceIn(0f, maxRange)
                    }
                },
                onValueChangeFinished = {
                    isScrubbing = false
                    onSeek(scrubValue.toDouble().coerceIn(0.0, duration))
                },
                valueRange = 0f..maxRange,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = formatTime(displayPos),
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "-${formatTime((duration - displayPos).coerceAtLeast(0.0))}",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleShuffle()
                }) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Aléatoire",
                        tint = if (state.shuffle) palette.accentLight else palette.textMuted,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPrevious()
                    },
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Précédent",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            color = Color.Black,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Lecture / Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNext()
                    },
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Suivant",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
                IconButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleRepeat()
                }) {
                    val icon = if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat
                    val tint = if (state.repeatMode == RepeatMode.OFF) palette.textMuted else palette.accentLight
                    Icon(icon, contentDescription = "Répéter", tint = tint, modifier = Modifier.size(24.dp))
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        surfaceTab = if (surfaceTab == PlayerSurfaceTab.ARTWORK) PlayerSurfaceTab.LYRICS else PlayerSurfaceTab.ARTWORK
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lyrics,
                        contentDescription = "Paroles",
                        tint = if (surfaceTab == PlayerSurfaceTab.LYRICS) palette.accentLight else palette.textMuted
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val qualityLabel = state.streamMeta?.let { meta ->
                        if (meta.networkLabel == "Hors-ligne") "Hors-ligne · ${meta.summaryLine}" else meta.summaryLine
                    } ?: "Haute qualité"
                    Text(
                        text = qualityLabel,
                        color = if (state.streamMeta?.networkLabel == "Hors-ligne") palette.accentLight else palette.textMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box {
                        val isCustomSpeed = kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f
                        val label = if (!isCustomSpeed) "1×" else "${String.format(Locale.US, "%.2g", playbackSpeed)}×"
                        Text(
                            text = label,
                            color = if (isCustomSpeed) Color.White else palette.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isCustomSpeed) palette.accent else palette.cardFill)
                                .clickable { showSpeedMenu = true }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                        DropdownMenu(
                            expanded = showSpeedMenu,
                            onDismissRequest = { showSpeedMenu = false },
                            containerColor = palette.surface
                        ) {
                            listOf(0.5f, 0.75f, 0.85f, 1.0f, 1.15f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { spd ->
                                val active = kotlin.math.abs(playbackSpeed - spd) < 0.01f
                                val itemLabel = if (kotlin.math.abs(spd - 1.0f) < 0.01f) {
                                    "1× (Normal)"
                                } else {
                                    "${String.format(Locale.US, "%.2g", spd)}×"
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = itemLabel,
                                            color = if (active) palette.accentLight else palette.textPrimary,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (active) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = palette.accentLight,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        showSpeedMenu = false
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectSpeed(spd)
                                    }
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "File d'attente",
                        tint = palette.textMuted
                    )
                }
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "File d'attente (${state.queue.size})",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyColumn(
                    modifier = Modifier.height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(state.queue, key = { idx, t -> "${idx}_${t.id}" }) { idx, qTrack ->
                        TrackRow(
                            track = qTrack,
                            indexLabel = "${idx + 1}",
                            isActive = idx == state.index,
                            isLiked = likedIds.contains(qTrack.id),
                            palette = palette,
                            offlineUi = offlineUi,
                            onDownload = onDownloadTrack,
                            onCancelDownload = onCancelDownload,
                            onDeleteDownload = onDeleteDownload,
                            onPlay = {
                                onSelectQueueIndex(idx)
                                showQueueSheet = false
                            },
                            onMore = { onMoreTrack(qTrack) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPanel(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    currentSec: Double,
    palette: ZSPalette,
    onSeek: (Double) -> Unit
) {
    val listState = rememberLazyListState()
    val lines = lyrics?.synced.orEmpty()
    val activeIdx = remember(lines, currentSec) {
        lines.indexOfLast { it.timeSeconds <= currentSec + 0.25 }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && lines.isNotEmpty()) {
            runCatching { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.cardFill)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoading -> CircularProgressIndicator(color = palette.accentLight)
            lines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(lines) { idx, line ->
                        val active = idx == activeIdx
                        Text(
                            text = line.text,
                            color = if (active) Color.White else palette.textMuted.copy(alpha = 0.65f),
                            fontSize = if (active) 20.sp else 17.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSeek(line.timeSeconds) }
                        )
                    }
                }
            }
            !lyrics?.plain.isNullOrBlank() -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Text(
                            text = lyrics?.plain.orEmpty(),
                            color = palette.textSecondary,
                            fontSize = 16.sp,
                            lineHeight = 24.sp
                        )
                    }
                }
            }
            else -> {
                Text("Aucune parole disponible pour ce titre.", color = palette.textMuted, fontSize = 14.sp)
            }
        }
    }
}
