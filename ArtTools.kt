package com.example.musicwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL

/** Turns album art into a soft, darkened background for the widget. */
object ArtBlur {
    private const val SMALL = 48
    private const val OUT = 256

    fun blurOrNull(src: Bitmap): Bitmap? = try {
        blur(src)
    } catch (e: Exception) {
        null
    }

    private fun blur(src: Bitmap): Bitmap {
        val soft = if (src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            src
        }
        val side = minOf(soft.width, soft.height)
        val square = Bitmap.createBitmap(soft, (soft.width - side) / 2, (soft.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, SMALL, SMALL, true)

        val px = IntArray(SMALL * SMALL)
        small.getPixels(px, 0, SMALL, 0, 0, SMALL, SMALL)
        repeat(3) { boxBlur(px, SMALL, SMALL, 3) }
        val blurredSmall = Bitmap.createBitmap(px, SMALL, SMALL, Bitmap.Config.ARGB_8888)

        val out = Bitmap.createBitmap(OUT, OUT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(blurredSmall, null, Rect(0, 0, OUT, OUT), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawColor(0x66000000) // darken so white text is always readable
        return out
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int) {
        val tmp = IntArray(px.size)
        // horizontal pass: px -> tmp
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                for (k in -radius..radius) {
                    val c = px[y * w + (x + k).coerceIn(0, w - 1)]
                    a += c ushr 24; r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                }
                tmp[y * w + x] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        // vertical pass: tmp -> px
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                for (k in -radius..radius) {
                    val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                    a += c ushr 24; r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                }
                px[y * w + x] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
    }
}

/** Loads album art for players that only give a link instead of an image. Blocking. */
object ArtLoader {
    fun load(context: Context, uriString: String): Bitmap? = try {
        val uri = Uri.parse(uriString)
        val bytes: ByteArray? = when (uri.scheme) {
            "http", "https" -> {
                val conn = URL(uriString).openConnection() as HttpURLConnection
                try {
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.inputStream.use { it.readBytes() }
                } finally {
                    conn.disconnect()
                }
            }
            "content", "file", "android.resource" ->
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            else -> null
        }
        bytes?.let { decodeSampled(it, 512) }
    } catch (e: Exception) {
        null
    }

    private fun decodeSampled(bytes: ByteArray, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}
