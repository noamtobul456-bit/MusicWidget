package com.example.musicwidget

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Having notification access is what lets Android show us the active media sessions
 * (Spotify, YouTube Music, Prism, ...). This service watches them and feeds the widget.
 */
class MusicNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var sessionManager: MediaSessionManager? = null
    private val registrations = ArrayList<Pair<MediaController, MediaController.Callback>>()

    private var currentKey: String? = null
    private var uriTriedKey: String? = null
    private var lyrics: List<LyricLine>? = null
    private var lyricsJob: Job? = null
    private var artJob: Job? = null
    private var tickerJob: Job? = null

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            onSessionsChanged(controllers)
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val sm = getSystemService(MediaSessionManager::class.java)
        sessionManager = sm
        val me = ComponentName(this, MusicNotificationListener::class.java)
        try {
            sm.addOnActiveSessionsChangedListener(sessionsListener, me)
            onSessionsChanged(sm.getActiveSessions(me))
        } catch (e: SecurityException) {
            // Notification access not granted (yet).
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        unregisterAll()
        PlayerStore.controller = null
        push(null)
    }

    override fun onDestroy() {
        unregisterAll()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- sessions

    private fun unregisterAll() {
        for ((controller, cb) in registrations) {
            try {
                controller.unregisterCallback(cb)
            } catch (e: Exception) {
                // already gone
            }
        }
        registrations.clear()
    }

    private fun onSessionsChanged(controllers: List<MediaController>?) {
        unregisterAll()
        for (controller in controllers.orEmpty()) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = evaluate()
                override fun onMetadataChanged(metadata: MediaMetadata?) = evaluate()
                override fun onSessionDestroyed() = evaluate()
            }
            controller.registerCallback(cb)
            registrations.add(controller to cb)
        }
        evaluate()
    }

    private fun pickController(): MediaController? {
        val all = registrations.map { it.first }
        all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.let { return it }

        fun isPausedWithTrack(c: MediaController): Boolean {
            val st = c.playbackState?.state
            val paused = st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_BUFFERING
            return paused && c.metadata.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE).isNotEmpty()
        }

        // Nothing is playing: keep showing the player we were already on, if it is just paused.
        val previous = PlayerStore.controller
        if (previous != null) {
            all.firstOrNull { it.sessionToken == previous.sessionToken && isPausedWithTrack(it) }
                ?.let { return it }
        }
        return all.firstOrNull { isPausedWithTrack(it) }
    }

    private fun MediaMetadata?.text(vararg keys: String): String {
        if (this == null) return ""
        for (k in keys) {
            val v = getString(k)
            if (!v.isNullOrBlank()) return v
        }
        return ""
    }

    // ---------------------------------------------------------------- main update

    private fun evaluate() {
        val chosen = pickController()
        PlayerStore.controller = chosen

        if (chosen == null) {
            currentKey = null
            lyrics = null
            lyricsJob?.cancel()
            artJob?.cancel()
            tickerJob?.cancel()
            push(null)
            return
        }

        val md = chosen.metadata
        val title = md.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = md.text(
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
        )
        val duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val playing = chosen.playbackState?.state == PlaybackState.STATE_PLAYING
        val key = "${chosen.packageName}|$title|$artist|$duration"

        if (key != currentKey) {
            // New song: switch everything at once.
            currentKey = key
            lyrics = null
            artJob?.cancel()
            val art = md?.let { directArt(it) }?.let { ArtBlur.blurOrNull(it) }
            push(
                PlayerState(
                    title = title.ifBlank { "Unknown track" },
                    artist = artist,
                    packageName = chosen.packageName,
                    isPlaying = playing,
                    art = art,
                    lyricsStatus = LyricsStatus.LOADING,
                    prevLine = null,
                    curLine = null,
                    nextLine = null,
                ),
            )
            if (art == null) {
                uriTriedKey = key
                loadArtFromUri(key, md)
            }
            loadLyrics(key, title, artist, duration)
        } else {
            val s = PlayerStore.flow.value
            if (s != null) {
                var next = s.copy(isPlaying = playing)
                if (s.art == null) {
                    // Some players send the cover a moment after the title.
                    val art = md?.let { directArt(it) }?.let { ArtBlur.blurOrNull(it) }
                    if (art != null) {
                        next = next.copy(art = art)
                    } else if (uriTriedKey != key) {
                        uriTriedKey = key
                        loadArtFromUri(key, md)
                    }
                }
                push(next)
            }
        }
        restartTicker()
    }

    private fun directArt(md: MediaMetadata) =
        md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

    private fun loadArtFromUri(key: String, md: MediaMetadata?) {
        val uri = md.text(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )
        if (uri.isEmpty()) return
        artJob?.cancel()
        artJob = scope.launch {
            val bmp = withContext(Dispatchers.IO) { ArtLoader.load(applicationContext, uri) }
            if (bmp == null || key != currentKey) return@launch
            val blurred = ArtBlur.blurOrNull(bmp) ?: return@launch
            PlayerStore.flow.value?.let { push(it.copy(art = blurred)) }
        }
    }

    // ---------------------------------------------------------------- lyrics

    private fun loadLyrics(key: String, title: String, artist: String, durationMs: Long) {
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val found = withContext(Dispatchers.IO) { LyricsRepository.fetch(title, artist, durationMs) }
            if (key != currentKey) return@launch
            val s = PlayerStore.flow.value ?: return@launch
            if (found.isNullOrEmpty()) {
                lyrics = null
                push(s.copy(lyricsStatus = LyricsStatus.NONE, prevLine = null, curLine = null, nextLine = null))
            } else {
                lyrics = found
                push(s.copy(lyricsStatus = LyricsStatus.FOUND))
                restartTicker()
            }
        }
    }

    private fun positionMs(c: MediaController): Long {
        val st = c.playbackState ?: return 0L
        var pos = if (st.position < 0) 0L else st.position
        if (st.state == PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0) {
            val elapsed = SystemClock.elapsedRealtime() - st.lastPositionUpdateTime
            pos += (elapsed * st.playbackSpeed).toLong()
        }
        return pos
    }

    private fun lineIndex(lines: List<LyricLine>, posMs: Long): Int {
        val p = posMs + LEAD_MS
        var lo = 0
        var hi = lines.size - 1
        var ans = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= p) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    private fun applyLine(idx: Int) {
        val ls = lyrics ?: return
        val s = PlayerStore.flow.value ?: return
        push(
            s.copy(
                prevLine = ls.getOrNull(idx - 1)?.text,
                curLine = ls.getOrNull(idx)?.text,
                nextLine = ls.getOrNull(idx + 1)?.text,
            ),
        )
    }

    /** While a song with lyrics plays, wake up exactly when the next line starts. */
    private fun restartTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val c = PlayerStore.controller ?: return@launch
                val ls = lyrics
                if (ls.isNullOrEmpty()) return@launch

                val pos = positionMs(c)
                val idx = lineIndex(ls, pos)
                applyLine(idx)

                val st = c.playbackState
                if (st == null || st.state != PlaybackState.STATE_PLAYING) return@launch

                val speed = if (st.playbackSpeed > 0f) st.playbackSpeed else 1f
                val nextStart = ls.getOrNull(idx + 1)?.timeMs
                val wait = if (nextStart == null) {
                    3000L
                } else {
                    ((nextStart - LEAD_MS - pos) / speed).toLong()
                }
                delay(wait.coerceIn(150L, 4000L))
            }
        }
    }

    // ---------------------------------------------------------------- widget refresh

    private fun push(state: PlayerState?) {
        if (PlayerStore.flow.value == state) return
        PlayerStore.flow.value = state
        scope.launch { MusicWidget().updateAll(applicationContext) }
    }

    private companion object {
        /** Widgets redraw a touch late, so show each lyric line slightly early. */
        const val LEAD_MS = 400L
    }
}
