package com.minidaw.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

class TunnelState {
    companion object { const val RINGS = 28; const val SEG = 48 }
    var bass = 0f; var mid = 0f; var treb = 0f
    private var t = 0f; private var lastNs = 0L
    val ringZ = FloatArray(RINGS) { it.toFloat() / RINGS }
    val ringRot = FloatArray(RINGS); val ringHue = FloatArray(RINGS); val ringBass = FloatArray(RINGS)
    val ringShape = Array(RINGS) { FloatArray(SEG) }
    val cosT = FloatArray(SEG + 1) { cos(2.0 * PI * it / SEG).toFloat() }
    val sinT = FloatArray(SEG + 1) { sin(2.0 * PI * it / SEG).toFloat() }
    val path = Path()
    val strokes = Array(5) { Stroke(width = 1.0f + it * 0.75f) }

    fun step(spec: FloatArray, nb: Int, speedMul: Float, nowNs: Long) {
        val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1e9f).coerceIn(0.004f, 0.06f)
        lastNs = nowNs; t += dt
        fun band(a: Int, b: Int): Float {
            var s = 0f; val lo = a.coerceIn(0, nb - 1); val hi = b.coerceIn(lo + 1, nb)
            for (i in lo until hi) s += spec[i]
            return ((s / (hi - lo) + 72f) / 64f).coerceIn(0f, 1f)
        }
        val bNow = band(1, 18); val mNow = band(18, 110); val tNow = band(110, 230)
        val k = 1f - exp(-dt * 12f)
        bass += (bNow - bass) * k; mid += (mNow - mid) * k; treb += (tNow - treb) * k
        val vel = (0.32f + bass * 0.85f + treb * 0.25f) * speedMul
        for (r in 0 until RINGS) {
            ringZ[r] += dt * vel
            if (ringZ[r] >= 1f) {
                ringZ[r] -= 1f
                ringRot[r] = t * (0.45f + mid * 1.1f)
                ringHue[r] = (t * 0.12f + treb * 0.45f) % 1f
                ringBass[r] = bass
                val sh = ringShape[r]
                for (i in 0 until SEG) {
                    val sym = if (i < SEG / 2) i else (SEG - 1 - i)
                    val bi = (sym * (nb * 0.75f) / (SEG / 2)).toInt().coerceIn(0, nb - 1)
                    val v = ((spec[bi] + 72f) / 68f).coerceIn(0f, 1f)
                    sh[i] = v * v
                }
            }
        }
    }
}

private fun hsv(h: Float, s: Float, v: Float, a: Float): Color {
    val hh = ((h % 1f) + 1f) % 1f * 6f; val i = hh.toInt(); val f = hh - i
    val p = v * (1f - s); val q = v * (1f - s * f); val t = v * (1f - s * (1f - f))
    val (r, g, b) = when (i % 6) { 0 -> Triple(v, t, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, t); 3 -> Triple(p, q, v); 4 -> Triple(t, p, v); else -> Triple(v, p, q) }
    return Color(r, g, b, a.coerceIn(0f, 1f))
}

private fun DrawScope.drawTunnel(st: TunnelState, mode: Int) {
    val w = size.width; val h = size.height
    if (w < 4f || h < 4f) return
    val cx0 = w * 0.5f; val cy0 = h * 0.5f; val maxR = hypot(w, h) * 0.62f
    drawRect(Color(0xFF030208))
    val coreR = min(w, h) * (0.14f + st.bass * 0.12f)
    drawCircle(Brush.radialGradient(listOf(hsv(0.78f + st.treb * 0.2f, 0.85f, 0.55f, 0.45f), Color.Transparent), center = Offset(cx0, cy0), radius = coreR.coerceAtLeast(8f)), radius = coreR.coerceAtLeast(8f), center = Offset(cx0, cy0))
    val order = IntArray(TunnelState.RINGS) { it }
    for (i in 1 until TunnelState.RINGS) { val key = order[i]; val kz = st.ringZ[key]; var j = i - 1; while (j >= 0 && st.ringZ[order[j]] > kz) { order[j + 1] = order[j]; j-- }; order[j + 1] = key }
    val seg = TunnelState.SEG
    for (idx in 0 until TunnelState.RINGS) {
        val r = order[idx]; val z = st.ringZ[r]; val baseRad = (0.015f + z * z * z * 1.15f) * maxR
        if (baseRad < 1.5f) continue
        val bend = (1f - z).pow(2.2f)
        val cx = cx0 + sin(st.ringRot[r] * 0.7f) * w * 0.16f * bend; val cy = cy0 + cos(st.ringRot[r] * 0.5f) * h * 0.14f * bend
        val twist = st.ringRot[r] + (if (mode == 1) z * 2.2f else z * 0.45f); val ca = cos(twist); val sa = sin(twist)
        val alpha = (z.pow(1.25f) * (0.45f + 0.55f * st.ringBass[r])).coerceIn(0f, 1f)
        val hue = when (mode) { 1 -> (0.52f + z * 0.35f + st.treb * 0.15f); 2 -> (0.06f + z * 0.14f + st.bass * 0.12f); else -> (st.ringHue[r] + z * 0.25f) }
        val col = hsv(hue, 0.88f, 0.35f + 0.65f * z, alpha); val sh = st.ringShape[r]
        st.path.reset()
        for (i in 0..seg) {
            val ii = if (i == seg) 0 else i
            val rad = baseRad * (1f + sh[ii] * (0.28f + 0.32f * st.ringBass[r]) * (0.3f + 0.7f * z))
            val ex = st.cosT[i] * rad; val ey = st.sinT[i] * rad * (if (mode == 2) 0.72f else 0.88f)
            val px = cx + ex * ca - ey * sa; val py = cy + ex * sa + ey * ca
            if (i == 0) st.path.moveTo(px, py) else st.path.lineTo(px, py)
        }
        drawPath(st.path, col, style = st.strokes[(z * 4.9f).toInt().coerceIn(0, 4)])
    }
}

@Composable
fun TunnelView(ui: UiState, modifier: Modifier) {
    val h = ui.hud; val st = remember { TunnelState() }
    val spd = when (h.tunSpeed) { 0 -> 0.55f; 2 -> 1.75f; else -> 1.0f }
    LaunchedEffect(Unit) { snapshotFlow { ui.tick }.collect { st.step(h.spec, h.NB, spd, System.nanoTime()) } }
    Box(modifier.clipToBounds().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize().clipToBounds()) { ui.tick; drawTunnel(st, h.tunMode) }
        Text("TUNNEL · Rabbit Hole", color = HPal.dim, fontSize = 9.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 2.dp))
    }
}

@Composable
fun HudFullscreenOverlay(ui: UiState) {
    val h = ui.hud; if (!h.full) return
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().clipToBounds().background(Color.Black).focusRequester(fr).focusable()
        .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { h.full = false; true } else false }
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { h.full = false }) }) {
        HudFullContent(ui, Modifier.fillMaxSize().clipToBounds())
        Btn("✕", false, Modifier.align(Alignment.TopEnd).padding(8.dp).width(44.dp).height(36.dp), Pal.red) { h.full = false }
    }
}
