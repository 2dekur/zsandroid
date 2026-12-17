package app.zsound.android.data

import android.content.Context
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
import java.io.File
import java.util.Locale

@Serializable
private data class DiskRadarPayload(
    val savedAtMs: Long,
    val items: List<ReleaseRadarItem>
)

class ReleaseRadarRepository(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cacheFile = File(context.cacheDir, "zs_release_radar.json")

    private val _items = MutableStateFlow<List<ReleaseRadarItem>>(emptyList())
    val items: StateFlow<List<ReleaseRadarItem>> = _items.asStateFlow()

    @Volatile
    private var lastLoadedAtMs: Long = 0L

    init {
        readDiskCache()
    }

    private fun readDiskCache() {
        if (!cacheFile.exists()) return
        val parsed = runCatching { json.decodeFromString<DiskRadarPayload>(cacheFile.readText()) }.getOrNull() ?: return
        _items.value = parsed.items
        lastLoadedAtMs = parsed.savedAtMs
    }

    private fun saveDiskCache(list: List<ReleaseRadarItem>) {
        val now = System.currentTimeMillis()
        lastLoadedAtMs = now
        runCatching {
            cacheFile.writeText(json.encodeToString(DiskRadarPayload(now, list)))
        }
    }

    fun isStale(): Boolean = _items.value.isEmpty() || (System.currentTimeMillis() - lastLoadedAtMs) > 6 * 3600_000L

    suspend fun refresh(library: LibraryPayload, force: Boolean = true): List<ReleaseRadarItem> = withContext(Dispatchers.IO) {
        if (!force && !isStale()) return@withContext _items.value

        val followed = library.saved.filter { it.kind == CollectionKind.ARTIST }
        val topArtists = RecommendationEngine.topRecommendedArtists(library.recommendationState, 5)
        if (followed.isEmpty() && topArtists.isEmpty()) {
            _items.value = emptyList()
            return@withContext emptyList()
        }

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
            val col = res?.artists?.firstOrNull { it.id.startsWith("UC") } ?: res?.top?.takeIf { it.kind == CollectionKind.ARTIST }
            if (col != null && seenIds.add(col.id)) {
                targets.add(col.id to col.title)
            }
        }

        val now = System.currentTimeMillis()
        val collected = coroutineScope {
            targets.mapIndexed { idx, (artistId, artistName) ->
                async {
                    val page = runCatching { YouTubeClient.artist(artistId) }.getOrNull() ?: return@async emptyList()
                    val discog = DiscographyHelper.categorize(page, nowMs = now)
                    val candidates = (discog.singles.take(2) + discog.albumsAndEPs.take(1)).take(3)
                    candidates.mapIndexed { pos, col ->
                        val yr = DiscographyHelper.extractYear("${col.title} ${col.subtitle}")
                        val badge = DiscographyHelper.isRecentDrop(col.subtitle, yr, isTopItem = pos == 0, nowMs = now)
                        val score = (yr ?: 0) * 100 +
                            when (badge) {
                                ReleaseBadge.TODAY -> 50
                                ReleaseBadge.NEW -> 25
                                ReleaseBadge.NONE -> 0
                            } + (10 - idx).coerceAtLeast(0) - pos
                        ReleaseRadarItem(
                            id = col.id,
                            collection = col,
                            artistName = page.name.ifBlank { artistName },
                            artistId = page.id,
                            releaseYear = yr,
                            badge = badge,
                            sortScore = score
                        )
                    }
                }
            }.awaitAll().flatten()
        }

        val sorted = collected.sortedByDescending { it.sortScore }.distinctBy { it.id }.take(24)
        _items.value = sorted
        saveDiskCache(sorted)
        sorted
    }
}
