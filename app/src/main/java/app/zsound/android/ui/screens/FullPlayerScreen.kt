package app.zsound.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.model.LyricsResult
import app.zsound.android.model.RepeatMode
import app.zsound.android.model.Track
import app.zsound.android.model.formatTime
import app.zsound.android.player.AudioOutputInfo
import app.zsound.android.player.AudioOutputKind
import app.zsound.android.player.PlaybackClockState
import app.zsound.android.player.PlayerUiState
import app.zsound.android.ui.components.OfflineDownloadButton
import app.zsound.android.ui.components.OfflineUiSnapshot
import app.zsound.android.ui.components.TrackRow
import app.zsound.android.ui.theme.ZSPalette
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private enum class PlayerSurfaceTab { ARTWORK, LYRICS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    clockState: StateFlow<PlaybackClockState>,
    outputDevice: AudioOutputInfo,
    availableOutputs: List<app.zsound.android.player.AudioOutputDeviceOption>,
    isLiked: Boolean,
    likedIds: Set<String>,
    offlineUi: OfflineUiSnapshot,
    lyrics: LyricsResult?,
    lyricsLoading: Boolean,
    playbackSpeed: Float,
    currentQuality: app.zsound.android.model.AudioQuality,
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
    onSelectQuality: (app.zsound.android.model.AudioQuality) -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onSelectOutputDevice: (Int) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onMoreTrack: (Track) -> Unit
) {
    val track = state.current ?: return
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var surfaceTab by remember { mutableStateOf(PlayerSurfaceTab.ARTWORK) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showOutputSheet by remember { mutableStateOf(false) }
    var ambientColor by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(track.id, track.thumbnail) {
        if (track.thumbnail.isNotBlank()) {
            app.zsound.android.ui.theme.DominantColorCache.extract(context, track.thumbnail)?.let {
                ambientColor = it
            }
        } else {
            ambientColor = null
        }
    }
    val animatedGlow by androidx.compose.animation.animateColorAsState(
        targetValue = ambientColor ?: Color(0xFF1C1C24),
        animationSpec = tween(450),
        label = "playerAmbientGlow"
    )

    val dismissOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragRadiusDp = ((dismissOffsetY.value / dismissThresholdPx) * 28f).coerceIn(0f, 32f).dp
    val dragScale = (1f - (dismissOffsetY.value / (dismissThresholdPx * 22f))).coerceIn(0.95f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, dismissOffsetY.value.roundToInt().coerceAtLeast(0)) }
            .graphicsLayer {
                scaleX = dragScale
                scaleY = dragScale
            }
            .clip(RoundedCornerShape(topStart = dragRadiusDp, topEnd = dragRadiusDp))
            .background(
                Brush.verticalGradient(
                    0.0f to animatedGlow.copy(alpha = if (palette.isAmoled) 0.42f else 0.56f),
                    0.44f to animatedGlow.copy(alpha = if (palette.isAmoled) 0.14f else 0.22f),
                    0.78f to palette.bg,
                    1.0f to palette.bg
                )
            )
            .pointerInput(track.id) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        val next = (dismissOffsetY.value + dragAmount).coerceAtLeast(0f)
                        if (next > 0f || dragAmount > 0f) {
                            change.consume()
                            scope.launch { dismissOffsetY.snapTo(next) }
                        }
                    },
                    onDragEnd = {
                        if (dismissOffsetY.value > dismissThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { dismissOffsetY.snapTo(0f) }
                            onClose()
                        } else {
                            scope.launch {
                                dismissOffsetY.animateTo(
                                    0f,
                                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dismissOffsetY.animateTo(
                                0f,
                                animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)
                            )
                        }
                    }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            )
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClose()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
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
                        text = "LECTURE DEPUIS",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    Text(
                        text = state.source?.title ?: "Zsound",
                        color = palette.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMoreTrack(track)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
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
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.97f)) togetherWith
                        (fadeOut(tween(160)) + scaleOut(targetScale = 0.97f))
                },
                label = "playerArtworkLyrics",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(5.5f)
            ) { tab ->
                when (tab) {
                    PlayerSurfaceTab.ARTWORK -> {
                        FullPlayerArtworkStage(
                            track = track,
                            isPlaying = state.isPlaying,
                            direction = state.trackSlideDirection,
                            offlineUi = offlineUi,
                            palette = palette,
                            onNext = onNext,
                            onPrevious = onPrevious
                        )
                    }
                    PlayerSurfaceTab.LYRICS -> {
                        FullPlayerLyricsSection(
                            lyrics = lyrics,
                            isLoading = lyricsLoading,
                            clockState = clockState,
                            palette = palette,
                            onSeek = onSeek
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = palette.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1600)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    // Multi-artist sheet ONLY opened from this explicit tap in FullPlayerScreen
                    val resolvedNames = track.resolvedArtists.joinToString(" • ") { it.name }.ifBlank { track.artist }
                    Text(
                        text = resolvedNames,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 15.5.sp,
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
                    buttonSize = 44.dp,
                    iconSize = 24.dp
                )
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleLike()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Liker",
                        tint = if (isLiked) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(27.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    val meta = state.streamMeta
                    val badgeText = when {
                        meta == null -> "Qualité audio"
                        meta.networkLabel == "Hors-ligne" -> "Hors-ligne · ${meta.honestBadgeText}"
                        meta.networkLabel == "Cache local" -> "Instantané · ${meta.honestBadgeText}"
                        else -> meta.honestBadgeText
                    }
                    Text(
                        text = badgeText,
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                            .clickable { showQualityMenu = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                    DropdownMenu(
                        expanded = showQualityMenu,
                        onDismissRequest = { showQualityMenu = false },
                        containerColor = palette.surface
                    ) {
                        listOf(
                            app.zsound.android.model.AudioQuality.ZS,
                            app.zsound.android.model.AudioQuality.AUTO,
                            app.zsound.android.model.AudioQuality.NORMAL,
                            app.zsound.android.model.AudioQuality.LOW
                        ).forEach { q ->
                            val active = currentQuality == q
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = q.title,
                                        color = if (active) Color(0xFF4ADE80) else palette.textPrimary,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                trailingIcon = if (active) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = Color(0xFF4ADE80),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    showQualityMenu = false
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectQuality(q)
                                }
                            )
                        }
                    }
                }
                Box {
                    val isCustomSpeed = kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f
                    val label = if (!isCustomSpeed) "1×" else "${String.format(Locale.US, "%.2g", playbackSpeed)}×"
                    Text(
                        text = label,
                        color = if (isCustomSpeed) Color.Black else Color.White.copy(alpha = 0.86f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isCustomSpeed) Color.White else Color.White.copy(alpha = 0.08f))
                            .border(0.6.dp, if (isCustomSpeed) Color.Transparent else Color.White.copy(alpha = 0.12f), CircleShape)
                            .clickable { showSpeedMenu = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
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

            Spacer(modifier = Modifier.height(10.dp))

            // Isolated clock section: 250ms ticks never recompose buttons/artwork
            FullPlayerSeekSection(
                clockState = clockState,
                fallbackDurationSec = track.seconds.toDouble(),
                palette = palette,
                onSeek = onSeek
            )

            Spacer(modifier = Modifier.height(12.dp))

            FullPlayerTransportBar(
                isPlaying = state.isPlaying,
                isBuffering = state.isBuffering && state.isLoading,
                shuffle = state.shuffle,
                repeatMode = state.repeatMode,
                palette = palette,
                onToggleShuffle = onToggleShuffle,
                onPrevious = onPrevious,
                onTogglePlayPause = onTogglePlayPause,
                onNext = onNext,
                onCycleRepeat = onCycleRepeat
            )

            Spacer(modifier = Modifier.height(12.dp))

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
                    val outIcon = when (outputDevice.kind) {
                        AudioOutputKind.BLUETOOTH_HEADSET -> Icons.Rounded.BluetoothAudio
                        AudioOutputKind.HEADPHONES -> Icons.Rounded.Headphones
                        AudioOutputKind.SPEAKER_BT -> Icons.Rounded.Speaker
                        AudioOutputKind.USB_DAC -> Icons.Rounded.Usb
                        AudioOutputKind.CAR -> Icons.Rounded.DirectionsCar
                        AudioOutputKind.PHONE -> Icons.Rounded.Smartphone
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (outputDevice.isExternal) 0.12f else 0.08f))
                            .border(
                                0.7.dp,
                                Color.White.copy(alpha = if (outputDevice.isExternal) 0.22f else 0.12f),
                                CircleShape
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showOutputSheet = true
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (outputDevice.isExternal) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4ADE80))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Icon(
                            imageVector = outIcon,
                            contentDescription = "Sortie audio",
                            tint = if (outputDevice.isExternal) Color.White else Color.White.copy(alpha = 0.76f),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = outputDevice.name,
                            color = if (outputDevice.isExternal) Color.White else Color.White.copy(alpha = 0.76f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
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

    if (showOutputSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOutputSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.surface,
            contentColor = palette.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Sortie audio",
                    color = palette.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                availableOutputs.forEach { dev ->
                    val dIcon = when (dev.kind) {
                        AudioOutputKind.BLUETOOTH_HEADSET -> Icons.Rounded.BluetoothAudio
                        AudioOutputKind.HEADPHONES -> Icons.Rounded.Headphones
                        AudioOutputKind.SPEAKER_BT -> Icons.Rounded.Speaker
                        AudioOutputKind.USB_DAC -> Icons.Rounded.Usb
                        AudioOutputKind.CAR -> Icons.Rounded.DirectionsCar
                        AudioOutputKind.PHONE -> Icons.Rounded.Smartphone
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = if (dev.isActive) 0.12f else 0.05f))
                            .border(0.7.dp, Color.White.copy(alpha = if (dev.isActive) 0.22f else 0.08f), RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectOutputDevice(dev.id)
                                showOutputSheet = false
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = dIcon,
                            contentDescription = null,
                            tint = if (dev.isActive) Color(0xFF4ADE80) else palette.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = dev.name,
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (dev.isActive) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (dev.isActive) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Actif",
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Sélecteur système",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable {
                                showOutputSheet = false
                                onOpenOutputSwitcher()
                            }
                            .padding(vertical = 11.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Text(
                        text = "Bluetooth",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable {
                                showOutputSheet = false
                                onOpenBluetoothSettings()
                            }
                            .padding(vertical = 11.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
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
private fun FullPlayerArtworkStage(
    track: Track,
    isPlaying: Boolean,
    direction: Int,
    offlineUi: OfflineUiSnapshot,
    palette: ZSPalette,
    onNext: () -> Unit,
    onPrevious: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    val playScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.90f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 360f),
        label = "artworkPlayScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            dragX.snapTo((dragX.value + dragAmount * 0.55f).coerceIn(-220f, 220f))
                        }
                    },
                    onDragEnd = {
                        val delta = dragX.value
                        scope.launch {
                            dragX.animateTo(0f, animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f))
                        }
                        if (delta < -72f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNext()
                        } else if (delta > 72f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPrevious()
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragX.animateTo(0f, animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f))
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = track,
            contentKey = { it.id },
            transitionSpec = {
                val enterSlide = slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
                ) { width -> if (direction >= 0) width else -width }
                val exitSlide = slideOutHorizontally(
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
                ) { width -> if (direction >= 0) -width else width }
                (enterSlide + fadeIn(tween(180)) + scaleIn(initialScale = 0.93f)) togetherWith
                    (exitSlide + fadeOut(tween(150)) + scaleOut(targetScale = 0.93f))
            },
            label = "artworkTrackTransition"
        ) { target ->
            val request = remember(target.id, offlineUi.coverFiles[target.id]) {
                ImageRequest.Builder(context)
                    .data(offlineUi.coverModel(target, 800))
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = target.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        translationX = dragX.value
                        rotationZ = dragX.value * 0.015f
                        scaleX = playScale
                        scaleY = playScale
                    }
                    .shadow(elevation = 20.dp, shape = RoundedCornerShape(16.dp), clip = false)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.cardFillStrong)
            )
        }
    }
}

@Composable
private fun FullPlayerSeekSection(
    clockState: StateFlow<PlaybackClockState>,
    fallbackDurationSec: Double,
    palette: ZSPalette,
    onSeek: (Double) -> Unit
) {
    val clock by clockState.collectAsState()
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }

    val safeDuration = clock.durationSec.takeIf { it.isFinite() && it > 0.0 }
        ?: fallbackDurationSec.takeIf { it.isFinite() && it > 0.0 }
        ?: 1.0
    val duration = safeDuration.coerceAtLeast(1.0)
    val safeCurrent = clock.currentTimeSec.takeIf { it.isFinite() } ?: 0.0
    val safeScrub = scrubValue.toDouble().takeIf { it.isFinite() } ?: 0.0
    val displayPos = (if (isScrubbing) safeScrub else safeCurrent).coerceIn(0.0, duration)
    val maxRange = duration.toFloat().coerceAtLeast(1f)

    Column(modifier = Modifier.fillMaxWidth()) {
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
                thumbColor = palette.textPrimary,
                activeTrackColor = palette.textPrimary,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatTime(displayPos),
                color = palette.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "-${formatTime((duration - displayPos).coerceAtLeast(0.0))}",
                color = palette.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun FullPlayerTransportBar(
    isPlaying: Boolean,
    isBuffering: Boolean,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    palette: ZSPalette,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prevNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }

    val playInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val playScale by animateFloatAsState(
        targetValue = if (playPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 550f),
        label = "playPressScale"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleShuffle()
            },
            modifier = Modifier.size(52.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Aléatoire",
                    tint = if (shuffle) palette.accentLight else palette.textMuted,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (shuffle) palette.accentLight else Color.Transparent)
                )
            }
        }

        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    prevNudge.snapTo(-18f)
                    prevNudge.animateTo(0f, animationSpec = spring(dampingRatio = 0.56f, stiffness = 520f))
                }
                onPrevious()
            },
            modifier = Modifier.size(56.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Précédent",
                tint = palette.textPrimary,
                modifier = Modifier
                    .size(38.dp)
                    .graphicsLayer { translationX = prevNudge.value }
            )
        }

        Box(
            modifier = Modifier.size(78.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isBuffering) {
                CircularProgressIndicator(
                    color = palette.accent,
                    trackColor = Color.Transparent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(78.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .graphicsLayer {
                        scaleX = playScale
                        scaleY = playScale
                    }
                    .shadow(elevation = 14.dp, shape = CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(
                        interactionSource = playInteraction,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (fadeIn(tween(120)) + scaleIn(initialScale = 0.78f)) togetherWith
                            (fadeOut(tween(100)) + scaleOut(targetScale = 0.78f))
                    },
                    label = "fullPlayPauseMorph"
                ) { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Lecture",
                        tint = palette.bg,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }
        }

        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    nextNudge.snapTo(18f)
                    nextNudge.animateTo(0f, animationSpec = spring(dampingRatio = 0.56f, stiffness = 520f))
                }
                onNext()
            },
            modifier = Modifier.size(56.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Suivant",
                tint = palette.textPrimary,
                modifier = Modifier
                    .size(38.dp)
                    .graphicsLayer { translationX = nextNudge.value }
            )
        }

        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCycleRepeat()
            },
            modifier = Modifier.size(52.dp)
        ) {
            val icon = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
            val active = repeatMode != RepeatMode.OFF
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = icon,
                    contentDescription = "Répéter",
                    tint = if (active) palette.accentLight else palette.textMuted,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (active) palette.accentLight else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun FullPlayerLyricsSection(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    clockState: StateFlow<PlaybackClockState>,
    palette: ZSPalette,
    onSeek: (Double) -> Unit
) {
    val clock by clockState.collectAsState()
    LyricsPanel(
        lyrics = lyrics,
        isLoading = isLoading,
        currentSec = clock.currentTimeSec,
        palette = palette,
        onSeek = onSeek
    )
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
