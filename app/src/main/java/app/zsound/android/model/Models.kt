package app.zsound.android.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
enum class CollectionKind {
    ALBUM,
    PLAYLIST,
    ARTIST,
    MOOD,
    LOCAL,
    LIKED,
    RECENT,
    MIX,
    SEARCH,
    RADIO,
    SHELF,
    DOWNLOADS;

    val labelFR: String
        get() = when (this) {
            ALBUM -> "Album"
            PLAYLIST -> "Playlist"
            ARTIST -> "Artiste"
            MOOD -> "Genre"
            LOCAL -> "Ta playlist"
            LIKED -> "Titres likés"
            RECENT -> "Récents"
            MIX -> "ZS Mix"
            SEARCH -> "Recherche"
            RADIO -> "Radio"
            SHELF -> "Sélection"
            DOWNLOADS -> "Téléchargements"
        }
}

@Immutable
@Serializable
data class TrackArtist(
    val name: String,
    val browseId: String? = null
) {
    val stableId: String
        get() = if (!browseId.isNullOrEmpty()) browseId else "name:${name.lowercase()}"
}

object ArtistParser {
    private val ciSeparators = listOf(
        " featuring ", " feat. ", " feat ", " ft. ", " ft ",
        " & ", " et "
    )

    fun splitArtistNames(raw: String): List<String> {
        val trimmedInput = raw.trim()
        if (trimmedInput.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        for (commaPart in trimmedInput.split(",")) {
            var seg = commaPart.trim()
            if (seg.isEmpty()) continue
            for (sep in ciSeparators) {
                seg = replaceCaseInsensitive(seg, sep, ",")
            }
            seg = seg.replace(" × ", ",").replace(" x ", ",")
            for (piece in seg.split(",")) {
                val clean = piece.trim()
                if (clean.isEmpty()) continue
                if (seen.add(clean.lowercase())) {
                    out.add(clean)
                }
            }
        }
        return out
    }

    private fun replaceCaseInsensitive(source: String, target: String, replacement: String): String {
        val regex = Regex(Regex.escape(target), RegexOption.IGNORE_CASE)
        return regex.replace(source, replacement)
    }
}

@Immutable
@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val artists: List<TrackArtist>? = null,
    val album: String = "",
    val albumId: String? = null,
    val seconds: Int = 0,
    val thumbnail: String = ""
) {
    val resolvedArtists: List<TrackArtist>
        get() {
            if (!artists.isNullOrEmpty()) return artists
            val names = ArtistParser.splitArtistNames(artist)
            if (names.isEmpty()) {
                val clean = artist.trim()
                return if (clean.isEmpty()) emptyList() else listOf(TrackArtist(clean, artistId))
            }
            return names.mapIndexed { idx, name ->
                TrackArtist(name = name, browseId = if (idx == 0) artistId else null)
            }
        }
}

@Immutable
@Serializable
data class CollectionItem(
    val id: String,
    val kind: CollectionKind,
    val title: String,
    val subtitle: String = "",
    val thumbnail: String = "",
    val params: String? = null,
    val colorHex: String? = null
) {
    val displaySubtitle: String
        get() {
            val cleaned = ZSEditorial.cleanSubtitle(subtitle)
            val label = kind.labelFR
            return when {
                cleaned.isEmpty() -> label
                cleaned.startsWith(label) -> cleaned
                kind == CollectionKind.ARTIST -> label
                else -> "$label · $cleaned"
            }
        }

    val zsDisplayTitle: String
        get() = ZSEditorial.brandTitle(this)

    val isEditorialZS: Boolean
        get() = ZSEditorial.isEditorialPlaylist(this)

    val zsAccentHex: String
        get() = ZSEditorial.accentHex(id)
}

object ZSEditorial {
    private val titleMap = listOf(
        "bonnes vibes" to "ZS Good Vibes",
        "100% hits" to "ZS Hits",
        "100 % hits" to "ZS Hits",
        "brise d'automne" to "ZS Automne",
        "brise d’automne" to "ZS Automne",
        "détente" to "ZS Chill",
        "detente" to "ZS Chill",
        "hits du moment" to "ZS Hits",
        "nouveautés" to "ZS Nouveautés",
        "nouveautes" to "ZS Nouveautés",
        "concentration" to "ZS Focus",
        "focus" to "ZS Focus",
        "soirée" to "ZS Soirée",
        "soiree" to "ZS Soirée",
        "énergie" to "ZS Énergie",
        "energie" to "ZS Énergie",
        "sport" to "ZS Énergie",
        "nuit" to "ZS Nuit"
    )

    private val shelfTitleMap = listOf(
        "bonnes vibes" to "ZS Good Vibes",
        "100% hits" to "ZS Hits",
        "100 % hits" to "ZS Hits",
        "hits du moment" to "ZS Hits",
        "les hits" to "ZS Hits",
        "brise d'automne" to "ZS Automne",
        "brise d’automne" to "ZS Automne",
        "détente" to "ZS Chill",
        "chill" to "ZS Chill",
        "nouveautés" to "ZS Nouveautés",
        "nouveautes" to "ZS Nouveautés",
        "nouvelles sorties" to "ZS Nouveautés",
        "sélection rapide" to "Sélection rapide ZS",
        "sélections rapides" to "Sélection rapide ZS",
        "selection rapide" to "Sélection rapide ZS",
        "recommandé pour vous" to "Recommandé par ZS",
        "recommande pour vous" to "Recommandé par ZS",
        "mix recommandés" to "Recommandé par ZS",
        "découvertes" to "Découvertes ZS",
        "à découvrir" to "Découvertes ZS",
        "ambiances" to "Ambiances ZS",
        "pour chaque moment" to "Ambiances ZS",
        "classements" to "Tendances ZS",
        "tendances" to "Tendances ZS"
    )

    private val paletteHexes = listOf("2A5BF0", "1E40AF", "4F46E5", "3B5BFF", "1D6FD8", "5B4BFF")

    fun isEditorialPlaylist(item: CollectionItem): Boolean {
        if (item.kind != CollectionKind.PLAYLIST) return false
        val up = item.id.uppercase()
        if (up.startsWith("RDCLAK") || up.startsWith("VLRDCLAK") ||
            up.startsWith("RDAMPL") || up.startsWith("VLRDAMPL") || up.startsWith("PL")
        ) {
            return true
        }
        val low = item.subtitle.lowercase()
        return item.subtitle.isEmpty() || low.contains("youtube") || low.contains("playlist") || low.contains("mix")
    }

    fun cleanSubtitle(subtitle: String): String {
        var out = subtitle
        for (p in listOf("Auto-generated by YouTube", "YouTube Music", "YouTube")) {
            out = Regex(Regex.escape(p), RegexOption.IGNORE_CASE).replace(out, "Sélection ZS")
        }
        val parts = out.split("·").map { it.trim() }.filter { it.isNotEmpty() }
        val deduped = mutableListOf<String>()
        for (part in parts) {
            if (deduped.none { it.equals(part, ignoreCase = true) }) {
                deduped.add(part)
            }
        }
        return deduped.joinToString(" · ")
    }

    fun brandTitle(item: CollectionItem): String {
        if (!isEditorialPlaylist(item)) return item.title
        val trimmed = item.title.trim()
        if (trimmed.isEmpty()) return "Sélection ZS"
        val lower = trimmed.lowercase()
        if (lower.startsWith("zs ") || lower.startsWith("zs·") || lower.startsWith("zs ·")) {
            return trimmed
        }
        for ((needle, replacement) in titleMap) {
            if (lower.contains(needle)) return replacement
        }
        return "ZS · $trimmed"
    }

    fun brandShelfTitle(title: String): String {
        var out = title.trim()
        for (p in listOf("YouTube Music", "YouTube")) {
            out = Regex(Regex.escape(p), RegexOption.IGNORE_CASE).replace(out, "ZS")
        }
        val lower = out.lowercase()
        if (lower.startsWith("zs ") || lower.startsWith("ton mix zs") ||
            lower.startsWith("écoutés récemment") || lower.startsWith("parce que tu")
        ) {
            return out
        }
        for ((needle, replacement) in shelfTitleMap) {
            if (lower.contains(needle)) return replacement
        }
        return out
    }

    fun accentHex(id: String): String {
        var sum = 0
        for (b in id.toByteArray(Charsets.UTF_8)) {
            sum += b.toInt() and 0xFF
        }
        return paletteHexes[abs(sum) % paletteHexes.size]
    }
}

@Immutable
@Serializable
data class Shelf(
    val id: String,
    val title: String,
    val tracks: List<Track> = emptyList(),
    val collections: List<CollectionItem> = emptyList()
)

data class CollectionPage(
    val id: String,
    val kind: CollectionKind,
    val title: String,
    val artist: String,
    val artistId: String?,
    val subtitle: String,
    val thumbnail: String,
    val tracks: List<Track>
)

data class ArtistPage(
    val id: String,
    val name: String,
    val subtitle: String,
    val thumbnail: String,
    val radioVideoId: String?,
    val radioPlaylistId: String?,
    val topSongs: List<Track>,
    val shelves: List<Shelf>
)

@Immutable
@Serializable
data class MoodItem(
    val title: String,
    val params: String,
    val colorHex: String
) {
    val id: String get() = params.ifEmpty { title }
}

@Immutable
data class MoodGroup(
    val title: String,
    val items: List<MoodItem>
) {
    val id: String get() = title
}

@Immutable
data class SearchResults(
    val top: CollectionItem?,
    val songs: List<Track>,
    val artists: List<CollectionItem>,
    val albums: List<CollectionItem>,
    val playlists: List<CollectionItem>
)

@Immutable
@Serializable
data class LyricLine(val id: Int, val timeSeconds: Double, val text: String)

@Immutable
@Serializable
data class LyricsResult(val synced: List<LyricLine>?, val plain: String?)

@Serializable
enum class AudioQuality(val title: String, val shortLabel: String, val spec: String) {
    AUTO("Automatique", "Auto", "~22–70 Mo/h · S'adapte au réseau (Wi-Fi / 4G-5G)"),
    LOW("Économie", "Éco", "~22 Mo/h · Opus/AAC ~48 kbps (données réduites)"),
    NORMAL("Normale", "Normale", "~58 Mo/h · AAC 128 kbps (équilibré)"),
    ZS("ZS Quality", "ZS Quality", "~65–115 Mo/h · Opus 48 kHz / AAC max (meilleur flux)")
}

data class AudioFormat(
    val itag: Int,
    val url: String,
    val codec: String,
    val kbps: Int,
    val sampleRate: Int,
    val contentLength: Long,
    val isHLS: Boolean,
    val userAgent: String = "",
    val durationSeconds: Double? = null
)

data class ResolvedStream(
    val formats: List<AudioFormat>,
    val loudnessDb: Double?,
    val expiresAtMs: Long,
    val durationSeconds: Double? = null
)

@Immutable
data class StreamMeta(
    val requestedQuality: AudioQuality,
    val effectiveQuality: AudioQuality,
    val codec: String,
    val kbps: Int,
    val sampleRate: Int,
    val networkLabel: String
) {
    val summaryLine: String
        get() = buildString {
            append(effectiveQuality.title)
            if (requestedQuality == AudioQuality.AUTO) append(" (Auto)")
            append(" · $codec")
            if (kbps > 0) append(" $kbps kbps")
            if (sampleRate > 0) {
                val khz = (sampleRate / 100.0).roundToInt() / 10.0
                append(" · ${khz.toString().removeSuffix(".0")} kHz")
            }
        }
}

@Immutable
@Serializable
data class PlaySource(
    val title: String,
    val kind: CollectionKind = CollectionKind.SHELF,
    val id: String? = null
)

@Immutable
@Serializable
data class LocalPlaylist(
    val id: String,
    val title: String,
    val tracks: List<Track> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class PlayRecord(
    val track: Track,
    val atMs: Long = System.currentTimeMillis(),
    val secs: Int = 0
) {
    val countsAsPlay: Boolean
        get() = secs >= 30 || (track.seconds > 0 && secs.toDouble() >= track.seconds * 0.5)
}

@Serializable
data class RecentSearchItem(
    val id: String,
    val kind: Kind = Kind.QUERY,
    val track: Track? = null,
    val collection: CollectionItem? = null,
    val query: String? = null,
    val atMs: Long = System.currentTimeMillis()
) {
    @Serializable
    enum class Kind { TRACK, COLLECTION, QUERY }

    companion object {
        fun forTrack(track: Track) = RecentSearchItem(
            id = "trk:${track.id}",
            kind = Kind.TRACK,
            track = track
        )

        fun forCollection(col: CollectionItem) = RecentSearchItem(
            id = "col:${col.id}",
            kind = Kind.COLLECTION,
            collection = col
        )

        fun forQuery(q: String): RecentSearchItem {
            val clean = q.trim()
            return RecentSearchItem(
                id = "qry:${clean.lowercase()}",
                kind = Kind.QUERY,
                query = clean
            )
        }
    }
}

@Serializable
data class RecommendationState(
    val artistScores: Map<String, Double> = emptyMap(),
    val moodScores: Map<String, Double> = emptyMap(),
    val trackScores: Map<String, Double> = emptyMap(),
    val lastUpdatedMs: Map<String, Long> = emptyMap(),
    val recentTrackIds: List<String> = emptyList()
)

@Serializable
enum class RepeatMode {
    OFF, ALL, ONE;

    val next: RepeatMode
        get() = when (this) {
            OFF -> ALL
            ALL -> ONE
            ONE -> OFF
        }

    val toastFR: String
        get() = when (this) {
            OFF -> "Répétition désactivée"
            ALL -> "Répéter la file"
            ONE -> "Répéter ce titre"
        }
}

@Serializable
enum class AppThemeMode(val title: String, val subtitle: String) {
    AMOLED("Noir pur AMOLED", "Pixels éteints #000000 avec lueur verre"),
    ZSOUND("Zsound Bleu", "Bleu nuit signature & reflets Zsound")
}

@Immutable
data class ZSMix(
    val id: String,
    val index: Int,
    val title: String,
    val subtitle: String,
    val thumbnail: String,
    val seed: Track,
    val accentHex: String
)

@Immutable
@Serializable
data class OfflineTrackEntry(
    val track: Track,
    val audioFileName: String,
    val coverFileName: String? = null,
    val lyricsFileName: String? = null,
    val codec: String = "AAC",
    val kbps: Int = 128,
    val sampleRate: Int = 44100,
    val quality: AudioQuality = AudioQuality.ZS,
    val audioBytes: Long = 0L,
    val coverBytes: Long = 0L,
    val lyricsBytes: Long = 0L,
    val downloadedAtMs: Long = System.currentTimeMillis()
) {
    val totalBytes: Long
        get() = audioBytes.coerceAtLeast(0L) + coverBytes.coerceAtLeast(0L) + lyricsBytes.coerceAtLeast(0L)
}

@Serializable
data class OfflineLibraryIndex(
    val schemaVersion: Int = 1,
    val entries: List<OfflineTrackEntry> = emptyList()
)

fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 Mo"
    val gb = 1_073_741_824.0
    val mb = 1_048_576.0
    val d = bytes.toDouble()
    return if (d >= gb) {
        String.format(java.util.Locale.FRANCE, "%.2f Go", d / gb)
    } else {
        String.format(java.util.Locale.FRANCE, "%.1f Mo", kotlin.math.max(0.1, d / mb))
    }
}

fun formatTime(seconds: Double): String {
    if (!seconds.isFinite() || seconds < 0) return "0:00"
    val total = seconds.toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun sizedThumb(url: String, px: Int): String {
    if (url.isEmpty()) return ""
    return Regex("=w\\d+-h\\d+").replace(url, "=w$px-h$px")
}
