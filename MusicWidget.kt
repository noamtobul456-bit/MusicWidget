package com.example.musicwidget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.*
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.*
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider

class MusicWidget : GlanceAppWidget() {

    // Exact = we get the real size in dp, so we can switch layouts as you resize.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val state by PlayerStore.flow.collectAsState()
            WidgetContent(context, state)
        }
    }
}

private val Bright = Color.White
private val Dim = Color.White.copy(alpha = 0.55f)

private fun textStyle(sizeSp: Int, bold: Boolean, color: Color, align: TextAlign = TextAlign.Start) = TextStyle(
    color = ColorProvider(color),
    fontSize = sizeSp.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    textAlign = align,
)

@Composable
private fun WidgetContent(context: Context, state: PlayerState?) {
    val size = LocalSize.current
    val root = GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp)

    if (state == null) {
        IdleContent(context, root)
        return
    }

    // "Big" means roughly 4x2 cells or larger: that is where buttons + lyrics appear.
    val big = size.width >= 240.dp && size.height >= 100.dp
    val tall = big && size.height >= 180.dp
    val short = !big && size.height < 80.dp

    val openPlayer = context.packageManager.getLaunchIntentForPackage(state.packageName)
        ?: Intent(context, MainActivity::class.java)
    val art = state.art

    Box(
        modifier = root.clickable(actionStartActivity(openPlayer)),
        contentAlignment = Alignment.TopStart,
    ) {
        if (art != null) {
            Image(
                provider = ImageProvider(art),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(modifier = GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF24242B)))) {}
        }

        when {
            tall -> TallLayout(state)
            big -> WideLayout(state, size)
            short -> ShortLayout(state)
            else -> SmallLayout(state)
        }
    }
}

// ------------------------------------------------------------------ nothing playing

@Composable
private fun IdleContent(context: Context, root: GlanceModifier) {
    Box(
        modifier = root
            .background(ImageProvider(R.drawable.glass_bg))
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                provider = ImageProvider(R.drawable.ic_music_note),
                contentDescription = null,
                modifier = GlanceModifier.size(28.dp),
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = "Nothing playing",
                style = textStyle(13, true, Bright, TextAlign.Center),
            )
        }
    }
}

// ------------------------------------------------------------------ small layouts

/** Roughly 2x2: name, artist, play/pause. */
@Composable
private fun SmallLayout(state: PlayerState) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(12.dp)) {
        Text(text = state.title, style = textStyle(14, true, Bright), maxLines = 2)
        Text(text = state.artist, style = textStyle(12, false, Dim), maxLines = 1)
        Spacer(modifier = GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(modifier = GlanceModifier.defaultWeight())
            PlayPauseButton(state.isPlaying, 40.dp)
        }
    }
}

/** Thin strips (one cell tall): text on the left, play/pause on the right. */
@Composable
private fun ShortLayout(state: PlayerState) {
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(text = state.title, style = textStyle(13, true, Bright), maxLines = 1)
            Text(text = state.artist, style = textStyle(11, false, Dim), maxLines = 1)
        }
        PlayPauseButton(state.isPlaying, 36.dp)
    }
}

// ------------------------------------------------------------------ big layouts

/** Wide but not very tall (like 4x2): info + buttons on the left, lyrics on the right. */
@Composable
private fun WideLayout(state: PlayerState, size: DpSize) {
    val leftWidth = maxOf(size.width * 0.42f, 112.dp)
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = GlanceModifier.width(leftWidth).fillMaxHeight()) {
            Text(text = state.title, style = textStyle(14, true, Bright), maxLines = 2)
            Text(text = state.artist, style = textStyle(12, false, Dim), maxLines = 1)
            Spacer(modifier = GlanceModifier.defaultWeight())
            Controls(state.isPlaying, compact = true, modifier = GlanceModifier)
        }
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(
            modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LyricsBlock(state, bigText = false, centered = false)
        }
    }
}

/** Tall (4x3, 4x4 ...): info on top, lyrics in the middle, buttons at the bottom. */
@Composable
private fun TallLayout(state: PlayerState) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(14.dp)) {
        Text(text = state.title, style = textStyle(16, true, Bright), maxLines = 1)
        Text(text = state.artist, style = textStyle(13, false, Dim), maxLines = 1)
        Column(
            modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LyricsBlock(state, bigText = true, centered = true)
        }
        Controls(state.isPlaying, compact = false, modifier = GlanceModifier.fillMaxWidth(), centered = true)
    }
}

/** Previous line (small, dim), current line (big, bold, bright), next line (small, dim). */
@Composable
private fun LyricsBlock(state: PlayerState, bigText: Boolean, centered: Boolean) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    val fill = GlanceModifier.fillMaxWidth()
    when (state.lyricsStatus) {
        LyricsStatus.LOADING ->
            Text(text = "Loading lyrics…", modifier = fill, style = textStyle(12, false, Dim, align))

        LyricsStatus.NONE ->
            Text(text = "No lyrics found", modifier = fill, style = textStyle(12, false, Dim, align))

        LyricsStatus.FOUND -> {
            val smallSize = if (bigText) 13 else 11
            val currentSize = if (bigText) 20 else 15
            val prev = state.prevLine
            val next = state.nextLine
            if (prev != null) {
                Text(text = prev, modifier = fill, style = textStyle(smallSize, false, Dim, align), maxLines = 1)
            }
            Text(
                text = state.curLine.orEmpty(),
                modifier = fill.padding(vertical = 3.dp),
                style = textStyle(currentSize, true, Bright, align),
                maxLines = 2,
            )
            if (next != null) {
                Text(text = next, modifier = fill, style = textStyle(smallSize, false, Dim, align), maxLines = 1)
            }
        }
    }
}

// ------------------------------------------------------------------ buttons

@Composable
private fun Controls(isPlaying: Boolean, compact: Boolean, modifier: GlanceModifier, centered: Boolean = false) {
    val side = if (compact) 30.dp else 40.dp
    val middle = if (compact) 36.dp else 48.dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        CircleButton(R.drawable.ic_prev, "Previous", side, actionRunCallback<PrevAction>(), filled = false)
        Spacer(modifier = GlanceModifier.width(4.dp))
        PlayPauseButton(isPlaying, middle)
        Spacer(modifier = GlanceModifier.width(4.dp))
        CircleButton(R.drawable.ic_next, "Next", side, actionRunCallback<NextAction>(), filled = false)
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, size: Dp) {
    CircleButton(
        iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
        description = if (isPlaying) "Pause" else "Play",
        size = size,
        onClick = actionRunCallback<PlayPauseAction>(),
        filled = true,
    )
}

@Composable
private fun CircleButton(iconRes: Int, description: String, size: Dp, onClick: Action, filled: Boolean) {
    val base = GlanceModifier.size(size)
    val shaped = if (filled) base.background(ImageProvider(R.drawable.btn_circle)) else base
    Box(
        modifier = shaped.clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = description,
            modifier = GlanceModifier.size(size * 0.55f),
        )
    }
}
