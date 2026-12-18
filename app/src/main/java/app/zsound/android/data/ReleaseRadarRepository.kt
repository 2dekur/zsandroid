package app.zsound.android.data

import android.content.Context
import app.zsound.android.model.ArtistParser
import app.zsound.android.model.CollectionItem
import app.zsound.android.model.CollectionKind
import app.zsound.android.model.DiscographyHelper
import app.zsound.android.model.ReleaseBadge
import app.zsound.android.model.ReleaseRadarItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@Serializable
private data class DiskRadarPayload(
    val savedAtMs: Long,
    val fridayKey: String? = null,
    val dayKey: String? = null,
    val items: List<ReleaseRadarItem>
)

class ReleaseRadarRepository(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cacheFile = File(context.cacheDir, "zs_release_radar.json")

    private val _items = MutableStateFlow<List<ReleaseRadarItem>>(emptyList())
    val items: StateFlow<List<ReleaseRadarItem>> = _items.asStateFlow()

    @Volatile
    private var lastLoadedAtMs: Long = 0L
    @Volatile
    private var cachedFridayKey: String? = null
    @Volatile
    private var cachedDayKey: String? = null

    init {
        readDiskCache()
    }

    private fun readDiskCache() {
        if (!cacheFile.exists()) return
        val parsed = runCatching { json.decodeFromString<DiskRadarPayload>(cacheFile.readText()) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        val curFriday = DiscographyHelper.fridayWeekKey(now)
        val curDay = DiscographyHelper.localDayKey(now)
        // Auto-invalidate every Friday (and each new release day)
        if (parsed.fridayKey != curFriday || parsed.dayKey != curDay) {
            runCatching { cacheFile.delete() }
            _items.value = emptyList()
            lastLoadedAtMs = 0L
            cachedFridayKey = null
            cachedDayKey = null
            return
        }
        _items.value = parsed.items.filter {
            it.releaseDateMs != null && DiscographyHelper.isWithinFreshnessWindow(it.releaseDateMs, it.releaseYear, maxDays = 21, nowMs = now)
        }
        lastLoadedAtMs = parsed.savedAtMs
        cachedFridayKey = parsed.fridayKey
        cachedDayKey = parsed.dayKey
    }

    private fun saveDiskCache(list: List<ReleaseRadarItem>) {
        val now = System.currentTimeMillis()
        val fKey = DiscographyHelper.fridayWeekKey(now)
        val dKey = DiscographyHelper.localDayKey(now)
        lastLoadedAtMs = now
        cachedFridayKey = fKey
        cachedDayKey = dKey
        runCatching {
            cacheFile.writeText(json.encodeToString(DiskRadarPayload(now, fKey, dKey, list)))
        }
    }

    fun isStale(): Boolean {
        val now = System.currentTimeMillis()
        if (cachedFridayKey != DiscographyHelper.fridayWeekKey(now) || cachedDayKey != DiscographyHelper.localDayKey(now)) {
            return true
        }
        return _items.value.isEmpty() || (now - lastLoadedAtMs) > 2 * 3600_000L
    }

    fun itemFor(collectionId: String): ReleaseRadarItem? =
        _items.value.firstOrNull { it.id == collectionId || it.collection.id == collectionId }

    private data class ItunesHint(val normTitle: String, val dateMs: Long, val releaseType: String?)
    private data class EditorialHint(val title: String, val artist: String, val dateMs: Long, val releaseType: String, val coverUrl: String)

    suspend fun refresh(library: LibraryPayload, force: Boolean = true): List<ReleaseRadarItem> = withContext(Dispatchers.IO) {
        if (!force && !isStale()) return@withContext _items.value
        if (force) {
            runCatching { cacheFile.delete() }
            lastLoadedAtMs = 0L
        }

        val followed = library.saved.filter { it.kind == CollectionKind.ARTIST }
        val topArtists = RecommendationEngine.topRecommendedArtists(library.recommendationState, 5)

        val targets = mutableListOf<Pair<String, String>>()
        val seenIds = HashSet<String>()
        val seenNames = HashSet<String>()

        for (col in followed.take(6)) {
            if (seenIds.add(col.id)) {
                seenNames.add(col.title.lowercase(Locale.ROOT).trim())
                targets.add(col.id to col.title)
            }
        }
        for (raw in topArtists) {
            if (targets.size >= 8) break
            val norm = raw.lowercase(Locale.ROOT).trim()
            if (norm.isEmpty() || !seenNames.add(norm)) continue
            val res = runCatching { YouTubeClient.searchAll(raw) }.getOrNull()
            val col = ArtistParser.bestArtistMatch(raw, res?.top, res?.artists.orEmpty())
            if (col != null && seenIds.add(col.id)) {
                targets.add(col.id to col.title)
            }
        }

        val now = System.currentTimeMillis()
        val collected = coroutineScope {
            val globalNewDeferred = async { runCatching { YouTubeClient.newReleases() }.getOrDefault(emptyList()) }
            val editorialDeferred = async { fetchEditorialFRReleases(now) }
            val hintsByArtist = java.util.concurrent.ConcurrentHashMap<String, List<ItunesHint>>()
            val perArtist = targets.map { (artistId, artistName) ->
                async {
                    val pageDeferred = async { runCatching { YouTubeClient.artist(artistId, forceRefresh = force) }.getOrNull() }
                    val hintsDeferred = async { fetchItunesHints(artistName) }
                    val hints = hintsDeferred.await()
                    if (hints.isNotEmpty()) hintsByArtist[artistId] = hints
                    val page = pageDeferred.await() ?: return@async emptyList()
                    val displayArtist = page.name.ifBlank { artistName }
                    val discog = DiscographyHelper.categorize(page, nowMs = now)

                    val buckets = listOf(
                        discog.singles.take(3),
                        discog.albumsAndEPs.take(2),
                        discog.appearsOnCollections.take(3)
                    )
                    val candidates = mutableListOf<Pair<CollectionItem, Boolean>>()
                    val seenCand = HashSet<String>()
                    for (bucket in buckets) {
                        bucket.forEachIndexed { pos, col ->
                            if (seenCand.add(col.id)) {
                                candidates.add(col to (pos == 0))
                            }
                        }
                    }

                    val out = mutableListOf<ReleaseRadarItem>()
                    for ((col, isTopInShelf) in candidates) {
                        val yr = DiscographyHelper.extractYear("${col.title} ${col.subtitle}")
                        val hint = matchHint(col.title, hints)
                        val explicitDateMs = DiscographyHelper.parseExplicitDateMs(col.subtitle, nowMs = now)
                        val exactDateMs = hint?.dateMs ?: explicitDateMs
                        val effectiveYear = exactDateMs?.let {
                            Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.YEAR)
                        } ?: yr

                        if (!DiscographyHelper.isWithinFreshnessWindow(exactDateMs, effectiveYear, maxDays = 30, nowMs = now)) {
                            continue
                        }
                        if (exactDateMs == null && !isTopInShelf) continue

                        val cleanType = (hint?.releaseType ?: DiscographyHelper.releaseTypeLabel(col)).ifBlank { "Single" }
                        val badge = when {
                            DiscographyHelper.isReleasedToday(exactDateMs, col.subtitle, nowMs = now) -> ReleaseBadge.TODAY
                            exactDateMs != null -> {
                                val days = ((now - exactDateMs) / 86_400_000L).toInt()
                                if (days <= 7) ReleaseBadge.NEW else ReleaseBadge.NONE
                            }
                            else -> DiscographyHelper.isRecentDrop(col.subtitle, effectiveYear, isTopItem = isTopInShelf, nowMs = now)
                        }
                        val epochSec = when {
                            exactDateMs != null -> (exactDateMs / 1000L).toInt()
                            badge == ReleaseBadge.TODAY -> (now / 1000L - 3600L).toInt()
                            badge == ReleaseBadge.NEW -> (now / 1000L - 10L * 86_400L).toInt()
                            else -> (now / 1000L - 25L * 86_400L).toInt()
                        }
                        out.add(
                            ReleaseRadarItem(
                                id = col.id,
                                collection = col,
                                artistName = displayArtist,
                                artistId = page.id,
                                releaseYear = effectiveYear,
                                releaseDateMs = exactDateMs,
                                releaseType = cleanType,
                                badge = badge,
                                sortScore = epochSec
                            )
                        )
                    }
                    out
                }
            }.awaitAll().flatten().toMutableList()
            val editorialDrops = editorialDeferred.await().take(12)
            val resolvedEditorial = editorialDrops.map { drop ->
                async {
                    val res = runCatching { YouTubeClient.searchAll("${drop.title} ${drop.artist}") }.getOrNull() ?: return@async null
                    val needle = normalizeTitle(drop.title)
                    val col = res.albums.firstOrNull { c ->
                        val t = normalizeTitle(c.title)
                        needle.isNotEmpty() && (t == needle || t.contains(needle) || needle.contains(t))
                    } ?: res.albums.firstOrNull() ?: return@async null
                    val yr = Calendar.getInstance().apply { timeInMillis = drop.dateMs }.get(Calendar.YEAR)
                    val isToday = DiscographyHelper.isReleasedToday(drop.dateMs, "", nowMs = now)
                    val days = ((now - drop.dateMs) / 86_400_000L).toInt()
                    val badge = when {
                        isToday -> ReleaseBadge.TODAY
                        days in 1..7 -> ReleaseBadge.NEW
                        else -> ReleaseBadge.NONE
                    }
                    val enriched = col.copy(
                        title = col.title.ifBlank { drop.title },
                        thumbnail = col.thumbnail.ifBlank { drop.coverUrl }
                    )
                    ReleaseRadarItem(
                        id = enriched.id,
                        collection = enriched,
                        artistName = drop.artist,
                        artistId = ArtistParser.bestArtistMatch(
                            ArtistParser.splitArtistNames(drop.artist).firstOrNull() ?: drop.artist,
                            res.top,
                            res.artists
                        )?.id.orEmpty(),
                        releaseYear = yr,
                        releaseDateMs = drop.dateMs,
                        releaseType = drop.releaseType,
                        badge = badge,
                        sortScore = (drop.dateMs / 1000L).toInt()
                    )
                }
            }.awaitAll().filterNotNull()
            perArtist.addAll(resolvedEditorial)

            val globalDrops = globalNewDeferred.await()
            val curYr = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
            for (col in globalDrops) {
                val subFolded = normalizeTitle(col.subtitle)
                val target = targets.firstOrNull { (_, tName) ->
                    val tn = normalizeTitle(tName)
                    tn.isNotEmpty() && subFolded.contains(tn)
                }
                if (target != null) {
                    val tHints = hintsByArtist[target.first].orEmpty()
                    val matched = matchHint(col.title, tHints)
                    val explicitDateMs = matched?.dateMs ?: DiscographyHelper.parseExplicitDateMs(col.subtitle, nowMs = now)
                    val yr = explicitDateMs?.let { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.YEAR) }
                        ?: DiscographyHelper.extractYear("${col.title} ${col.subtitle}") ?: curYr
                    val badge = when {
                        DiscographyHelper.isReleasedToday(explicitDateMs, col.subtitle, nowMs = now) -> ReleaseBadge.TODAY
                        explicitDateMs != null && ((now - explicitDateMs) / 86_400_000L).toInt() in 1..6 -> ReleaseBadge.NEW
                        else -> ReleaseBadge.NONE
                    }
                    val sortEpoch = explicitDateMs?.let { (it / 1000L).toInt() } ?: (now / 1000L - 20L * 86_400L).toInt()
                    val cleanType = (matched?.releaseType ?: DiscographyHelper.releaseTypeLabel(col)).ifBlank { "Single" }
                    perArtist.add(
                        ReleaseRadarItem(
                            id = col.id,
                            collection = col,
                            artistName = target.second,
                            artistId = target.first,
                            releaseYear = yr,
                            releaseDateMs = explicitDateMs,
                            releaseType = cleanType,
                            badge = badge,
                            sortScore = sortEpoch
                        )
                    )
                }
            }
            perArtist
        }

        val datedCount = collected.count { it.releaseDateMs != null }
        val filtered = if (datedCount >= 3) collected.filter { it.releaseDateMs != null } else collected
        val targetIds = targets.mapTo(HashSet()) { it.first }
        val seenCol = HashSet<String>()
        val seenNorm = HashSet<String>()
        val sorted = filtered
            .sortedWith(
                compareByDescending<ReleaseRadarItem> {
                    it.releaseDateMs?.let { ms -> DiscographyHelper.localDayKey(ms) } ?: ""
                }
                    .thenByDescending { targetIds.contains(it.artistId) }
                    .thenByDescending { it.sortScore }
                    .thenBy { it.collection.title.lowercase(Locale.ROOT) }
            )
            .filter { item ->
                if (!seenCol.add(item.id)) return@filter false
                seenNorm.add("${normalizeTitle(item.collection.title)}|${normalizeTitle(item.artistName)}")
            }
            .take(24)
        _items.value = sorted
        saveDiskCache(sorted)
        sorted
    }

    private fun fetchEditorialFRReleases(nowMs: Long): List<EditorialHint> {
        val endpoints = listOf(
            "https://api.deezer.com/editorial/116/releases?limit=30",
            "https://api.deezer.com/editorial/0/releases?limit=30"
        )
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val seen = HashSet<String>()
        val out = mutableListOf<EditorialHint>()
        for (url in endpoints) {
            val body = runCatching {
                val req = Request.Builder().url(url).header("User-Agent", "Zsound/1.0").build()
                YouTubeClient.okHttp.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    res.body?.string()
                }
            }.getOrNull() ?: continue
            val rows = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: continue
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val title = row.optString("title").trim()
                val dateStr = row.optString("release_date").trim()
                val artist = row.optJSONObject("artist")?.optString("name")?.trim().orEmpty()
                if (title.isEmpty() || dateStr.isEmpty() || artist.isEmpty()) continue
                val dateMs = runCatching { fmt.parse(dateStr)?.time }.getOrNull() ?: continue
                val days = ((nowMs - dateMs) / 86_400_000L).toInt()
                if (days !in -1..14) continue
                val key = "${normalizeTitle(title)}|${normalizeTitle(artist)}"
                if (!seen.add(key)) continue
                val rawType = row.optString("record_type", "single").lowercase(Locale.ROOT)
                val label = when (rawType) {
                    "album" -> "Album"
                    "ep" -> "EP"
                    else -> "Single"
                }
                val cover = row.optString("cover_xl").ifBlank { row.optString("cover_big") }
                out.add(EditorialHint(title, artist, dateMs, label, cover))
            }
        }
        return out.sortedByDescending { it.dateMs }
    }

    private fun normalizeTitle(raw: String): String {
        val noParens = raw.substringBefore("(").substringBefore("[")
        val decomposed = Normalizer.normalize(noParens, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return decomposed.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    private fun matchHint(title: String, hints: List<ItunesHint>): ItunesHint? {
        val needle = normalizeTitle(title)
        if (needle.isEmpty()) return null
        return hints.firstOrNull { it.normTitle == needle }
            ?: hints.firstOrNull { it.normTitle.contains(needle) || needle.contains(it.normTitle) }
    }

    private fun fetchItunesHints(artistName: String): List<ItunesHint> {
        val clean = artistName.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = runCatching { URLEncoder.encode(clean, "UTF-8") }.getOrNull() ?: return emptyList()
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?term=$encoded&entity=album&country=FR&limit=15")
            .header("User-Agent", "Zsound/1.0")
            .build()
        val body = runCatching {
            YouTubeClient.okHttp.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                res.body?.string()
            }
        }.getOrNull() ?: return emptyList()

        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val rows = root.optJSONArray("results") ?: return emptyList()
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val normArtist = normalizeTitle(clean)
        val out = mutableListOf<ItunesHint>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val rowArtist = normalizeTitle(row.optString("artistName"))
            if (normArtist.isNotEmpty() && rowArtist.isNotEmpty() && !rowArtist.contains(normArtist) && !normArtist.contains(rowArtist)) {
                continue
            }
            val colName = row.optString("collectionName")
            val dateStr = row.optString("releaseDate")
            if (colName.isBlank() || dateStr.isBlank()) continue
            val dateMs = runCatching { isoFmt.parse(dateStr)?.time }.getOrNull() ?: continue
            val trackCount = row.optInt("trackCount", 0)
            val lowName = colName.lowercase(Locale.ROOT)
            val kind = when {
                lowName.contains("- single") || trackCount in 1..2 -> "Single"
                lowName.contains("- ep") || trackCount in 3..6 -> "EP"
                trackCount > 6 -> "Album"
                else -> null
            }
            val cleanCol = normalizeTitle(
                colName.replace(" - Single", "", ignoreCase = true).replace(" - EP", "", ignoreCase = true)
            )
            if (cleanCol.isNotEmpty()) {
                out.add(ItunesHint(cleanCol, dateMs, kind))
            }
        }
        return out
    }
}
