package app.zsound.android.ui.components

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.model.CollectionItem
import app.zsound.android.model.CollectionKind
import app.zsound.android.model.Shelf
import app.zsound.android.model.Track
import app.zsound.android.model.ZSEditorial
import app.zsound.android.model.formatTime
import app.zsound.android.model.sizedThumb
import app.zsound.android.ui.theme.ZSPalette
import app.zsound.android.ui.theme.ZsoundLogoMark
import coil.compose.AsyncImage

/**
 * Editorial cards keep ONLY the top-left blue Z badge (with subtle 1.07x crop zoom)
 * and render the harmonized title strictly beneath the artwork (no duplicate overlay text).
 */
@Composable
fun CollectionCard(
    item: CollectionItem,
    palette: ZSPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isArtist = item.kind == CollectionKind.ARTIST
    val isEditorial = item.isEditorialZS
    Column(
        modifier = modifier
            .width(152.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(if (isArtist) CircleShape else RoundedCornerShape(14.dp))
                .background(palette.cardFillStrong)
        ) {
            AsyncImage(
                model = sizedThumb(item.thumbnail, 420),
                contentDescription = item.zsDisplayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (isEditorial) {
                            scaleX = 1.07f
                            scaleY = 1.07f
                        }
                    }
            )
            if (isEditorial) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent)
                            )
                        )
                )
                ZsoundLogoMark(
                    size = 24.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(9.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = item.zsDisplayTitle,
            color = palette.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
        if (item.displaySubtitle.isNotBlank()) {
            Text(
                text = item.displaySubtitle,
                color = palette.textMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun TrackCard(
    track: Track,
    isActive: Boolean,
    palette: ZSPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(152.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.cardFillStrong)
        ) {
            AsyncImage(
                model = sizedThumb(track.thumbnail, 420),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(palette.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = track.title,
            color = if (isActive) palette.accentLight else palette.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = palette.textMuted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun TrackRow(
    track: Track,
    indexLabel: String? = null,
    isActive: Boolean,
    isLiked: Boolean,
    palette: ZSPalette,
    onPlay: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) palette.accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPlay()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (indexLabel != null) {
            Text(
                text = indexLabel,
                color = if (isActive) palette.accentLight else palette.textMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(24.dp),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        AsyncImage(
            model = sizedThumb(track.thumbnail, 180),
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(palette.cardFillStrong)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isActive) palette.accentLight else palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLiked) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = palette.accentLight,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                val sub = buildString {
                    append(track.artist)
                    if (track.seconds > 0) {
                        append(" · ")
                        append(formatTime(track.seconds.toDouble()))
                    }
                }
                Text(
                    text = sub,
                    color = palette.textMuted,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onMore()
            }
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "Options",
                tint = palette.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ShelfSection(
    shelf: Shelf,
    currentTrackId: String?,
    palette: ZSPalette,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    onCollectionClick: (CollectionItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val displayTitle = ZSEditorial.brandShelfTitle(shelf.title)
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = displayTitle,
            color = palette.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(shelf.tracks, key = { idx, it -> "tr_${idx}_${it.id}" }) { _, track ->
                TrackCard(
                    track = track,
                    isActive = track.id == currentTrackId,
                    palette = palette,
                    onClick = { onTrackClick(track, shelf.tracks, displayTitle) }
                )
            }
            itemsIndexed(shelf.collections, key = { idx, it -> "col_${idx}_${it.id}" }) { _, col ->
                CollectionCard(
                    item = col,
                    palette = palette,
                    onClick = { onCollectionClick(col) }
                )
            }
        }
    }
}
