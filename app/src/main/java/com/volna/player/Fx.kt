package com.volna.player

import android.media.audiofx.Visualizer
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.*

class Sound {
    val raw = FloatArray(64); val smooth = FloatArray(64); val wave = FloatArray(128)
    var bass by mutableFloatStateOf(0f)
    var frame by mutableLongStateOf(0L)
}

// Захват звука только пока экран активен и музыка играет
@Composable
fun rememberSound(playing: Boolean): Sound {
    val s = remember { Sound() }
    val owner = LocalLifecycleOwner.current
    var active by remember { mutableStateOf(false) }
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, _ -> active = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    DisposableEffect(active, playing) {
        var v: Visualizer? = null
        if (active && playing) try {
            v = Visualizer(AudioSession.id).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(x: Visualizer, d: ByteArray, rate: Int) {
                        for (i in s.wave.indices) s.wave[i] = ((d[i * d.size / 128].toInt() and 255) - 128) / 128f
                    }
                    override fun onFftDataCapture(x: Visualizer, d: ByteArray, rate: Int) {
                        for (i in 0 until 64) s.raw[i] =
                            (hypot(d[2 * i + 2].toFloat(), d[2 * i + 3].toFloat()) / 90f).coerceAtMost(1f)
                    }
                }, Visualizer.getMaxCaptureRate(), true, true)
                enabled = true
            }
        } catch (e: Exception) { /* нет разрешения или устройство не поддерживает */ }
        if (v == null) { s.raw.fill(0f); s.wave.fill(0f) }
        onDispose { v?.release() }
    }
    LaunchedEffect(active) {
        while (active) withFrameNanos {
            for (i in 0 until 64) s.smooth[i] += (s.raw[i] - s.smooth[i]) * 0.2f
            s.bass = s.smooth.take(8).average().toFloat()
            s.frame = it
        }
    }
    return s
}

// 0 кольцо, 1 волна, 2 столбики, 3 пульс, 4 частицы
@Composable
fun Fx(s: Sound, mode: Int, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val t = s.frame / 1e9f
        val r = size.minDimension * 0.34f
        fun at(a: Float, d: Float) = center + Offset(cos(a) * d, sin(a) * d)
        when (mode) {
            0 -> for (i in 0 until 96) {
                val a = i * 2 * PI.toFloat() / 96
                val v = s.smooth[if (i < 48) i else 95 - i]
                drawLine(color, at(a, r), at(a, r + 6 + v * r * 0.45f), 6f, StrokeCap.Round)
            }
            1 -> for (k in listOf(1f, -0.6f)) {
                val path = Path()
                for (i in 0 until 128) {
                    val p = at(i * 2 * PI.toFloat() / 128, r * 1.15f + s.wave[i] * k * r * 0.35f)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                path.close()
                drawPath(path, color.copy(alpha = if (k > 0) 1f else 0.45f), style = Stroke(4f))
            }
            2 -> for (i in 0 until 48) {
                val x = size.width * (i + 0.5f) / 48
                drawLine(color, Offset(x, size.height), Offset(x, size.height - 8 - s.smooth[i] * size.height * 0.45f), size.width / 70)
            }
            3 -> for (i in 0 until 4) {
                val f = (t * 0.5f + i / 4f) % 1f
                drawCircle(color.copy(alpha = (1 - f) * (0.15f + s.bass)), r + f * r * 0.8f, style = Stroke(3 + s.bass * 20))
            }
            else -> for (i in 0 until 80) {
                val v = s.smooth[i % 40]
                val a = i * 2.4f + t * (0.15f + (i % 5) * 0.05f)
                drawCircle(color.copy(alpha = 0.4f + v * 0.6f), 3 + v * 14, at(a, r * (1.05f + (i % 7) * 0.07f) + v * 50))
            }
        }
    }
}
