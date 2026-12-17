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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.data.LibraryPayload
import app.zsound.android.model.CollectionItem
import app.zsound.android.model.CollectionKind
import app.zsound.android.model.LocalPlaylist
import app.zsound.android.model.sizedThumb
import app.zsound.android.ui.theme.ZSPalette
import app.zsound.android.ui.viewmodel.LibraryFilter
import coil.compose.AsyncImage

@Composable
fun LibraryScreen(
    library: LibraryPayload,
    filter: LibraryFilter,
    bottomPadding: Dp,
    palette: ZSPalette,
    onFilterChange: (LibraryFilter) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenPlaylist: (LocalPlaylist) -> Unit,
    onOpenCollection: (CollectionItem) -> Unit
) {
    val savedPlaylists = library.saved.filter { it.kind == CollectionKind.PLAYLIST }
    val savedAlbums = library.saved.filter { it.kind == CollectionKind.ALBUM }
    val savedArtists = library.saved.filter { it.kind == CollectionKind.ARTIST }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Bibliothèque",
                color = palette.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onCreatePlaylist,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.cardFillStrong)
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Nouvelle playlist", tint = palette.textPrimary)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LibraryFilter.entries) { item ->
                val selected = item == filter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(item) },
                    label = { Text(item.label, fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.accent,
                        selectedLabelColor = Color.White,
                        containerColor = palette.cardFill,
                        labelColor = palette.textSecondary
                    ),
                    border = null,
                    shape = CircleShape
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp).let {
                PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding)
            },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filter == LibraryFilter.ALL || filter == LibraryFilter.PLAYLISTS) {
                item(key = "liked_tracks") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardFill)
                            .clickable(onClick = onOpenLiked)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(palette.accent, palette.violet)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Titres likés",
                                color = palette.textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Playlist · ${library.likes.size} titre${if (library.likes.size > 1) "s" else ""}",
                                color = palette.textMuted,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }

                items(library.playlists, key = { "lp_${it.id}" }) { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenPlaylist(pl) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val thumb = pl.tracks.firstOrNull()?.thumbnail
                        if (!thumb.isNullOrBlank()) {
                            AsyncImage(
                                model = sizedThumb(thumb, 180),
                                contentDescription = pl.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.cardFillStrong)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.cardFillStrong),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = palette.textMuted)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.title,
                                color = palette.textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Playlist · ${pl.tracks.size} titre${if (pl.tracks.size > 1) "s" else ""}",
                                color = palette.textMuted,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }

            val savedToShow = when (filter) {
                LibraryFilter.ALL -> library.saved
                LibraryFilter.PLAYLISTS -> savedPlaylists
                LibraryFilter.ALBUMS -> savedAlbums
                LibraryFilter.ARTISTS -> savedArtists
            }
            items(savedToShow, key = { "sv_${it.kind.name}_${it.id}" }) { col ->
                val isArtist = col.kind == CollectionKind.ARTIST
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenCollection(col) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = sizedThumb(col.thumbnail, 180),
                        contentDescription = col.zsDisplayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(if (isArtist) CircleShape else RoundedCornerShape(10.dp))
                            .background(palette.cardFillStrong)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = col.zsDisplayTitle,
                            color = palette.textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when (col.kind) {
                                CollectionKind.ARTIST -> "Artiste"
                                CollectionKind.ALBUM -> "Album"
                                CollectionKind.PLAYLIST -> "Playlist"
                            },
                            color = palette.textMuted,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }
    }
}
