package app.zsound.android.data

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class LruCacheEntry(
    val id: String,
    val sizeBytes: Long,
    val lastAccessedAtMs: Long
)

@OptIn(UnstableApi::class)
object AudioDiskCache {
    const val DEFAULT_MAX_MB = 500
    val ALLOWED_CAPS_MB = listOf(250, 500, 1024)

    @Volatile
    private var cache: SimpleCache? = null

    @Volatile
    private var currentMaxBytes: Long = DEFAULT_MAX_MB * 1024L * 1024L

    @Volatile
    private var cacheDirRef: File? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetchJobs = ConcurrentHashMap<String, Job>()
    private val lock = Any()

    fun init(context: Context, maxMb: Int = DEFAULT_MAX_MB) {
        val validMb = if (maxMb in ALLOWED_CAPS_MB) maxMb else DEFAULT_MAX_MB
        currentMaxBytes = validMb * 1024L * 1024L
        synchronized(lock) {
            if (cache != null) return
            val dir = File(context.cacheDir, "zs_audio_cache")
            if (!dir.exists()) dir.mkdirs()
            cacheDirRef = dir
            runCatching {
                val db = StandaloneDatabaseProvider(context.applicationContext)
                cache = SimpleCache(dir, LeastRecentlyUsedCacheEvictor(currentMaxBytes), db)
            }
        }
    }

    fun getCache(): SimpleCache? = cache

    fun buildDataSourceFactory(context: Context, userAgent: String): DataSource.Factory {
        val httpFactory = OkHttpDataSource.Factory(YouTubeClient.okHttp)
            .setUserAgent(userAgent.ifBlank { YouTubeClient.PRODUCER_USER_AGENT })
        val simpleCache = cache ?: return httpFactory
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setCacheWriteDataSinkFactory(
                androidx.media3.datasource.cache.CacheDataSink.Factory()
                    .setCache(simpleCache)
                    .setFragmentSize(2L * 1024L * 1024L)
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun isCachedOnDisk(trackId: String): Boolean {
        val simpleCache = cache ?: return false
        return runCatching {
            simpleCache.getCachedBytes(trackId, 0L, 64_000L) >= 32_000L
        }.getOrDefault(false)
    }

    fun precachePrefix(trackId: String, url: String, userAgent: String, bytesToCache: Long = 1_500_000L) {
        if (trackId.isBlank() || url.isBlank()) return
        val simpleCache = cache ?: return
        if (isCachedOnDisk(trackId)) return
        if (prefetchJobs.containsKey(trackId) || prefetchJobs.size >= 2) return

        val job = scope.launch {
            try {
                val httpFactory = OkHttpDataSource.Factory(YouTubeClient.okHttp)
                    .setUserAgent(userAgent.ifBlank { YouTubeClient.PRODUCER_USER_AGENT })
                val cacheDs = CacheDataSource.Factory()
                    .setCache(simpleCache)
                    .setUpstreamDataSourceFactory(httpFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
                val spec = DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setKey(trackId)
                    .setLength(bytesToCache)
                    .build()
                CacheWriter(cacheDs, spec, null, null).cache()
            } catch (_: Throwable) {
            } finally {
                prefetchJobs.remove(trackId)
            }
        }
        prefetchJobs[trackId] = job
    }

    fun totalUsageBytes(): Long {
        val simpleCache = cache
        if (simpleCache != null) {
            return runCatching { simpleCache.cacheSpace }.getOrDefault(0L)
        }
        val dir = cacheDirRef ?: return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun cancelBackgroundPrefetches() {
        prefetchJobs.values.forEach { it.cancel() }
        prefetchJobs.clear()
    }

    fun clearAll() {
        cancelBackgroundPrefetches()
        val simpleCache = cache ?: return
        runCatching {
            simpleCache.keys.toList().forEach { key ->
                simpleCache.removeResource(key)
            }
        }
    }

    fun updateMaxSizeMb(context: Context, maxMb: Int) {
        val validMb = if (maxMb in ALLOWED_CAPS_MB) maxMb else DEFAULT_MAX_MB
        val nextBytes = validMb * 1024L * 1024L
        if (nextBytes == currentMaxBytes) return
        currentMaxBytes = nextBytes
        // Re-apply cap lazily on next init; trim immediately if over cap now
        val simpleCache = cache ?: return
        scope.launch {
            runCatching {
                if (simpleCache.cacheSpace > nextBytes) {
                    simpleCache.keys.toList().forEach { key ->
                        if (simpleCache.cacheSpace <= nextBytes) return@forEach
                        simpleCache.removeResource(key)
                    }
                }
            }
        }
    }

    /** Pure LRU eviction planner (unit-tested in CoreLogicTest). */
    fun computeLruEvictions(entries: List<LruCacheEntry>, maxBytes: Long): Pair<List<LruCacheEntry>, List<LruCacheEntry>> {
        if (maxBytes < 0L) return emptyList<LruCacheEntry>() to entries
        val sorted = entries.sortedByDescending { it.lastAccessedAtMs }
        var used = 0L
        val kept = mutableListOf<LruCacheEntry>()
        val evicted = mutableListOf<LruCacheEntry>()
        for (item in sorted) {
            val sz = item.sizeBytes.coerceAtLeast(0L)
            if (used + sz <= maxBytes) {
                used += sz
                kept.add(item)
            } else {
                evicted.add(item)
            }
        }
        return kept to evicted
    }
}
