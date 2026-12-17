package app.zsound.android.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import app.zsound.android.model.LocalPlaylist
import app.zsound.android.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

@Immutable
@Serializable
data class ImportedTrackSpec(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String = "",
    val durationSeconds: Int? = null
)

@Immutable
data class ImportedPlaylistDraft(
    val name: String,
    val sourceLabel: String,
    val tracks: List<ImportedTrackSpec>
)

@Immutable
data class PlaylistImportProgress(
    val current: Int,
    val total: Int,
    val matchedCount: Int,
    val unmatchedCount: Int,
    val currentTitle: String
)

@Immutable
data class PlaylistImportReport(
    val playlistId: String?,
    val playlistName: String,
    val sourceLabel: String,
    val matched: List<Track>,
    val unmatched: List<ImportedTrackSpec>
)

@Serializable
data class ZsoundExportBundle(
    val app: String = "Zsound",
    val schemaVersion: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val playlists: List<LocalPlaylist>,
    val likes: List<Track> = emptyList()
)

enum class PlaylistProvider(val label: String) {
    SPOTIFY("Spotify"),
    APPLE_MUSIC("Apple Music"),
    DEEZER("Deezer")
}

object PlaylistTransferParser {
    private val jsonCodec = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun parseCSV(rawText: String, defaultName: String = "Playlist importée"): ImportedPlaylistDraft {
        val text = rawText.removePrefix("\uFEFF")
        val rows = parseCSVRows(text)
        if (rows.isEmpty()) return ImportedPlaylistDraft(defaultName, "CSV", emptyList())

        val headers = rows[0].map { it.trim().lowercase(Locale.ROOT).replace("_", " ") }
        val titleCol = firstMatchingColumn(headers, listOf(
            "track name", "title", "song", "song name", "name", "titre", "nom du morceau", "track"
        ))
        val artistCol = firstMatchingColumn(headers, listOf(
            "artist name(s)", "artist name", "artist", "artists", "artiste", "artistes", "track artist"
        ))
        val durMsCol = firstMatchingColumn(headers, listOf("duration (ms)", "duration ms", "duration_ms"))
        val durSecCol = firstMatchingColumn(headers, listOf("duration", "duration (s)", "length", "durée", "duree"))

        val hasHeader = titleCol != null
        val startRow = if (hasHeader) 1 else 0
        val tIdx = titleCol ?: 0
        val aIdx = artistCol ?: if (rows[0].size > 1) 1 else -1

        val specs = mutableListOf<ImportedTrackSpec>()
        for (r in startRow until rows.size) {
            val row = rows[r]
            if (tIdx !in row.indices) continue
            val rawTitle = row[tIdx].trim()
            if (rawTitle.isEmpty()) continue
            val rawArtist = if (aIdx >= 0 && aIdx in row.indices) row[aIdx].trim() else ""

            val durSec = when {
                durMsCol != null && durMsCol in row.indices -> {
                    row[durMsCol].trim().toIntOrNull()?.takeIf { it > 0 }?.let { (it / 1000).coerceAtLeast(1) }
                }
                durSecCol != null && durSecCol in row.indices -> parseFlexibleDuration(row[durSecCol])
                else -> null
            }
            specs.add(ImportedTrackSpec(title = rawTitle, artist = rawArtist, durationSeconds = durSec))
        }
        return ImportedPlaylistDraft(defaultName, "CSV", specs)
    }

    private fun firstMatchingColumn(headers: List<String>, candidates: List<String>): Int? {
        for (c in candidates) {
            val exact = headers.indexOf(c)
            if (exact >= 0) return exact
        }
        for (c in candidates) {
            val partial = headers.indexOfFirst { it.contains(c) }
            if (partial >= 0) return partial
        }
        return null
    }

    private fun parseCSVRows(text: String): List<List<String>> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delim = if (countOutsideQuotes(firstLine, ';') > countOutsideQuotes(firstLine, ',')) ';' else ','

        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    }
                    inQuotes = !inQuotes
                }
                ch == delim && !inQuotes -> {
                    currentRow.add(field.toString())
                    field.setLength(0)
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        currentRow.add(field.toString())
        if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
        return rows
    }

    private fun countOutsideQuotes(s: String, target: Char): Int {
        var inQuotes = false
        var count = 0
        for (c in s) {
            if (c == '"') inQuotes = !inQuotes
            else if (c == target && !inQuotes) count++
        }
        return count
    }

    fun parseM3U(rawText: String, defaultName: String = "Playlist M3U"): ImportedPlaylistDraft {
        val text = rawText.removePrefix("\uFEFF")
        var playlistName = defaultName
        var pendingDur: Int? = null
        var pendingInfo: String? = null
        val specs = mutableListOf<ImportedTrackSpec>()

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#PLAYLIST:")) {
                val n = line.removePrefix("#PLAYLIST:").trim()
                if (n.isNotEmpty()) playlistName = n
                continue
            }
            if (line.startsWith("#EXTINF:")) {
                val rest = line.removePrefix("#EXTINF:")
                val comma = rest.indexOf(',')
                if (comma >= 0) {
                    pendingDur = rest.substring(0, comma).trim().toIntOrNull()?.takeIf { it > 0 }
                    pendingInfo = rest.substring(comma + 1).trim()
                } else {
                    pendingInfo = rest.trim()
                }
                continue
            }
            if (line.startsWith("#")) continue

            val fallbackName = line.substringAfterLast('/').substringBeforeLast('.').ifEmpty { line }
            val candidate = pendingInfo ?: fallbackName
            val (artist, title) = splitArtistTitle(candidate)
            if (title.isNotEmpty()) {
                specs.add(ImportedTrackSpec(title = title, artist = artist, durationSeconds = pendingDur))
            }
            pendingDur = null
            pendingInfo = null
        }

        pendingInfo?.takeIf { it.isNotBlank() }?.let { trailing ->
            val (artist, title) = splitArtistTitle(trailing)
            if (title.isNotEmpty()) {
                specs.add(ImportedTrackSpec(title = title, artist = artist, durationSeconds = pendingDur))
            }
        }
        return ImportedPlaylistDraft(playlistName, "M3U", specs)
    }

    fun parseJSON(rawText: String, defaultName: String = "Playlist JSON"): List<ImportedPlaylistDraft> {
        runCatching { jsonCodec.decodeFromString<ZsoundExportBundle>(rawText) }.getOrNull()?.let { bundle ->
            val drafts = mutableListOf<ImportedPlaylistDraft>()
            if (bundle.likes.isNotEmpty()) {
                drafts.add(
                    ImportedPlaylistDraft(
                        name = "Titres likés",
                        sourceLabel = "Zsound JSON",
                        tracks = bundle.likes.map {
                            ImportedTrackSpec(title = it.title, artist = it.artist, durationSeconds = it.seconds.takeIf { s -> s > 0 })
                        }
                    )
                )
            }
            for (pl in bundle.playlists) {
                val specs = pl.tracks.map {
                    ImportedTrackSpec(title = it.title, artist = it.artist, durationSeconds = it.seconds.takeIf { s -> s > 0 })
                }
                if (specs.isNotEmpty()) drafts.add(ImportedPlaylistDraft(pl.title, "Zsound JSON", specs))
            }
            return drafts
        }
        runCatching { jsonCodec.decodeFromString<LocalPlaylist>(rawText) }.getOrNull()?.let { pl ->
            val specs = pl.tracks.map {
                ImportedTrackSpec(title = it.title, artist = it.artist, durationSeconds = it.seconds.takeIf { s -> s > 0 })
            }
            return if (specs.isEmpty()) emptyList() else listOf(ImportedPlaylistDraft(pl.title, "JSON", specs))
        }

        val trimmed = rawText.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
            val arr = obj.optJSONArray("playlists")
            if (arr != null) {
                return buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { parseJsonPlaylistObj(it, defaultName)?.let(::add) }
                    }
                }
            }
            return listOfNotNull(parseJsonPlaylistObj(obj, defaultName))
        } else if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            val specs = buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { parseJsonTrackObj(it)?.let(::add) }
                }
            }
            return if (specs.isEmpty()) emptyList() else listOf(ImportedPlaylistDraft(defaultName, "JSON", specs))
        }
        return emptyList()
    }

    private fun parseJsonPlaylistObj(obj: JSONObject, defaultName: String): ImportedPlaylistDraft? {
        val name = obj.optString("title").ifBlank { obj.optString("name").ifBlank { defaultName } }
        val arr = obj.optJSONArray("tracks") ?: obj.optJSONArray("items") ?: return null
        val specs = mutableListOf<ImportedTrackSpec>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val inner = item.optJSONObject("track") ?: item
            parseJsonTrackObj(inner)?.let(specs::add)
        }
        return if (specs.isEmpty()) null else ImportedPlaylistDraft(name, "JSON", specs)
    }

    private fun parseJsonTrackObj(obj: JSONObject): ImportedTrackSpec? {
        val title = obj.optString("title")
            .ifBlank { obj.optString("trackName") }
            .ifBlank { obj.optString("name") }
            .trim()
        if (title.isEmpty()) return null

        var artist = obj.optString("artist")
            .ifBlank { obj.optString("artistName") }
            .trim()
        if (artist.isEmpty()) {
            val arr = obj.optJSONArray("artists")
            if (arr != null) {
                val names = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i)
                    when (elem) {
                        is JSONObject -> elem.optString("name").takeIf { it.isNotBlank() }?.let(names::add)
                        is String -> if (elem.isNotBlank()) names.add(elem)
                    }
                }
                artist = names.joinToString(", ")
            }
        }
        val dur = when {
            obj.optInt("seconds", 0) > 0 -> obj.optInt("seconds")
            obj.optInt("duration_ms", 0) > 0 -> obj.optInt("duration_ms") / 1000
            obj.optInt("duration", 0) > 0 -> obj.optInt("duration").let { if (it > 10000) it / 1000 else it }
            else -> null
        }
        return ImportedTrackSpec(title = title, artist = artist, durationSeconds = dur)
    }

    fun parseFileText(rawText: String, fileName: String): List<ImportedPlaylistDraft> {
        val lower = fileName.lowercase(Locale.ROOT)
        val baseName = fileName.substringBeforeLast('.').ifBlank { "Playlist importée" }
        return when {
            lower.endsWith(".json") -> parseJSON(rawText, baseName)
            lower.endsWith(".m3u") || lower.endsWith(".m3u8") -> listOf(parseM3U(rawText, baseName)).filter { it.tracks.isNotEmpty() }
            else -> listOf(parseCSV(rawText, baseName)).filter { it.tracks.isNotEmpty() }
        }
    }

    fun splitArtistTitle(line: String): Pair<String, String> {
        for (sep in listOf(" — ", " – ", " - ")) {
            val idx = line.indexOf(sep)
            if (idx > 0 && idx + sep.length < line.length) {
                val left = line.substring(0, idx).trim()
                val right = line.substring(idx + sep.length).trim()
                if (left.isNotEmpty() && right.isNotEmpty()) return left to right
            }
        }
        return "" to line.trim()
    }

    private fun parseFlexibleDuration(raw: String): Int? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        if (clean.contains(":")) {
            val parts = clean.split(":")
            if (parts.size == 2 || parts.size == 3) {
                var tot = 0
                for (p in parts) {
                    val v = p.toIntOrNull() ?: return null
                    tot = tot * 60 + v
                }
                return tot.takeIf { it > 0 }
            }
        }
        return clean.toIntOrNull()?.takeIf { it > 0 }?.let { if (it > 10000) it / 1000 else it }
    }
}

object PlaylistLinkImporter {
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36"

    fun detectProviderAndId(rawUrl: String): Triple<PlaylistProvider, String, String>? {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return null
        val uri = runCatching { Uri.parse(clean) }.getOrNull()
        val host = uri?.host?.lowercase(Locale.ROOT)
            ?: Regex("https?://([^/]+)", RegexOption.IGNORE_CASE).find(clean)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
            ?: return null
        val path = uri?.path ?: clean.substringAfter(host, "")

        return when {
            host.contains("spotify.com") -> {
                val parts = path.split('/').filter { it.isNotEmpty() }
                val idx = parts.indexOf("playlist")
                if (idx >= 0 && idx + 1 < parts.size) {
                    Triple(PlaylistProvider.SPOTIFY, parts[idx + 1].substringBefore("?"), clean)
                } else null
            }
            host.contains("deezer") -> {
                val parts = path.split('/').filter { it.isNotEmpty() }
                val idx = parts.indexOf("playlist")
                when {
                    idx >= 0 && idx + 1 < parts.size -> Triple(PlaylistProvider.DEEZER, parts[idx + 1].substringBefore("?"), clean)
                    host.contains("deezer.page.link") || host.contains("link.deezer.com") -> Triple(PlaylistProvider.DEEZER, "short", clean)
                    else -> null
                }
            }
            host.contains("music.apple.com") && path.contains("/playlist/") -> {
                Triple(PlaylistProvider.APPLE_MUSIC, path.substringAfterLast('/'), clean)
            }
            else -> null
        }
    }

    suspend fun importFromUrl(rawUrl: String): ImportedPlaylistDraft = withContext(Dispatchers.IO) {
        val clean = rawUrl.trim()
        require(clean.isNotEmpty()) { "Colle un lien public valide." }
        val (provider, id, _) = detectProviderAndId(clean)
            ?: throw IllegalArgumentException("Lien non reconnu. Utilise une playlist publique Spotify, Apple Music ou Deezer.")

        when (provider) {
            PlaylistProvider.DEEZER -> fetchDeezer(id, clean)
            PlaylistProvider.SPOTIFY -> fetchSpotifyEmbed(id)
            PlaylistProvider.APPLE_MUSIC -> fetchAppleMusic(clean)
        }
    }

    private fun fetchDeezer(id: String, rawUrl: String): ImportedPlaylistDraft {
        var playlistId = id
        if (playlistId == "short") {
            val req = Request.Builder().url(rawUrl).header("User-Agent", WEB_UA).build()
            YouTubeClient.okHttp.newCall(req).execute().use { res ->
                val resolved = res.request.url.toString()
                detectProviderAndId(resolved)?.takeIf { it.second != "short" }?.let { playlistId = it.second }
            }
        }
        val req = Request.Builder().url("https://api.deezer.com/playlist/$playlistId?limit=100").build()
        val body = YouTubeClient.okHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Impossible de charger la playlist Deezer.")
            res.body?.string().orEmpty()
        }
        val json = JSONObject(body)
        json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotEmpty() }?.let {
            throw IllegalStateException("Deezer : $it")
        }
        val title = json.optString("title").ifBlank { "Playlist Deezer" }
        val arr = json.optJSONObject("tracks")?.optJSONArray("data") ?: JSONArray()
        val specs = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val t = item.optString("title").ifBlank { item.optString("title_short") }
                val a = item.optJSONObject("artist")?.optString("name").orEmpty()
                val dur = item.optInt("duration", 0).takeIf { it > 0 }
                if (t.isNotBlank()) add(ImportedTrackSpec(title = t, artist = a, durationSeconds = dur))
            }
        }
        if (specs.isEmpty()) throw IllegalStateException("Aucun titre trouvé dans cette playlist Deezer.")
        return ImportedPlaylistDraft(title, "Deezer", specs)
    }

    private fun fetchSpotifyEmbed(playlistId: String): ImportedPlaylistDraft {
        val req = Request.Builder()
            .url("https://open.spotify.com/embed/playlist/$playlistId")
            .header("User-Agent", WEB_UA)
            .build()
        val html = YouTubeClient.okHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Playlist Spotify inaccessible ou privée.")
            res.body?.string().orEmpty()
        }
        val jsonStr = extractScriptById(html, "__NEXT_DATA__")
            ?: throw IllegalStateException("Aucun titre trouvé dans cette playlist Spotify.")
        val root = JSONObject(jsonStr)
        val entity = root.optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity")
            ?: throw IllegalStateException("Aucun titre trouvé dans cette playlist Spotify.")
        val name = entity.optString("name").ifBlank { entity.optString("title").ifBlank { "Playlist Spotify" } }
        val list = entity.optJSONArray("trackList") ?: JSONArray()
        val specs = buildList {
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val title = item.optString("title")
                val artist = item.optString("subtitle")
                val dur = item.optInt("duration", 0).takeIf { it > 0 }?.let { it / 1000 }
                if (title.isNotBlank()) add(ImportedTrackSpec(title = title, artist = artist, durationSeconds = dur))
            }
        }
        if (specs.isEmpty()) throw IllegalStateException("Aucun titre trouvé dans cette playlist Spotify.")
        return ImportedPlaylistDraft(name, "Spotify", specs)
    }

    private fun fetchAppleMusic(rawUrl: String): ImportedPlaylistDraft {
        val req = Request.Builder()
            .url(rawUrl)
            .header("User-Agent", WEB_UA)
            .header("Accept-Language", "fr-FR,fr;q=0.9")
            .build()
        val html = YouTubeClient.okHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Playlist Apple Music inaccessible ou privée.")
            res.body?.string().orEmpty()
        }
        val blocks = extractScriptBlocksByType(html, "application/ld+json")
        for (block in blocks) {
            val json = runCatching { JSONObject(block) }.getOrNull() ?: continue
            val tracks = json.optJSONArray("track") ?: continue
            if (tracks.length() == 0) continue
            val title = json.optString("name").ifBlank { "Playlist Apple Music" }
            val specs = buildList {
                for (i in 0 until tracks.length()) {
                    val item = tracks.optJSONObject(i) ?: continue
                    val t = item.optString("name")
                    val a = item.optJSONArray("byArtist")?.optJSONObject(0)?.optString("name")
                        ?: item.optJSONObject("byArtist")?.optString("name")
                        ?: ""
                    val dur = parseIsoDuration(item.optString("duration"))
                    if (t.isNotBlank()) add(ImportedTrackSpec(title = t, artist = a, durationSeconds = dur))
                }
            }
            if (specs.isNotEmpty()) return ImportedPlaylistDraft(title, "Apple Music", specs)
        }
        throw IllegalStateException("Aucun titre trouvé dans cette playlist Apple Music.")
    }

    private fun extractScriptById(html: String, id: String): String? {
        val marker = "id=\"$id\""
        val mIdx = html.indexOf(marker)
        if (mIdx < 0) return null
        val gt = html.indexOf('>', mIdx)
        if (gt < 0) return null
        val end = html.indexOf("</script>", gt + 1)
        if (end < 0) return null
        return html.substring(gt + 1, end)
    }

    private fun extractScriptBlocksByType(html: String, mime: String): List<String> {
        val out = mutableListOf<String>()
        var cursor = 0
        while (true) {
            val idx = html.indexOf(mime, cursor)
            if (idx < 0) break
            val gt = html.indexOf('>', idx)
            if (gt < 0) break
            val end = html.indexOf("</script>", gt + 1)
            if (end < 0) break
            out.add(html.substring(gt + 1, end))
            cursor = end + 9
        }
        return out
    }

    fun parseIsoDuration(raw: String?): Int? {
        val s = raw?.uppercase(Locale.ROOT)?.takeIf { it.startsWith("P") } ?: return null
        var total = 0
        val num = StringBuilder()
        for (ch in s) {
            if (ch.isDigit()) {
                num.append(ch)
            } else {
                val valInt = num.toString().toIntOrNull()
                num.setLength(0)
                if (valInt != null) {
                    when (ch) {
                        'H' -> total += valInt * 3600
                        'M' -> total += valInt * 60
                        'S' -> total += valInt
                    }
                }
            }
        }
        return total.takeIf { it > 0 }
    }
}

object PlaylistMatcher {
    suspend fun matchTracks(
        draft: ImportedPlaylistDraft,
        onProgress: suspend (PlaylistImportProgress) -> Unit
    ): PlaylistImportReport {
        val total = draft.tracks.size
        val matched = mutableListOf<Track>()
        val unmatched = mutableListOf<ImportedTrackSpec>()

        for ((idx, spec) in draft.tracks.withIndex()) {
            coroutineContext.ensureActive()
            onProgress(
                PlaylistImportProgress(
                    current = idx + 1,
                    total = total,
                    matchedCount = matched.size,
                    unmatchedCount = unmatched.size,
                    currentTitle = spec.title
                )
            )
            val query = if (spec.artist.isBlank()) spec.title else "${spec.title} ${spec.artist}"
            val hit = findBestMatch(spec, query)
            if (hit != null) matched.add(hit) else unmatched.add(spec)
        }
        return PlaylistImportReport(null, draft.name, draft.sourceLabel, matched, unmatched)
    }

    private suspend fun findBestMatch(spec: ImportedTrackSpec, query: String): Track? {
        val candidates = runCatching { YouTubeClient.search(query) }.getOrNull().orEmpty()
        if (candidates.isEmpty()) return null
        val targetTitle = norm(spec.title)
        val targetArtist = norm(spec.artist)
        var bestScore = Double.NEGATIVE_INFINITY
        var bestTrack: Track? = null

        for ((idx, cand) in candidates.take(6).withIndex()) {
            val cTitle = norm(cand.title)
            val cArtist = norm(cand.artist)
            var score = (6 - idx) * 0.4
            score += when {
                cTitle == targetTitle -> 6.0
                cTitle.contains(targetTitle) || targetTitle.contains(cTitle) -> 3.2
                else -> targetTitle.split(' ').toSet().intersect(cTitle.split(' ').toSet()).size * 1.1
            }
            if (targetArtist.isNotEmpty()) {
                val primary = targetArtist.substringBefore(',').trim()
                if (cArtist.contains(primary) || primary.contains(cArtist)) score += 4.5
            }
            val tDur = spec.durationSeconds
            if (tDur != null && tDur > 0 && cand.seconds > 0) {
                val diff = abs(tDur - cand.seconds)
                score += when {
                    diff <= 5 -> 2.0
                    diff <= 15 -> 1.0
                    diff > 45 -> -2.0
                    else -> 0.0
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestTrack = cand
            }
        }
        return bestTrack
    }

    private fun norm(s: String): String {
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD).replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return nfd.lowercase(Locale.ROOT)
            .replace("feat.", "")
            .replace("ft.", "")
            .trim()
    }
}

object PlaylistExporter {
    private val jsonCodec = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encodeJson(playlists: List<LocalPlaylist>, likes: List<Track>): String =
        jsonCodec.encodeToString(ZsoundExportBundle(playlists = playlists, likes = likes))

    fun encodeM3U(playlists: List<LocalPlaylist>, likes: List<Track>): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#PLAYLIST:Zsound Bibliothèque")
        val combined = buildList {
            if (likes.isNotEmpty()) add(LocalPlaylist(id = "zs-likes", title = "Titres likés", tracks = likes))
            addAll(playlists)
        }
        for (pl in combined) {
            if (pl.tracks.isEmpty()) continue
            appendLine("#PLAYLIST:${pl.title}")
            for (t in pl.tracks) {
                appendLine("#EXTINF:${t.seconds},${t.artist} - ${t.title}")
                appendLine("https://music.youtube.com/watch?v=${t.id}")
            }
        }
    }

    fun exportToShareUri(context: Context, playlists: List<LocalPlaylist>, likes: List<Track>, asJson: Boolean): Uri {
        val dir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
        val fileName = if (asJson) "Zsound-Playlists.json" else "Zsound-Playlists.m3u"
        val out = File(dir, fileName)
        val content = if (asJson) encodeJson(playlists, likes) else encodeM3U(playlists, likes)
        out.writeText(content)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
    }
}
