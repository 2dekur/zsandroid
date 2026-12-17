package app.zsound.android.ui.components

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zsound.android.ui.theme.ZSPalette
import app.zsound.android.ui.viewmodel.PlaylistImportUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistTransferSheet(
    state: PlaylistImportUiState,
    palette: ZSPalette,
    onStartLinkImport: (String) -> Unit,
    onStartFileImport: (String, String) -> Unit,
    onCancelImport: () -> Unit,
    onResetReport: () -> Unit,
    onOpenImportedPlaylist: (String) -> Unit,
    onSearchMissingTrack: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var tabIdx by remember { mutableIntStateOf(0) }
    var linkInput by remember { mutableStateOf("") }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        var name = "playlist.csv"
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
            }
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (text.isNotBlank()) onStartFileImport(text, name)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.surface,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Importer une playlist",
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            TabRow(
                selectedTabIndex = tabIdx,
                containerColor = palette.cardFill,
                contentColor = palette.accentLight,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = tabIdx == 0,
                    enabled = !state.isWorking,
                    onClick = { tabIdx = 0 },
                    text = { Text("Lien public", fontWeight = FontWeight.SemiBold) }
                )
                Tab(
                    selected = tabIdx == 1,
                    enabled = !state.isWorking,
                    onClick = { tabIdx = 1 },
                    text = { Text("Fichier", fontWeight = FontWeight.SemiBold) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            when {
                state.report != null -> {
                    val rep = state.report
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardFill)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rep.playlistName, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${rep.matched.size} titre${if (rep.matched.size > 1) "s" else ""} ajouté${if (rep.matched.size > 1) "s" else ""} (${rep.sourceLabel})",
                                color = palette.accentLight,
                                fontSize = 12.5.sp
                            )
                        }
                    }

                    if (!rep.playlistId.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onOpenImportedPlaylist(rep.playlistId) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Ouvrir la playlist", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (rep.unmatched.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Titres introuvables (${rep.unmatched.size})",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Appuie sur Rechercher pour retrouver un titre manuellement.",
                            color = palette.textMuted,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(rep.unmatched, key = { it.id }) { spec ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.cardFill)
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(spec.title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (spec.artist.isNotBlank()) {
                                            Text(spec.artist, color = palette.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            val q = if (spec.artist.isBlank()) spec.title else "${spec.title} ${spec.artist}"
                                            onSearchMissingTrack(q)
                                        }
                                    ) {
                                        Text("Rechercher", color = palette.accentLight, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(onClick = { linkInput = ""; onResetReport() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Importer une autre playlist", color = palette.accentLight, fontWeight = FontWeight.SemiBold)
                    }
                }

                state.isWorking -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardFill)
                            .padding(16.dp)
                    ) {
                        Text(
                            text = state.statusText.ifBlank { "Importation en cours…" },
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val prog = state.progress
                        if (prog != null && prog.total > 0) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { (prog.current.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().clip(CircleShape),
                                color = palette.accent,
                                trackColor = palette.cardFillStrong
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text("${prog.current} / ${prog.total} titres", color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("${prog.matchedCount} trouvés · ${prog.unmatchedCount} introuvables", color = palette.textMuted, fontSize = 12.sp)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Recherche : ${prog.currentTitle}", color = palette.accentLight, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = onCancelImport) {
                            Text("Annuler", color = Color(0xFFFF6B6B), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                else -> {
                    if (tabIdx == 0) {
                        Text("Spotify, Apple Music ou Deezer (playlist publique)", color = palette.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("100 % local, aucun compte requis. Colle l'URL publique de ta playlist.", color = palette.textMuted, fontSize = 12.5.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = linkInput,
                            onValueChange = { linkInput = it },
                            placeholder = { Text("https://open.spotify.com/playlist/...", color = palette.textMuted) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedBorderColor = palette.accentLight,
                                unfocusedBorderColor = palette.edge
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onStartLinkImport(linkInput) },
                            enabled = linkInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Icon(Icons.Filled.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Importer", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text("Formats supportés : .csv, .m3u, .m3u8, .json", color = palette.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Compatible Exportify (Spotify), TuneMyMusic, Apple Music, Deezer et Zsound.", color = palette.textMuted, fontSize = 12.5.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.cardFill)
                                .border(1.dp, palette.accentLight.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .clickable { fileLauncher.launch(arrayOf("*/*")) }
                                .padding(vertical = 26.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.UploadFile, null, tint = palette.accentLight, modifier = Modifier.size(34.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Choisir un fichier sur l'appareil", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("CSV · M3U / M3U8 · JSON", color = palette.textMuted, fontSize = 12.sp)
                            }
                        }
                    }

                    if (!state.errorText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFF59E0B).copy(alpha = 0.16f))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Warning, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(state.errorText, color = palette.textPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
