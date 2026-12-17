package app.zsound.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.model.CollectionItem
import app.zsound.android.model.DiscographyHelper
import app.zsound.android.model.ReleaseBadge
import app.zsound.android.model.ReleaseRadarItem
import app.zsound.android.model.sizedThumb
import app.zsound.android.ui.components.ShimmerBox
import app.zsound.android.ui.theme.ZSPalette
import app.zsound.android.ui.viewmodel.ReleaseRadarUiState
import coil.compose.AsyncImage
import java.util.Calendar

@Composable
fun ReleaseRadarSection(
    radarState: ReleaseRadarUiState,
    palette: ZSPalette,
    onOpenAll: () -> Unit,
    onOpenDrop: (CollectionItem) -> Unit
) {
    if (radarState.items.isEmpty() && !radarState.isLoading) return
    val isFriday = remember { Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isFriday) "Sorties du vendredi" else "Radar des sorties",
                        color = palette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (isFriday) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "NOUVEAU",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.accent)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "Singles, albums et feats de tes artistes suivis",
                    color = palette.textMuted,
                    fontSize = 12.5.sp
                )
            }
            if (radarState.items.isNotEmpty()) {
                Text(
                    text = "Tout voir",
                    color = palette.accentLight,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenAll)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (radarState.isLoading && radarState.items.isEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(4, key = { "rad_skel_$it" }) {
                    ShimmerBox(palette = palette, cornerRadius = 12.dp, modifier = Modifier.width(148.dp).height(184.dp))
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(radarState.items.take(12), key = { it.id }) { drop ->
                    RadarCard(drop = drop, palette = palette, onClick = { onOpenDrop(drop.collection) })
                }
            }
        }
    }
}

@Composable
private fun RadarCard(
    drop: ReleaseRadarItem,
    palette: ZSPalette,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.cardFillStrong)
        ) {
            AsyncImage(
                model = sizedThumb(drop.collection.thumbnail, 340),
                contentDescription = drop.collection.zsDisplayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val badgeLabel = drop.badge.label
            if (!badgeLabel.isNullOrBlank()) {
                Text(
                    text = badgeLabel,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(if (drop.badge == ReleaseBadge.TODAY) palette.accent else Color.Black.copy(alpha = 0.78f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = drop.collection.zsDisplayTitle,
            color = palette.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val relDate = DiscographyHelper.relativeDateLabel(drop.releaseDateMs, drop.releaseYear)
        Text(
            text = if (relDate.isBlank()) drop.artistName else "${drop.artistName} · $relDate",
            color = palette.textMuted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReleaseRadarScreen(
    radarState: ReleaseRadarUiState,
    savedIds: Set<String> = emptySet(),
    bottomPadding: Dp,
    palette: ZSPalette,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlayCollection: (CollectionItem) -> Unit = {},
    onToggleSave: (CollectionItem) -> Unit = {},
    onOpenCollection: (CollectionItem) -> Unit,
    onOpenArtist: (String, String) -> Unit
) {
    val isFriday = remember { Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                TopBackBar(
                    title = if (isFriday) "Sorties du vendredi" else "Radar des sorties",
                    palette = palette,
                    onBack = onBack
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Actualiser", tint = palette.accentLight)
            }
        }

        PullToRefreshBox(
            isRefreshing = radarState.isLoading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "radar_desc") {
                    Text(
                        text = "Les dernières sorties de tes artistes suivis et favoris, classées du plus récent au plus ancien.",
                        color = palette.textMuted,
                        fontSize = 13.5.sp
                    )
                }

                if (radarState.isLoading && radarState.items.isEmpty()) {
                    items(6, key = { "rd_skel_$it" }) {
                        ShimmerBox(palette = palette, cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth().height(76.dp))
                    }
                } else if (radarState.items.isEmpty()) {
                    item(key = "radar_empty") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.LibraryMusic, null, tint = palette.accentLight, modifier = Modifier.size(40.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Aucune sortie récente détectée", color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Suis des artistes ou écoute quelques titres pour alimenter ton Radar des sorties.",
                                color = palette.textMuted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(radarState.items, key = { it.id }) { drop ->
                        var menuOpen by remember(drop.id) { mutableStateOf(false) }
                        val relDate = DiscographyHelper.relativeDateLabel(drop.releaseDateMs, drop.releaseYear)
                        val metaLine = listOf(drop.artistName, drop.resolvedReleaseType, relDate)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        val isSaved = savedIds.contains(drop.collection.id)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.cardFill)
                                .border(0.8.dp, palette.edge, RoundedCornerShape(14.dp))
                                .clickable { onOpenCollection(drop.collection) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = sizedThumb(drop.collection.thumbnail, 200),
                                contentDescription = drop.collection.zsDisplayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.cardFillStrong)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val badge = drop.badge.label
                                if (!badge.isNullOrBlank()) {
                                    Text(
                                        text = badge,
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (drop.badge == ReleaseBadge.TODAY) palette.accent else palette.cardFillStrong)
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                }
                                Text(
                                    text = drop.collection.zsDisplayTitle,
                                    color = palette.textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaLine,
                                    color = palette.textMuted,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent.copy(alpha = 0.18f))
                                    .clickable { onPlayCollection(drop.collection) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = "Lire",
                                    tint = palette.accentLight,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Options", tint = palette.textMuted)
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    containerColor = palette.surface
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Ouvrir ${drop.resolvedReleaseType}", color = palette.textPrimary) },
                                        onClick = {
                                            menuOpen = false
                                            onOpenCollection(drop.collection)
                                        }
                                    )
                                    if (drop.artistId.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = { Text("Voir l'artiste", color = palette.textPrimary) },
                                            onClick = {
                                                menuOpen = false
                                                onOpenArtist(drop.artistId, drop.artistName)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (isSaved) "Retirer de la bibliothèque" else "Sauvegarder",
                                                color = palette.textPrimary
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onToggleSave(drop.collection)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
