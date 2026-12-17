package app.zsound.android.player

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import app.zsound.android.data.LibraryRepository
import app.zsound.android.data.OfflineRepository
import app.zsound.android.data.RecommendationEngine
import app.zsound.android.data.SavedSession
import app.zsound.android.data.YouTubeClient
import app.zsound.android.model.AudioQuality
import app.zsound.android.model.PlaySource
import app.zsound.android.model.RepeatMode
import app.zsound.android.model.ResolvedStream
import app.zsound.android.model.StreamMeta
import app.zsound.android.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

data class PlayerUiState(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val current: Track? = null,
    val source: PlaySource? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val streamMeta: StreamMeta? = null,
    val toastMessage: String? = null
)

@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    private val library: LibraryRepository,
    private val offline: OfflineRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val audioAttrs = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

    private var activePlayer: ExoPlayer = buildPlayer()
    private var standbyPlayer: ExoPlayer = buildPlayer()
    var onSessionPlayerChanged: ((Player) -> Unit)? = null

    private val streamCache = mutableMapOf<String, ResolvedStream>()
    private var originalOrder: List<Track>? = null
    private var loadJob: Job? = null
    private var standbyJob: Job? = null
    private var crossfadeJob: Job? = null
    private var toastJob: Job? = null
    private var mixJob: Job? = null

    private var activeLoudnessDb: Double? = null
    private var outgoingLoudnessDb: Double? = null
    private var activeAuthoritativeDuration: Double? = null
    private var standbyIndex: Int? = null
    private var standbyTrack: Track? = null
    private var standbyLoudnessDb: Double? = null
    private var standbyAuthoritativeDuration: Double? = null
    private var standbyStreamMeta: StreamMeta? = null
    private var standbyReady = false
    private var isCrossfading = false
    private var listenedTrack: Track? = null
    private var listenedSeconds = 0
    private var lastWholeSecond = -1
    private var serviceBound = false
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var retriedFallbackForTrackId: String? = null

    private val activeListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                _state.update { it.copy(isLoading = false) }
                refreshDurationFromActive()
                triggerProactivePreload()
            } else if (playbackState == Player.STATE_ENDED) {
                handleTrackEnded()
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            _state.update { it.copy(isPlaying = playing) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val cur = _state.value.current
            if (cur != null && retriedFallbackForTrackId != cur.id) {
                retriedFallbackForTrackId = cur.id
                streamCache.remove(cur.id)
                val resumeMs = runCatching { activePlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
                loadJob?.cancel()
                loadJob = scope.launch {
                    loadAndPlay(cur, resumeMs, forceNormalQuality = true)
                }
                return
            }
            _state.update { it.copy(isLoading = false, isPlaying = false) }
            showToast("Lecture impossible (${error.errorCodeName})")
        }
    }

    init {
        activePlayer.addListener(activeListener)
        val p = library.prefs.value
        _state.update { it.copy(shuffle = p.shuffle, repeatMode = p.repeatMode) }
        restoreSession()
        startTicker()
    }

    fun currentSessionPlayer(): Player = activePlayer

    private fun buildPlayer(): ExoPlayer {
        val httpFactory = OkHttpDataSource.Factory(YouTubeClient.okHttp)
            .setUserAgent(YouTubeClient.PRODUCER_USER_AGENT)
        val dsFactory = DefaultDataSource.Factory(context, httpFactory)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 45_000, 600, 1_200)
            .build()
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    private fun ensureServiceStarted() {
        if (serviceBound) return
        serviceBound = true
        runCatching {
            val token = SessionToken(context, ComponentName(context, ZsoundPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            controllerFuture = future
            future.addListener({
                runCatching { future.get() }
            }, ContextCompat.getMainExecutor(context))
        }.onFailure {
            serviceBound = false
        }
    }

    private fun startTicker() {
        scope.launch {
            while (true) {
                delay(250)
                runCatching {
                    val s = _state.value
                    if (s.current != null && activePlayer.playbackState != Player.STATE_IDLE) {
                        val posSec = max(0.0, activePlayer.currentPosition / 1000.0)
                        val playerDurSec = activePlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000.0) ?: 0.0
                        val dur = resolveDuration(
                            trackSeconds = s.current.seconds,
                            streamDuration = activeAuthoritativeDuration,
                            assetDuration = playerDurSec
                        )
                        if (s.isPlaying) {
                            val whole = posSec.toInt()
                            if (whole != lastWholeSecond) {
                                lastWholeSecond = whole
                                listenedSeconds++
                            }
                        }
                        _state.update { it.copy(currentTimeSec = posSec, durationSec = max(dur, it.durationSec.takeIf { d -> abs(d - dur) < 1.0 } ?: dur)) }
                        checkCrossfadeWindow(posSec, dur)
                    }
                }
            }
        }
    }

    private fun refreshDurationFromActive() {
        val cur = _state.value.current ?: return
        val playerDur = activePlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000.0)
        val resolved = resolveDuration(cur.seconds, activeAuthoritativeDuration, playerDur)
        if (resolved > 0) {
            activeAuthoritativeDuration = resolved
            _state.update { it.copy(durationSec = resolved) }
        }
    }

    private fun resolveDuration(trackSeconds: Int, streamDuration: Double?, assetDuration: Double?): Double {
        val validStream = if (streamDuration != null && streamDuration.isFinite() && streamDuration > 0) streamDuration else 0.0
        val validTrack = if (trackSeconds > 0) trackSeconds.toDouble() else 0.0
        val bestKnown = if (validStream > 0) validStream else validTrack
        val validAsset = if (assetDuration != null && assetDuration.isFinite() && assetDuration > 0) assetDuration else 0.0
        if (bestKnown > 0) {
            if (validAsset > 0 && abs(validAsset - bestKnown) <= 3.0) return validAsset
            return bestKnown
        }
        return validAsset
    }

    fun playList(tracks: List<Track>, startAt: Int = 0, source: PlaySource? = null, overrideShuffle: Boolean? = null) {
        if (tracks.isEmpty()) return
        ensureServiceStarted()
        cancelCrossfade()
        mixJob?.cancel()
        val shuffleNow = overrideShuffle ?: _state.value.shuffle
        if (overrideShuffle != null) {
            library.updatePrefs { it.copy(shuffle = overrideShuffle) }
        }
        val safeIdx = startAt.coerceIn(tracks.indices)
        val nextQueue: List<Track>
        val startIdx: Int
        if (shuffleNow) {
            originalOrder = tracks
            val chosen = tracks[safeIdx]
            val rest = tracks.filterIndexed { idx, _ -> idx != safeIdx }.shuffled()
            nextQueue = listOf(chosen) + rest
            startIdx = 0
        } else {
            originalOrder = null
            nextQueue = tracks
            startIdx = safeIdx
        }
        _state.update { it.copy(queue = nextQueue, source = source, shuffle = shuffleNow) }
        playAt(startIdx, autoplay = true)
    }

    fun playMix(seed: Track, title: String? = null) {
        ensureServiceStarted()
        cancelCrossfade()
        mixJob?.cancel()
        if (library.prefs.value.offlineMode) {
            val localPool = offline.entries.value.map { it.track }.filter { it.id != seed.id }
            val ranked = (listOf(seed) + localPool).take(30)
            _state.update {
                it.copy(
                    queue = ranked,
                    source = PlaySource(title ?: "Hors-ligne · ${seed.title}", app.zsound.android.model.CollectionKind.DOWNLOADS, seed.id),
                    shuffle = false
                )
            }
            originalOrder = null
            playAt(0, autoplay = true)
            return
        }
        _state.update {
            it.copy(
                queue = listOf(seed),
                source = PlaySource(title ?: "Mix ${seed.title}", app.zsound.android.model.CollectionKind.RADIO, seed.id),
                shuffle = false
            )
        }
        originalOrder = null
        playAt(0, autoplay = true)
        mixJob = scope.launch {
            val lib = library.library.value
            val mix = YouTubeClient.buildMix(
                seed = seed,
                state = lib.recommendationState,
                likedTracks = lib.likes,
                playLog = lib.playLog,
                dislikedIds = lib.dislikedTrackIds.toSet(),
                limit = 30
            )
            if (_state.value.current?.id == seed.id && mix.isNotEmpty()) {
                val existing = _state.value.queue.map { it.id }.toSet()
                val added = mix.filterNot { existing.contains(it.id) }
                if (added.isNotEmpty()) {
                    _state.update { it.copy(queue = it.queue + added) }
                }
            }
        }
    }

    fun playAt(i: Int, autoplay: Boolean = true, resumeMs: Long = 0L) {
        val q = _state.value.queue
        if (i !in q.indices) return
        ensureServiceStarted()
        cancelCrossfade()
        loadJob?.cancel()
        commitListen()
        val track = q[i]
        listenedTrack = track
        listenedSeconds = 0
        lastWholeSecond = -1
        activeLoudnessDb = null
        retriedFallbackForTrackId = null
        activeAuthoritativeDuration = if (track.seconds > 0) track.seconds.toDouble() else null
        runCatching {
            activePlayer.pause()
            activePlayer.clearMediaItems()
        }
        _state.update {
            it.copy(
                index = i,
                current = track,
                isLoading = autoplay,
                isPlaying = false,
                currentTimeSec = resumeMs / 1000.0,
                durationSec = track.seconds.toDouble(),
                streamMeta = null
            )
        }
        if (!autoplay) {
            saveSession()
            return
        }
        library.recordTrackPlay(track)
        saveSession()
        loadJob = scope.launch {
            loadAndPlay(track, resumeMs)
        }
    }

    private suspend fun loadAndPlay(track: Track, resumeMs: Long, forceNormalQuality: Boolean = false) {
        runCatching {
            val prefs = library.prefs.value
            val localFile = offline.getLocalAudioFile(track.id)
            if (localFile != null) {
                val entry = offline.getEntry(track.id)
                val q = entry?.quality ?: prefs.downloadQuality
                val authDur = resolveDuration(track.seconds, null, null)
                if (authDur > 0) {
                    activeAuthoritativeDuration = authDur
                    _state.update { it.copy(durationSec = authDur) }
                }
                activeLoudnessDb = null
                applyVolume(null)
                val localUri = Uri.fromFile(localFile).toString()
                val coverUri = offline.getLocalCoverFile(track.id)?.let(Uri::fromFile)
                activePlayer.setMediaSource(buildMediaSource(track, localUri, "", artworkUriOverride = coverUri))
                if (resumeMs > 1000L) activePlayer.seekTo(resumeMs)
                activePlayer.playbackParameters = PlaybackParameters(prefs.playbackSpeed.toFloat())
                activePlayer.prepare()
                activePlayer.playWhenReady = true
                _state.update {
                    it.copy(
                        streamMeta = StreamMeta(
                            requestedQuality = q,
                            effectiveQuality = q,
                            codec = entry?.codec ?: "AAC",
                            kbps = entry?.kbps ?: 256,
                            sampleRate = entry?.sampleRate ?: 44100,
                            networkLabel = "Hors-ligne"
                        )
                    )
                }
                return
            }

            if (prefs.offlineMode) {
                _state.update { it.copy(isLoading = false, isPlaying = false) }
                showToast("Mode hors-ligne actif · Titre non téléchargé")
                return
            }

            val resolved = resolveCached(track.id)
            if (_state.value.current?.id != track.id) return
            val isCell = isCellular()
            val requested = if (forceNormalQuality) AudioQuality.NORMAL else if (isCell) prefs.cellularQuality else prefs.wifiQuality
            val (fmt, effective) = YouTubeClient.pickFormat(resolved, requested, isCell)
                ?: throw IllegalStateException("Aucun flux audio disponible")

            val authDur = resolveDuration(track.seconds, fmt.durationSeconds ?: resolved.durationSeconds, null)
            if (authDur > 0) {
                activeAuthoritativeDuration = authDur
                _state.update { it.copy(durationSec = authDur) }
            }
            activeLoudnessDb = resolved.loudnessDb
            applyVolume(resolved.loudnessDb)
            activePlayer.setMediaSource(buildMediaSource(track, fmt.url, fmt.userAgent))
            if (resumeMs > 1000L) activePlayer.seekTo(resumeMs)
            activePlayer.playbackParameters = PlaybackParameters(prefs.playbackSpeed.toFloat())
            activePlayer.prepare()
            activePlayer.playWhenReady = true
            _state.update {
                it.copy(
                    streamMeta = StreamMeta(
                        requestedQuality = requested,
                        effectiveQuality = effective,
                        codec = fmt.codec,
                        kbps = fmt.kbps,
                        sampleRate = fmt.sampleRate,
                        networkLabel = if (isCell) "Cellulaire" else "Wi-Fi"
                    )
                )
            }
        }.onFailure { err ->
            if (_state.value.current?.id == track.id) {
                _state.update { it.copy(isLoading = false, isPlaying = false) }
                showToast(err.message ?: "Flux audio indisponible")
            }
        }
    }

    private fun buildMediaSource(
        track: Track,
        url: String,
        userAgent: String,
        artworkUriOverride: Uri? = null
    ): MediaSource {
        val httpFactory = OkHttpDataSource.Factory(YouTubeClient.okHttp)
            .setUserAgent(userAgent.ifBlank { YouTubeClient.PRODUCER_USER_AGENT })
        val dsFactory = DefaultDataSource.Factory(context, httpFactory)
        return DefaultMediaSourceFactory(dsFactory).createMediaSource(buildMediaItem(track, url, artworkUriOverride))
    }

    private fun buildMediaItem(track: Track, url: String, artworkUriOverride: Uri? = null): MediaItem {
        val artUri = artworkUriOverride ?: track.thumbnail.takeIf { it.isNotEmpty() }?.let(Uri::parse)
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album.ifEmpty { _state.value.source?.title ?: "Zsound" })
            .setArtworkUri(artUri)
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(url)
            .setMediaMetadata(meta)
            .build()
    }

    fun togglePlayPause() {
        val cur = _state.value.current ?: return
        if (activePlayer.mediaItemCount == 0) {
            playAt(_state.value.index, autoplay = true, resumeMs = (_state.value.currentTimeSec * 1000).toLong())
            return
        }
        val play = !_state.value.isPlaying
        activePlayer.playWhenReady = play
        if (!play) {
            cancelCrossfade()
            commitListen()
        }
        saveSession()
    }

    fun next(manual: Boolean = true) {
        if (isCrossfading) {
            finishCrossfade()
        }
        val s = _state.value
        val cur = s.current
        if (manual && cur != null && (s.isPlaying || listenedSeconds > 0) && s.currentTimeSec < 30.0) {
            library.recordEarlySkip(cur)
        }
        val targetIdx = when {
            s.queue.indices.contains(s.index + 1) -> s.index + 1
            s.repeatMode == RepeatMode.ALL && s.queue.isNotEmpty() -> 0
            else -> null
        }
        when {
            targetIdx != null -> {
                if (standbyReady && standbyIndex == targetIdx && standbyTrack?.id == s.queue[targetIdx].id) {
                    promoteStandbyInstant()
                } else {
                    playAt(targetIdx)
                }
            }
            library.prefs.value.autoplay && !library.prefs.value.offlineMode && s.repeatMode == RepeatMode.OFF && cur != null -> {
                scope.launch {
                    val lib = library.library.value
                    val added = YouTubeClient.buildMix(cur, lib.recommendationState, lib.likes, lib.playLog, lib.dislikedTrackIds.toSet(), 25)
                    val existing = _state.value.queue.map { it.id }.toSet()
                    val fresh = added.filterNot { existing.contains(it.id) }
                    if (fresh.isNotEmpty()) {
                        val nextIdx = _state.value.queue.size
                        _state.update { it.copy(queue = it.queue + fresh) }
                        playAt(nextIdx)
                    } else {
                        activePlayer.playWhenReady = false
                    }
                }
            }
            else -> {
                activePlayer.playWhenReady = false
                seekTo(0.0)
            }
        }
    }

    fun previous() {
        val s = _state.value
        if (s.currentTimeSec > 3.0 || s.index <= 0) seekTo(0.0) else playAt(s.index - 1)
    }

    fun seekTo(seconds: Double) {
        cancelCrossfade()
        val ms = max(0L, (seconds * 1000.0).toLong())
        activePlayer.seekTo(ms)
        _state.update { it.copy(currentTimeSec = max(0.0, seconds)) }
    }

    fun toggleShuffle() {
        val cur = _state.value.current
        val next = !_state.value.shuffle
        library.updatePrefs { it.copy(shuffle = next) }
        if (cur == null) {
            _state.update { it.copy(shuffle = next) }
            return
        }
        val q = _state.value.queue
        val idx = _state.value.index
        if (next) {
            originalOrder = q
            val upcoming = q.drop(idx + 1).shuffled()
            _state.update { it.copy(shuffle = true, queue = q.take(idx + 1) + upcoming) }
        } else {
            val orig = originalOrder ?: q
            originalOrder = null
            val newIdx = orig.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
            _state.update { it.copy(shuffle = false, queue = orig, index = newIdx) }
        }
        showToast(if (next) "Lecture aléatoire activée" else "Lecture aléatoire désactivée")
    }

    fun cycleRepeat() {
        val next = _state.value.repeatMode.next
        library.updatePrefs { it.copy(repeatMode = next) }
        _state.update { it.copy(repeatMode = next) }
        showToast(next.toastFR)
    }

    fun playNext(track: Track) {
        val s = _state.value
        if (s.current == null) {
            playList(listOf(track), source = PlaySource(track.title, app.zsound.android.model.CollectionKind.SHELF))
            return
        }
        val mutable = s.queue.toMutableList()
        mutable.add((s.index + 1).coerceAtMost(mutable.size), track)
        _state.update { it.copy(queue = mutable) }
        showToast("Sera lu ensuite")
    }

    fun addToQueue(track: Track) {
        val s = _state.value
        if (s.current == null) {
            playList(listOf(track), source = PlaySource(track.title, app.zsound.android.model.CollectionKind.SHELF))
            return
        }
        _state.update { it.copy(queue = it.queue + track) }
        showToast("Ajouté à la file d'attente")
    }

    fun setCrossfadeSeconds(sec: Double) {
        library.updatePrefs { it.copy(crossfadeSeconds = sec) }
    }

    fun setNormalizeVolume(on: Boolean) {
        library.updatePrefs { it.copy(normalizeVolume = on) }
        applyVolume(activeLoudnessDb)
    }

    fun setPlaybackSpeed(speed: Double) {
        library.updatePrefs { it.copy(playbackSpeed = speed) }
        activePlayer.playbackParameters = PlaybackParameters(speed.toFloat())
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _state.update { it.copy(toastMessage = msg) }
        toastJob = scope.launch {
            delay(2400)
            _state.update { it.copy(toastMessage = null) }
        }
    }

    private fun handleTrackEnded() {
        if (isCrossfading) {
            finishCrossfade()
        }
        if (_state.value.repeatMode == RepeatMode.ONE) {
            commitListen()
            listenedTrack = _state.value.current
            listenedSeconds = 0
            activePlayer.seekTo(0)
            activePlayer.playWhenReady = true
            return
        }
        next(manual = false)
    }

    private fun checkCrossfadeWindow(posSec: Double, durSec: Double) {
        val cf = library.prefs.value.crossfadeSeconds
        val s = _state.value
        if (cf <= 0 || !s.isPlaying || s.repeatMode == RepeatMode.ONE || durSec <= cf + 3.0) return
        val remaining = max(0.0, durSec - posSec)
        val nextIdx = when {
            s.queue.indices.contains(s.index + 1) -> s.index + 1
            s.repeatMode == RepeatMode.ALL && s.queue.isNotEmpty() && s.index != 0 -> 0
            else -> null
        } ?: return

        if (!isCrossfading && remaining <= cf + 14.0 && standbyIndex != nextIdx) {
            prepareStandby(nextIdx)
        }
        if (!isCrossfading && remaining <= cf && remaining > 0.25 && standbyIndex == nextIdx && standbyReady) {
            beginCrossfade(min(cf, remaining))
        }
    }

    private fun prepareStandby(nextIdx: Int) {
        val q = _state.value.queue
        if (nextIdx !in q.indices) return
        standbyJob?.cancel()
        standbyIndex = nextIdx
        standbyTrack = q[nextIdx]
        standbyReady = false
        val nextTrack = q[nextIdx]
        standbyJob = scope.launch {
            runCatching {
                val prefs = library.prefs.value
                val localFile = offline.getLocalAudioFile(nextTrack.id)
                if (localFile != null) {
                    val entry = offline.getEntry(nextTrack.id)
                    val q = entry?.quality ?: prefs.downloadQuality
                    standbyLoudnessDb = null
                    standbyAuthoritativeDuration = resolveDuration(nextTrack.seconds, null, null).takeIf { it > 0 }
                    standbyStreamMeta = StreamMeta(q, q, entry?.codec ?: "AAC", entry?.kbps ?: 256, entry?.sampleRate ?: 44100, "Hors-ligne")
                    standbyPlayer.volume = 0f
                    val coverUri = offline.getLocalCoverFile(nextTrack.id)?.let(Uri::fromFile)
                    standbyPlayer.setMediaSource(buildMediaSource(nextTrack, Uri.fromFile(localFile).toString(), "", artworkUriOverride = coverUri))
                    standbyPlayer.prepare()
                    standbyReady = true
                    return@launch
                }
                if (prefs.offlineMode) {
                    standbyIndex = null
                    standbyTrack = null
                    return@launch
                }

                val resolved = resolveCached(nextTrack.id)
                if (standbyIndex != nextIdx || standbyTrack?.id != nextTrack.id) return@launch
                val isCell = isCellular()
                val req = if (isCell) prefs.cellularQuality else prefs.wifiQuality
                val (fmt, eff) = YouTubeClient.pickFormat(resolved, req, isCell) ?: return@launch
                standbyLoudnessDb = resolved.loudnessDb
                standbyAuthoritativeDuration = resolveDuration(nextTrack.seconds, fmt.durationSeconds ?: resolved.durationSeconds, null).takeIf { it > 0 }
                standbyStreamMeta = StreamMeta(req, eff, fmt.codec, fmt.kbps, fmt.sampleRate, if (isCell) "Cellulaire" else "Wi-Fi")
                standbyPlayer.volume = 0f
                standbyPlayer.setMediaSource(buildMediaSource(nextTrack, fmt.url, fmt.userAgent))
                standbyPlayer.prepare()
                standbyReady = true
            }
        }
    }

    private fun triggerProactivePreload() {
        if (isCrossfading) return
        val s = _state.value
        val q = s.queue
        val nextIdx = when {
            q.indices.contains(s.index + 1) -> s.index + 1
            s.repeatMode == RepeatMode.ALL && q.isNotEmpty() && s.index != 0 -> 0
            else -> null
        }
        if (nextIdx != null && standbyIndex != nextIdx) {
            prepareStandby(nextIdx)
        }
        if (library.prefs.value.offlineMode) return
        for (offset in 1..2) {
            val idx = s.index + offset
            if (idx !in q.indices) break
            val id = q[idx].id
            scope.launch { runCatching { resolveCached(id) } }
        }
    }

    private fun beginCrossfade(durSec: Double) {
        val nextIdx = standbyIndex
        val nextTrack = standbyTrack
        if (isCrossfading || nextIdx == null || nextTrack == null || nextIdx !in _state.value.queue.indices) return

        // Switch UI, scrubber & MediaSession immediately to the incoming track (Spotify-style UX)
        isCrossfading = true
        commitListen()
        activePlayer.removeListener(activeListener)

        standbyPlayer.volume = 0f
        standbyPlayer.playbackParameters = PlaybackParameters(library.prefs.value.playbackSpeed.toFloat())
        standbyPlayer.playWhenReady = true

        val outgoingPlayer = activePlayer
        activePlayer = standbyPlayer
        standbyPlayer = outgoingPlayer
        activePlayer.addListener(activeListener)
        onSessionPlayerChanged?.invoke(activePlayer)

        outgoingLoudnessDb = activeLoudnessDb
        activeLoudnessDb = standbyLoudnessDb
        activeAuthoritativeDuration = standbyAuthoritativeDuration

        listenedTrack = nextTrack
        listenedSeconds = 0
        lastWholeSecond = -1
        _state.update {
            it.copy(
                index = nextIdx,
                current = nextTrack,
                streamMeta = standbyStreamMeta,
                isPlaying = true,
                isLoading = false,
                currentTimeSec = max(0.0, activePlayer.currentPosition / 1000.0),
                durationSec = activeAuthoritativeDuration ?: nextTrack.seconds.toDouble()
            )
        }
        standbyIndex = null
        standbyTrack = null
        standbyReady = false
        standbyLoudnessDb = null
        standbyAuthoritativeDuration = null
        standbyStreamMeta = null
        library.recordTrackPlay(nextTrack)
        saveSession()

        val startMs = System.currentTimeMillis()
        val fadeMs = max(500L, (durSec * 1000.0).toLong())
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            while (isCrossfading) {
                val t = ((System.currentTimeMillis() - startMs).toDouble() / fadeMs).coerceIn(0.0, 1.0)
                val angle = t * PI / 2.0
                // standbyPlayer = outgoing track (fade-out), activePlayer = incoming track (fade-in)
                standbyPlayer.volume = (cos(angle).toFloat()) * gainFor(outgoingLoudnessDb)
                activePlayer.volume = (sin(angle).toFloat()) * gainFor(activeLoudnessDb)
                if (t >= 1.0) {
                    finishCrossfade()
                    break
                }
                delay(33)
            }
        }
    }

    private fun finishCrossfade() {
        crossfadeJob?.cancel()
        isCrossfading = false
        outgoingLoudnessDb = null
        standbyPlayer.pause()
        standbyPlayer.clearMediaItems()
        activePlayer.volume = gainFor(activeLoudnessDb)
        triggerProactivePreload()
    }

    private fun promoteStandbyInstant() {
        val nextIdx = standbyIndex ?: return
        val nextTrack = standbyTrack ?: return
        if (nextIdx !in _state.value.queue.indices) return
        commitListen()
        activePlayer.removeListener(activeListener)
        activePlayer.pause()
        activePlayer.clearMediaItems()

        val oldActive = activePlayer
        activePlayer = standbyPlayer
        standbyPlayer = oldActive
        activePlayer.addListener(activeListener)
        onSessionPlayerChanged?.invoke(activePlayer)

        activeLoudnessDb = standbyLoudnessDb
        activeAuthoritativeDuration = standbyAuthoritativeDuration
        activePlayer.volume = gainFor(activeLoudnessDb)
        activePlayer.playbackParameters = PlaybackParameters(library.prefs.value.playbackSpeed.toFloat())
        activePlayer.playWhenReady = true

        listenedTrack = nextTrack
        listenedSeconds = 0
        lastWholeSecond = -1
        _state.update {
            it.copy(
                index = nextIdx,
                current = nextTrack,
                streamMeta = standbyStreamMeta,
                isPlaying = true,
                isLoading = false,
                currentTimeSec = 0.0,
                durationSec = activeAuthoritativeDuration ?: nextTrack.seconds.toDouble()
            )
        }
        standbyIndex = null
        standbyTrack = null
        standbyReady = false
        standbyLoudnessDb = null
        standbyAuthoritativeDuration = null
        standbyStreamMeta = null
        library.recordTrackPlay(nextTrack)
        saveSession()
        triggerProactivePreload()
    }

    private fun cancelCrossfade() {
        crossfadeJob?.cancel()
        standbyJob?.cancel()
        standbyPlayer.pause()
        standbyPlayer.clearMediaItems()
        standbyIndex = null
        standbyTrack = null
        standbyReady = false
        standbyLoudnessDb = null
        standbyAuthoritativeDuration = null
        standbyStreamMeta = null
        outgoingLoudnessDb = null
        isCrossfading = false
        applyVolume(activeLoudnessDb)
    }

    private fun gainFor(loudnessDb: Double?): Float {
        if (library.prefs.value.normalizeVolume && loudnessDb != null && loudnessDb > 0) {
            return min(1.0f, max(0.25f, 10.0.pow(-loudnessDb / 20.0).toFloat()))
        }
        return 1.0f
    }

    private fun applyVolume(loudnessDb: Double?) {
        if (!isCrossfading) activePlayer.volume = gainFor(loudnessDb)
    }

    private suspend fun resolveCached(videoId: String): ResolvedStream {
        val now = System.currentTimeMillis()
        streamCache[videoId]?.takeIf { it.expiresAtMs > now }?.let { return it }
        val res = YouTubeClient.resolveAudio(videoId)
        if (streamCache.size > 120) streamCache.clear()
        streamCache[videoId] = res
        return res
    }

    private fun commitListen() {
        listenedTrack?.takeIf { listenedSeconds >= 1 }?.let { library.recordListen(it, listenedSeconds) }
        listenedTrack = _state.value.current
        listenedSeconds = 0
    }

    private fun saveSession() {
        val s = _state.value
        if (s.queue.isEmpty() || s.index !in s.queue.indices) return
        library.saveSession(SavedSession(s.queue.take(150), s.index.coerceAtMost(149), (s.currentTimeSec * 1000).toLong(), s.source))
    }

    private fun restoreSession() {
        val saved = library.loadSession() ?: return
        if (saved.index !in saved.queue.indices) return
        val cur = saved.queue[saved.index]
        _state.update {
            it.copy(
                queue = saved.queue,
                index = saved.index,
                current = cur,
                source = saved.source,
                currentTimeSec = saved.timeSecondsCompat(),
                durationSec = cur.seconds.toDouble()
            )
        }
    }

    private fun SavedSession.timeSecondsCompat(): Double = positionMs / 1000.0

    private fun isCellular(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
