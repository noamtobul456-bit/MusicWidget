package com.example.musicwidget

import android.graphics.Bitmap
import android.media.session.MediaController
import kotlinx.coroutines.flow.MutableStateFlow

enum class LyricsStatus { LOADING, FOUND, NONE }

/** Everything the widget needs to draw itself. */
data class PlayerState(
    val title: String,
    val artist: String,
    val packageName: String,
    val isPlaying: Boolean,
    /** Already blurred + darkened background, or null if the player gave no art. */
    val art: Bitmap?,
    val lyricsStatus: LyricsStatus,
    val prevLine: String?,
    val curLine: String?,
    val nextLine: String?,
)

/** In-process hand-off between the listener service and the widget. */
object PlayerStore {
    val flow = MutableStateFlow<PlayerState?>(null)

    @Volatile
    var controller: MediaController? = null
}
