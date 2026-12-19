package dev.hyprdroid.launcher.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.audiofx.Visualizer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.hyprdroid.launcher.ui.theme.Hypr
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Album art of the active session, drawn by Core; the module only placed the node. */
@Composable
internal fun MediaArtView(modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext
    val art by produceState<Bitmap?>(null, app) {
        while (isActive) {
            value = withContext(Dispatchers.IO) { MediaAccess.art(app) }
            delay(3_000)
        }
    }
    art?.let {
        Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.widthIn(max = 160.dp).fillMaxWidth().aspectRatio(1f).clip(Hypr.shapes.item).testTag("media-art"))
    }
}

/** Visualizer settings: off until the user turns it on in Settings, which also asks for RECORD_AUDIO. */
internal object MediaVisualizerSetting {
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("media", Context.MODE_PRIVATE)
    fun permitted(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun enabled(context: Context) = prefs(context).getBoolean("visualizer", false) && permitted(context)
    fun setEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean("visualizer", value).apply()
}

/**
 * cava-like spectrum of the audio output (Android Visualizer on the output mix). It runs only while the
 * tile is composed, the setting is on and media is playing, at about 20 updates a second, and is released
 * when the tile leaves the screen. It reads the spectrum of what plays, never the microphone.
 */
@Composable
internal fun MediaBarsView(modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext
    if (!MediaVisualizerSetting.enabled(app)) return
    val playing by produceState(false, app) {
        while (isActive) {
            value = withContext(Dispatchers.IO) { MediaAccess.snapshot(app)?.playing == true }
            delay(2_000)
        }
    }
    if (!playing) return
    val bars = remember { mutableStateOf(FloatArray(BARS)) }
    DisposableEffect(Unit) {
        val visualizer = runCatching { Visualizer(0) }.getOrNull()
        visualizer?.runCatching {
            captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
                override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) bars.value = spectrum(fft, bars.value)
                }
            }, (Visualizer.getMaxCaptureRate() / 1).coerceAtMost(20_000), false, true)
            enabled = true
        }
        onDispose { visualizer?.runCatching { enabled = false; release() } }
    }
    val tint = Hypr.colors.accent
    Canvas(modifier.fillMaxWidth().height(56.dp).testTag("media-bars")) {
        val values = bars.value
        val gap = size.width / BARS * .25f
        val width = size.width / BARS - gap
        values.forEachIndexed { i, value ->
            val h = max(2f, value * size.height)
            drawRoundRect(tint, Offset(i * (width + gap) + gap / 2, size.height - h), Size(width, h), CornerRadius(width / 3))
        }
    }
}

private const val BARS = 16

/** Log-spaced bands from Visualizer FFT bytes, smoothed toward the previous frame. */
private fun spectrum(fft: ByteArray, previous: FloatArray): FloatArray {
    val bins = fft.size / 2
    val next = FloatArray(BARS)
    for (band in 0 until BARS) {
        val start = max(1, (bins * Math.pow(band / BARS.toDouble(), 2.0)).toInt())
        val end = max(start + 1, (bins * Math.pow((band + 1) / BARS.toDouble(), 2.0)).toInt()).coerceAtMost(bins)
        var peak = 0.0
        for (k in start until end) {
            val magnitude = hypot(fft[2 * k].toDouble(), fft[2 * k + 1].toDouble())
            if (magnitude > peak) peak = magnitude
        }
        val level = (ln(1 + peak) / ln(1 + 128.0)).toFloat().coerceIn(0f, 1f)
        next[band] = if (level > previous[band]) level else previous[band] * .82f + level * .18f
    }
    return next
}
