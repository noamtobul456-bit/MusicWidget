package com.example.musicwidget

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

/** Fetches time-synced lyrics (LRC) from LRCLIB, a free lyrics database. No account needed. */
object LyricsRepository {

    private val cache = object : LinkedHashMap<String, List<LyricLine>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>>?): Boolean =
            size > 30
    }

    /** Blocking. Call from a background thread. Returns null if nothing was found. */
    fun fetch(title: String, artist: String, durationMs: Long): List<LyricLine>? {
        if (title.isBlank()) return null
        val key = "$artist|$title|${durationMs / 1000}"
        synchronized(cache) { cache[key]?.let { return it } }

        val result = try {
            search(cleanTitle(title), artist, durationMs)
        } catch (e: Exception) {
            null
        }
        if (!result.isNullOrEmpty()) synchronized(cache) { cache[key] = result }
        return result
    }

    private fun search(title: String, artist: String, durationMs: Long): List<LyricLine>? {
        val queries = ArrayList<String>()
        if (artist.isNotBlank()) {
            queries.add("track_name=${enc(title)}&artist_name=${enc(artist)}")
            queries.add("q=${enc("$artist $title")}")
        } else {
            queries.add("q=${enc(title)}")
        }

        for (q in queries) {
            val body = httpGet("https://lrclib.net/api/search?$q") ?: continue
            val arr = JSONArray(body)
            var bestLrc: String? = null
            var bestDiff = Long.MAX_VALUE
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.isNull("syncedLyrics")) continue
                val lrc = o.getString("syncedLyrics")
                if (lrc.isBlank()) continue
                val durSec = o.optDouble("duration", 0.0)
                val diff = if (durationMs > 0 && durSec > 0) {
                    abs(durSec * 1000 - durationMs).toLong()
                } else {
                    0L
                }
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestLrc = lrc
                }
            }
            if (bestLrc != null && (durationMs <= 0 || bestDiff <= 8000)) {
                val lines = parseLrc(bestLrc)
                if (lines.isNotEmpty()) return lines
            }
        }
        return null
    }

    private val timeTag = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")

    fun parseLrc(lrc: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in lrc.lines()) {
            val matches = timeTag.findAll(raw).toList()
            if (matches.isEmpty()) continue
            val text = raw.substring(matches.last().range.last + 1).trim()
            for (m in matches) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                out.add(LyricLine(min * 60_000 + sec * 1000 + ms, text.ifEmpty { "♪" }))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private val noise = Regex(
        "\\s*[(\\[](official|lyrics?|video|audio|visuali[sz]er|hd|4k|remaster)[^)\\]]*[)\\]]",
        RegexOption.IGNORE_CASE,
    )

    private fun cleanTitle(title: String): String = title.replace(noise, "").trim()

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun httpGet(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "MusicWidget/1.0 (personal Android widget)")
            if (conn.responseCode != 200) return null
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
