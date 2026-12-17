package app.zsound.android.data

import app.zsound.android.model.ArtistParser
import app.zsound.android.model.ArtistPage
import app.zsound.android.model.AudioFormat
import app.zsound.android.model.AudioQuality
import app.zsound.android.model.CollectionItem
import app.zsound.android.model.CollectionKind
import app.zsound.android.model.CollectionPage
import app.zsound.android.model.LyricLine
import app.zsound.android.model.LyricsResult
import app.zsound.android.model.MoodGroup
import app.zsound.android.model.MoodItem
import app.zsound.android.model.PlayRecord
import app.zsound.android.model.RecommendationState
import app.zsound.android.model.ResolvedStream
import app.zsound.android.model.SearchResults
import app.zsound.android.model.Shelf
import app.zsound.android.model.Track
import app.zsound.android.model.TrackArtist
import app.zsound.android.model.sizedThumb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object YouTubeClient {
    const val PRODUCER_USER_AGENT =
        "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val MUSIC_BASE = "https://music.youtube.com/youtubei/v1/"

    val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    @Volatile
    private var cachedVisitor: String? = null

    private fun webContext(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB_REMIX")
            put("clientVersion", "1.20241118.01.00")
            put("hl", "fr")
            put("gl", "FR")
        })
    }

    private suspend fun postMusic(endpoint: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        val reqBody = body.toString().toRequestBody(jsonMedia)
        val req = Request.Builder()
            .url(MUSIC_BASE + endpoint)
            .post(reqBody)
            .header("Content-Type", "application/json")
            .header("Origin", "https://music.youtube.com")
            .header("User-Agent", WEB_USER_AGENT)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", "1.20241118.01.00")
            .apply { cachedVisitor?.let { header("X-Goog-Visitor-Id", it) } }
            .build()
        okHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@withContext null
            val text = res.body?.string() ?: return@withContext null
            val obj = JSONObject(text)
            obj.optJSONObject("responseContext")?.optString("visitorData")?.takeIf { it.isNotEmpty() }?.let {
                cachedVisitor = it
            }
            obj
        }
    }

    private suspend fun postPlayer(
        clientName: String,
        clientId: String,
        clientVersion: String,
        userAgent: String,
        deviceExtra: Map<String, Any>,
        videoId: String
    ): JSONObject? = withContext(Dispatchers.IO) {
        val client = JSONObject().apply {
            put("clientName", clientName)
            put("clientVersion", clientVersion)
            put("hl", "fr")
            put("gl", "FR")
            deviceExtra.forEach { (k, v) -> put(k, v) }
        }
        val body = JSONObject().apply {
            put("context", JSONObject().apply { put("client", client) })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player")
            .post(body.toString().toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .header("Origin", "https://www.youtube.com")
            .header("User-Agent", userAgent)
            .header("X-YouTube-Client-Name", clientId)
            .header("X-YouTube-Client-Version", clientVersion)
            .build()
        okHttp.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@withContext null
            val text = res.body?.string() ?: return@withContext null
            JSONObject(text)
        }
    }

    suspend fun home(): List<Shelf> {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", "FEmusic_home")
        }
        val json = postMusic("browse", body) ?: return emptyList()
        val sections = browseSections(json)
        val out = mutableListOf<Shelf>()
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            parseShelf(sec.optJSONObject("musicCarouselShelfRenderer"))?.let(out::add)
            parseShelf(sec.optJSONObject("musicShelfRenderer"))?.let(out::add)
        }
        return out
    }

    suspend fun suggestions(query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val body = JSONObject().apply {
            put("context", webContext())
            put("input", q)
        }
        val json = postMusic("music/get_search_suggestions", body) ?: return emptyList()
        val out = mutableListOf<String>()
        val contents = json.optJSONArray("contents") ?: return out
        for (i in 0 until contents.length()) {
            val sec = contents.optJSONObject(i)?.optJSONObject("searchSuggestionsSectionRenderer")?.optJSONArray("contents") ?: continue
            for (j in 0 until sec.length()) {
                val sug = sec.optJSONObject(j)?.optJSONObject("searchSuggestionRenderer")?.optJSONObject("suggestion")
                val t = runsText(sug).trim()
                if (t.isNotEmpty() && out.none { it.equals(t, ignoreCase = true) }) out.add(t)
            }
        }
        return out
    }

    suspend fun searchAll(query: String): SearchResults {
        val body = JSONObject().apply {
            put("context", webContext())
            put("query", query)
        }
        val json = postMusic("search", body) ?: return SearchResults(null, emptyList(), emptyList(), emptyList(), emptyList())
        val tab = json.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
            ?: return SearchResults(null, emptyList(), emptyList(), emptyList(), emptyList())

        var top: CollectionItem? = null
        val songs = mutableListOf<Track>()
        val artists = mutableListOf<CollectionItem>()
        val albums = mutableListOf<CollectionItem>()
        val playlists = mutableListOf<CollectionItem>()

        for (i in 0 until tab.length()) {
            val sec = tab.optJSONObject(i) ?: continue
            sec.optJSONObject("musicCardShelfRenderer")?.let { card ->
                val nav = card.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)
                val id = browseId(nav)
                val kind = kindOf(id)
                if (id != null && kind != null && top == null) {
                    top = CollectionItem(
                        id = id,
                        kind = kind,
                        title = runsText(card.optJSONObject("title")),
                        subtitle = runsText(card.optJSONObject("subtitle")),
                        thumbnail = hiRes(card.optJSONObject("thumbnail"))
                    )
                }
            }
            val shelf = sec.optJSONObject("musicShelfRenderer") ?: continue
            val items = shelf.optJSONArray("contents") ?: continue
            for (j in 0 until items.length()) {
                val r = items.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val vid = videoIdOf(r)
                if (vid != null) {
                    parseListItem(r)?.let(songs::add)
                } else {
                    toCollection(r)?.let { col ->
                        when (col.kind) {
                            CollectionKind.ARTIST -> artists.add(col)
                            CollectionKind.ALBUM -> albums.add(col)
                            CollectionKind.PLAYLIST -> playlists.add(col)
                            else -> {}
                        }
                    }
                }
            }
        }
        return SearchResults(top, songs, artists, albums, playlists)
    }

    suspend fun moods(): List<MoodGroup> {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", "FEmusic_moods_and_genres")
        }
        val json = postMusic("browse", body) ?: return emptyList()
        val sections = browseSections(json)
        val out = mutableListOf<MoodGroup>()
        for (i in 0 until sections.length()) {
            val grid = sections.optJSONObject(i)?.optJSONObject("gridRenderer") ?: continue
            val title = runsText(grid.optJSONObject("header")?.optJSONObject("gridHeaderRenderer")?.optJSONObject("title"))
            val items = grid.optJSONArray("items") ?: continue
            val moodItems = mutableListOf<MoodItem>()
            for (j in 0 until items.length()) {
                val btn = items.optJSONObject(j)?.optJSONObject("musicNavigationButtonRenderer") ?: continue
                val name = runsText(btn.optJSONObject("buttonText"))
                val params = btn.optJSONObject("clickCommand")?.optJSONObject("browseEndpoint")?.optString("params").orEmpty()
                val argb = btn.optJSONObject("solid")?.optLong("leftStripeColor") ?: 0xFF2A5BF0L
                val hex = "%06X".format(argb and 0xFFFFFF)
                if (name.isNotEmpty() && params.isNotEmpty()) {
                    moodItems.add(MoodItem(name, params, hex))
                }
            }
            if (moodItems.isNotEmpty()) {
                out.add(MoodGroup(title.ifEmpty { "Genres" }, moodItems))
            }
        }
        return out
    }

    suspend fun mood(params: String): List<Shelf> {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", "FEmusic_moods_and_genres_category")
            put("params", params)
        }
        val json = postMusic("browse", body) ?: return emptyList()
        val sections = browseSections(json)
        val out = mutableListOf<Shelf>()
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            parseShelf(sec.optJSONObject("musicCarouselShelfRenderer"))?.let(out::add)
            parseShelf(sec.optJSONObject("musicShelfRenderer"))?.let(out::add)
        }
        return out
    }

    suspend fun collection(item: CollectionItem): CollectionPage? {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", if (item.id.startsWith("PL") || item.id.startsWith("RD")) "VL${item.id}" else item.id)
        }
        val json = postMusic("browse", body) ?: return null
        val header = json.optJSONObject("header")?.optJSONObject("musicDetailHeaderRenderer")
            ?: json.optJSONObject("header")?.optJSONObject("musicResponsiveHeaderRenderer")
            ?: browseSections(json).optJSONObject(0)?.optJSONObject("musicResponsiveHeaderRenderer")
        val title = runsText(header?.optJSONObject("title")).ifEmpty { item.title }
        val subtitle = runsText(header?.optJSONObject("subtitle")).ifEmpty { item.subtitle }
        val thumb = hiRes(header?.optJSONObject("thumbnail")).ifEmpty { item.thumbnail }
        val tracks = mutableListOf<Track>()
        val sections = browseSections(json)
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            val list = sec.optJSONObject("musicPlaylistShelfRenderer")?.optJSONArray("contents")
                ?: sec.optJSONObject("musicShelfRenderer")?.optJSONArray("contents")
                ?: continue
            for (j in 0 until list.length()) {
                val r = list.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                parseListItem(r, fallbackAlbum = title, fallbackAlbumId = item.id, fallbackThumb = thumb)?.let(tracks::add)
            }
        }
        return CollectionPage(item.id, item.kind, title, "", null, subtitle, thumb, tracks)
    }

    suspend fun artist(id: String): ArtistPage? {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", id)
        }
        val json = postMusic("browse", body) ?: return null
        val header = json.optJSONObject("header")?.optJSONObject("musicImmersiveHeaderRenderer")
            ?: json.optJSONObject("header")?.optJSONObject("musicVisualHeaderRenderer")
        val name = runsText(header?.optJSONObject("title")).ifEmpty { "Artiste" }
        val sub = runsText(header?.optJSONObject("subscriptionButton")?.optJSONObject("subscribeButtonRenderer")?.optJSONObject("subscriberCountText"))
        val thumb = hiRes(header?.optJSONObject("thumbnail")).ifEmpty { "" }
        val sections = browseSections(json)
        val topSongs = mutableListOf<Track>()
        val shelves = mutableListOf<Shelf>()
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            sec.optJSONObject("musicShelfRenderer")?.optJSONArray("contents")?.let { arr ->
                for (j in 0 until arr.length()) {
                    parseListItem(arr.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer"), fallbackArtist = name, fallbackArtistId = id)
                        ?.let(topSongs::add)
                }
            }
            parseShelf(sec.optJSONObject("musicCarouselShelfRenderer"))?.let(shelves::add)
        }
        return ArtistPage(id, name, sub, thumb, null, null, topSongs, shelves)
    }

    suspend fun radio(videoId: String, playlistId: String? = null): List<Track> {
        val body = JSONObject().apply {
            put("context", webContext())
            put("videoId", videoId)
            put("playlistId", playlistId ?: "RDAMVM$videoId")
            put("isAudioOnly", true)
        }
        val json = postMusic("next", body) ?: return emptyList()
        val tabs = json.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs") ?: return emptyList()
        val contents = tabs.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicQueueRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("playlistPanelRenderer")
            ?.optJSONArray("contents") ?: return emptyList()
        val out = mutableListOf<Track>()
        for (i in 0 until contents.length()) {
            val item = contents.optJSONObject(i)?.optJSONObject("playlistPanelVideoRenderer") ?: continue
            parsePanelItem(item)?.let(out::add)
        }
        return out
    }

    suspend fun buildMix(
        seed: Track,
        state: RecommendationState,
        likedTracks: List<Track>,
        playLog: List<PlayRecord>,
        dislikedIds: Set<String>,
        limit: Int = 30
    ): List<Track> = coroutineScope {
        val extra = likedTracks.firstOrNull { it.id != seed.id }
        val seeds = listOfNotNull(seed, extra)
        val pool = seeds.map { s ->
            async { runCatching { radio(s.id) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
        RecommendationEngine.buildSmartMix(
            candidates = pool,
            seed = seed,
            state = state,
            likedTracks = likedTracks,
            playLog = playLog,
            dislikedIds = dislikedIds,
            limit = limit
        )
    }

    suspend fun resolveAudio(videoId: String): ResolvedStream {
        postPlayer(
            clientName = "IOS_PRODUCER",
            clientId = "92",
            clientVersion = "0.147.945",
            userAgent = PRODUCER_USER_AGENT,
            deviceExtra = mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iOS", "osVersion" to "18.3.2"),
            videoId = videoId
        )?.let { parseStream(it, PRODUCER_USER_AGENT) }?.let { return it }

        val vrUa = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        postPlayer(
            clientName = "ANDROID_VR",
            clientId = "28",
            clientVersion = "1.65.10",
            userAgent = vrUa,
            deviceExtra = mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L", "androidSdkVersion" to 32),
            videoId = videoId
        )?.let { parseStream(it, vrUa) }?.let { return it }

        throw IllegalStateException("Flux audio temporairement indisponible")
    }

    private fun parseStream(json: JSONObject, ua: String): ResolvedStream? {
        val status = json.optJSONObject("playabilityStatus")?.optString("status")
        if (status != "OK") return null
        val streaming = json.optJSONObject("streamingData") ?: return null
        val adaptive = streaming.optJSONArray("adaptiveFormats") ?: JSONArray()
        val formats = mutableListOf<AudioFormat>()
        for (i in 0 until adaptive.length()) {
            val raw = adaptive.optJSONObject(i) ?: continue
            val url = raw.optString("url")
            val mime = raw.optString("mimeType")
            if (url.isEmpty() || !mime.startsWith("audio/mp4")) continue
            val itag = raw.optInt("itag")
            val br = raw.optInt("averageBitrate").takeIf { it > 0 } ?: raw.optInt("bitrate")
            val kbps = (br / 1000.0).toInt().takeIf { it > 0 } ?: if (itag == 139) 48 else if (itag == 141) 256 else 128
            val sr = raw.optString("audioSampleRate").toIntOrNull() ?: raw.optInt("audioSampleRate", 44100)
            val len = raw.optString("contentLength").toLongOrNull() ?: raw.optLong("contentLength", 0L)
            val durMs = raw.optString("approxDurationMs").toDoubleOrNull() ?: raw.optDouble("approxDurationMs", 0.0)
            val durSecs = if (durMs > 1000.0) durMs / 1000.0 else null
            formats.add(AudioFormat(itag, url, "AAC", kbps, sr, len, false, ua, durSecs))
        }
        val videoDetailsLen = json.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toDoubleOrNull()
        val fmtDur = formats.firstNotNullOfOrNull { it.durationSeconds?.takeIf { d -> d > 1.0 } }
        val streamDuration = fmtDur ?: videoDetailsLen?.takeIf { it > 0.0 }
        if (formats.isEmpty()) {
            val hls = streaming.optString("hlsManifestUrl")
            if (hls.isNotEmpty()) {
                formats.add(AudioFormat(0, hls, "AAC HLS", 128, 44100, 0L, true, ua, streamDuration))
            }
        }
        if (formats.isEmpty()) return null
        val loudness = json.optJSONObject("playerConfig")?.optJSONObject("audioConfig")?.optDouble("loudnessDb")?.takeIf { !it.isNaN() }
        val expMs = formats.firstNotNullOfOrNull { f ->
            Regex("[?&]expire=(\\d+)").find(f.url)?.groupValues?.getOrNull(1)?.toLongOrNull()?.times(1000L)
        } ?: (System.currentTimeMillis() + 4 * 3600_000L)
        return ResolvedStream(formats, loudness, expMs - 600_000L, streamDuration)
    }

    fun pickFormat(resolved: ResolvedStream, quality: AudioQuality, isCellular: Boolean): Pair<AudioFormat, AudioQuality>? {
        val formats = resolved.formats
        if (formats.isEmpty()) return null
        val effective = when (quality) {
            AudioQuality.AUTO -> if (isCellular) AudioQuality.NORMAL else AudioQuality.ZS
            else -> quality
        }
        val picked = when (effective) {
            AudioQuality.LOW -> formats.firstOrNull { it.itag == 139 } ?: formats.minByOrNull { it.kbps }
            AudioQuality.NORMAL -> formats.firstOrNull { it.itag == 140 } ?: formats.maxByOrNull { it.kbps }
            AudioQuality.ZS, AudioQuality.AUTO -> formats.firstOrNull { it.itag == 141 } ?: formats.maxByOrNull { it.kbps }
        } ?: formats.first()
        return picked to effective
    }

    private fun browseSections(json: JSONObject): JSONArray {
        val contents = json.optJSONObject("contents") ?: return JSONArray()
        val sc = contents.optJSONObject("singleColumnBrowseResultsRenderer")
            ?: contents.optJSONObject("twoColumnBrowseResultsRenderer")?.optJSONObject("secondaryContents")
        val tabs = contents.optJSONObject("singleColumnBrowseResultsRenderer")?.optJSONArray("tabs")
        val list = tabs?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
            ?: sc?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
        return list ?: JSONArray()
    }

    private fun parseShelf(c: JSONObject?): Shelf? {
        c ?: return null
        val header = c.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            ?: c.optJSONObject("header")?.optJSONObject("musicShelfBasicHeaderRenderer")
        val title = runsText(header?.optJSONObject("title")).ifEmpty { runsText(c.optJSONObject("title")) }
        if (title.isEmpty()) return null
        val arr = c.optJSONArray("contents") ?: return null
        val tracks = mutableListOf<Track>()
        val cols = mutableListOf<CollectionItem>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            it.optJSONObject("musicResponsiveListItemRenderer")?.let { lr ->
                parseListItem(lr)?.let(tracks::add)
                return@let
            }
            val r = it.optJSONObject("musicTwoRowItemRenderer") ?: continue
            val thumb = hiRes(r.optJSONObject("thumbnailRenderer"))
            val vid = r.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotEmpty() }
            if (vid != null) {
                val subRuns = r.optJSONObject("subtitle")?.optJSONArray("runs")
                val parsed = artistOf(subRuns, runsText(r.optJSONObject("subtitle")))
                tracks.add(Track(vid, runsText(r.optJSONObject("title")), parsed.first, parsed.second, parsed.third, seconds = 0, thumbnail = thumb))
            } else {
                val bid = browseId(r)
                val kind = kindOf(bid)
                if (bid != null && kind != null) {
                    cols.add(CollectionItem(bid, kind, runsText(r.optJSONObject("title")), runsText(r.optJSONObject("subtitle")), thumb))
                }
            }
        }
        return if (tracks.isEmpty() && cols.isEmpty()) null else Shelf(title, title, tracks, cols)
    }

    private fun toCollection(r: JSONObject): CollectionItem? {
        val bid = browseId(r) ?: return null
        val kind = kindOf(bid) ?: return null
        val cols = r.optJSONArray("flexColumns") ?: JSONArray()
        val c0 = cols.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        val c1 = cols.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        return CollectionItem(bid, kind, runsText(c0), runsText(c1), hiRes(r.optJSONObject("thumbnail")))
    }

    private fun parseListItem(
        r: JSONObject?,
        fallbackArtist: String? = null,
        fallbackArtistId: String? = null,
        fallbackAlbum: String? = null,
        fallbackAlbumId: String? = null,
        fallbackThumb: String? = null
    ): Track? {
        r ?: return null
        val vid = videoIdOf(r) ?: return null
        val cols = r.optJSONArray("flexColumns") ?: JSONArray()
        val title = runsText(cols.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))
        val c1Runs = cols.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs")
        val fixedRuns = r.optJSONArray("fixedColumns")?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs")
        val parsed = artistOf(c1Runs, fallbackArtist)
        var dur = 0
        var albumName = fallbackAlbum.orEmpty()
        var albumId = fallbackAlbumId
        for (arr in listOfNotNull(c1Runs, fixedRuns)) {
            for (i in 0 until arr.length()) {
                val run = arr.optJSONObject(i) ?: continue
                val txt = run.optString("text")
                if (dur == 0) dur = parseDuration(txt)
                if (pageType(run) == "MUSIC_PAGE_TYPE_ALBUM") {
                    albumName = txt
                    albumId = browseId(run) ?: albumId
                }
            }
        }
        val thumb = hiRes(r.optJSONObject("thumbnail")).ifEmpty { fallbackThumb.orEmpty() }
        return Track(
            id = vid,
            title = title.ifEmpty { "Inconnu" },
            artist = parsed.first,
            artistId = parsed.second ?: fallbackArtistId,
            artists = parsed.third.takeIf { it.isNotEmpty() },
            album = albumName,
            albumId = albumId,
            seconds = dur,
            thumbnail = thumb
        )
    }

    private fun parsePanelItem(v: JSONObject): Track? {
        val vid = v.optString("videoId").takeIf { it.isNotEmpty() } ?: return null
        val runs = v.optJSONObject("longBylineText")?.optJSONArray("runs")
        val parsed = artistOf(runs, runsText(v.optJSONObject("shortBylineText")))
        val dur = parseDuration(runsText(v.optJSONObject("lengthText")))
        val thumb = hiRes(v.optJSONObject("thumbnail"))
        return Track(vid, runsText(v.optJSONObject("title")).ifEmpty { "Inconnu" }, parsed.first, parsed.second, parsed.third.takeIf { it.isNotEmpty() }, seconds = dur, thumbnail = thumb)
    }

    private fun artistOf(runs: JSONArray?, fallback: String?): Triple<String, String?, List<TrackArtist>> {
        val out = mutableListOf<TrackArtist>()
        val seen = mutableSetOf<String>()
        if (runs != null) {
            for (i in 0 until runs.length()) {
                val r = runs.optJSONObject(i) ?: continue
                if (pageType(r) == "MUSIC_PAGE_TYPE_ARTIST") {
                    val n = r.optString("text").trim()
                    if (n.isNotEmpty() && seen.add(n.lowercase())) {
                        out.add(TrackArtist(n, browseId(r)))
                    }
                }
            }
        }
        if (out.isEmpty() && !fallback.isNullOrBlank()) {
            val rawLeft = fallback.split("•").firstOrNull()?.trim().orEmpty()
            for (n in ArtistParser.splitArtistNames(rawLeft)) {
                if (seen.add(n.lowercase())) out.add(TrackArtist(n, null))
            }
        }
        val artist = if (out.isEmpty()) "Inconnu" else out.joinToString(", ") { it.name }
        val primaryId = out.firstOrNull { !it.browseId.isNullOrEmpty() }?.browseId
        return Triple(artist, primaryId, out)
    }

    private fun runsText(obj: JSONObject?): String {
        val runs = obj?.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
    }

    private fun videoIdOf(r: JSONObject): String? {
        r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotEmpty() }?.let { return it }
        return r.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.takeIf { it.isNotEmpty() }
    }

    private fun pageType(r: JSONObject?): String? =
        r?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
            ?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType")

    private fun browseId(r: JSONObject?): String? =
        (r?.optJSONObject("navigationEndpoint") ?: r?.optJSONObject("clickCommand"))
            ?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.isNotEmpty() }

    private fun kindOf(id: String?): CollectionKind? {
        id ?: return null
        return when {
            id.startsWith("MPRE") || id.startsWith("OLAK") -> CollectionKind.ALBUM
            id.startsWith("UC") -> CollectionKind.ARTIST
            id.startsWith("VL") || id.startsWith("PL") || id.startsWith("RD") -> CollectionKind.PLAYLIST
            else -> null
        }
    }

    private fun hiRes(container: JSONObject?): String {
        val list = container?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: container?.optJSONArray("thumbnails")
            ?: return ""
        val raw = list.optJSONObject(list.length() - 1)?.optString("url").orEmpty()
        return sizedThumb(raw, 544)
    }

    fun parseDuration(s: String?): Int {
        if (s.isNullOrBlank()) return 0
        val parts = s.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }
}

object LyricsClient {
    suspend fun fetch(track: Track): LyricsResult? = withContext(Dispatchers.IO) {
        val artist = URLEncoder.encode(ArtistParser.splitArtistNames(track.artist).firstOrNull() ?: track.artist, "UTF-8")
        val title = URLEncoder.encode(track.title, "UTF-8")
        val req = Request.Builder()
            .url("https://lrclib.net/api/get?artist_name=$artist&track_name=$title")
            .header("User-Agent", "Zsound-Android/0.0.1")
            .build()
        runCatching {
            YouTubeClient.okHttp.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val obj = JSONObject(res.body?.string() ?: return@use null)
                val syncedRaw = obj.optString("syncedLyrics")
                val plain = obj.optString("plainLyrics").takeIf { it.isNotBlank() }
                val synced = parseLRC(syncedRaw)
                if (synced != null || plain != null) LyricsResult(synced, plain) else null
            }
        }.getOrNull()
    }

    private fun parseLRC(raw: String): List<LyricLine>? {
        if (raw.isBlank()) return null
        val regex = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\](.*)")
        val lines = mutableListOf<LyricLine>()
        var idx = 0
        for (line in raw.lines()) {
            val m = regex.find(line) ?: continue
            val min = m.groupValues[1].toDoubleOrNull() ?: continue
            val sec = m.groupValues[2].toDoubleOrNull() ?: continue
            val txt = m.groupValues[3].trim()
            if (txt.isNotEmpty()) lines.add(LyricLine(idx++, min * 60.0 + sec, txt))
        }
        return lines.takeIf { it.isNotEmpty() }
    }
}
