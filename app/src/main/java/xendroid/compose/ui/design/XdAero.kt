package xendroid.compose.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The Frutiger Aero palette shared by the water background and the tiles. */
object Aero {
    val skyTop = Color(0xFF8FDCFA)
    val skyMid = Color(0xFF2BA3E8)
    val deep = Color(0xFF0E6FC0)
    val abyss = Color(0xFF094A95)
    val aqua = Color(0xFF3DE0F0)
    val grass = Color(0xFF7BDB4B)
    val pink = Color(0xFFFF8FC7)
    val tileTint = Color(0xFF0B6FA8)
    val bar = Color(0xFF063B73)
}

private class AeroBubble(val x: Float, val y: Float, val radiusDp: Float, val speed: Int, val sway: Int)

private fun aeroBubbles(): List<AeroBubble> {
    val random = Random(360)
    return List(46) {
        AeroBubble(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radiusDp = 2f + random.nextFloat() * random.nextFloat() * 26f,
            speed = 1 + random.nextInt(3),
            sway = 1 + random.nextInt(4),
        )
    }
}

/**
 * The Aero "water" backdrop: a sky-to-deep-blue gradient, light rays from above, a big glass ring,
 * green and aqua ribbons low on the right, bubbles that drift up, and a goldfish that swims
 * across the bottom. The loop is slow (two minutes) and every period is a whole number, so the
 * wrap is seamless.
 */
@Composable
fun AeroWater(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember { AeroMedia.load(context); AeroGlass.load(context) }
    val video = AeroMedia.backgroundPath
    if (video != null) {
        // The person's own video, looped and muted, with a soft veil so the text on top stays readable.
        Box(modifier.fillMaxSize()) {
            AeroVideo(video, Modifier.fillMaxSize(), muted = true, loop = true, onError = { AeroMedia.markBroken(AeroSlot.BACKGROUND) })
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Aero.abyss.copy(alpha = 0.10f), 0.7f to Color.Transparent, 1f to Aero.abyss.copy(alpha = 0.35f)),
                ),
            )
        }
        return
    }
    Box(modifier.fillMaxSize()) {
        AeroWaterCanvas(Modifier.fillMaxSize())
        AeroGlassBackdrop(Modifier.fillMaxSize())
    }
}

/** The drawn water alone (no video), so the intro does not start a second player over the background's. */
@Composable
fun AeroWaterCanvas(modifier: Modifier = Modifier) {
    // The phase comes from the wall clock, not from a private animation, so the sharp water and its
    // blurred twin behind the glass (two canvases) always show the same frame.
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    val bubbles = remember { aeroBubbles() }
    Canvas(modifier.fillMaxSize()) {
        frame // read so every frame redraws
        val p = (System.currentTimeMillis() % 120_000L) / 120_000f
        drawSky()
        drawRays(p)
        drawGlassRing()
        drawRibbons()
        drawBubbles(bubbles, p)
        drawFish(p)
    }
}

private fun DrawScope.drawSky() {
    drawRect(
        Brush.verticalGradient(
            0f to Aero.skyTop, 0.32f to Aero.skyMid, 0.7f to Aero.deep, 1f to Aero.abyss,
        ),
    )
    // A bright cloud-like glow on the left and a soft pink bloom low on the right.
    drawRect(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.42f), Color.Transparent),
            center = Offset(0f, size.height * 0.38f), radius = size.height * 0.55f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(Aero.pink.copy(alpha = 0.22f), Color.Transparent),
            center = Offset(size.width * 0.92f, size.height * 0.95f), radius = size.height * 0.5f,
        ),
    )
}

private fun DrawScope.drawRays(p: Float) {
    val w = size.width
    val h = size.height
    val brush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.34f), Color.Transparent), startY = 0f, endY = h * 0.85f,
    )
    for (k in 0 until 7) {
        val sway = sin((p * 2.0 * PI) + k).toFloat() * w * 0.012f
        val topX = w * (0.30f + 0.065f * k)
        val endX = w * (0.12f + 0.13f * k) + sway
        val path = Path().apply {
            moveTo(topX - w * 0.01f, 0f)
            lineTo(topX + w * 0.01f, 0f)
            lineTo(endX + w * 0.05f, h * 0.85f)
            lineTo(endX - w * 0.05f, h * 0.85f)
            close()
        }
        drawPath(path, brush, alpha = 0.55f)
    }
}

private fun DrawScope.drawGlassRing() {
    val h = size.height
    val center = Offset(size.width * 0.22f, h * 0.05f)
    drawCircle(Color.White.copy(alpha = 0.10f), radius = h * 0.95f, center = center, style = Stroke(width = h * 0.07f))
    drawCircle(Color.White.copy(alpha = 0.28f), radius = h * 0.99f, center = center, style = Stroke(width = 2.dp.toPx()))
    drawCircle(Color.White.copy(alpha = 0.18f), radius = h * 0.86f, center = center, style = Stroke(width = 1.5.dp.toPx()))
}

private fun DrawScope.drawRibbons() {
    val w = size.width
    val h = size.height
    val green = Path().apply {
        moveTo(w * 0.50f, h)
        cubicTo(w * 0.68f, h * 0.78f, w * 0.88f, h * 0.62f, w, h * 0.42f)
        lineTo(w, h * 0.62f)
        cubicTo(w * 0.9f, h * 0.78f, w * 0.78f, h * 0.9f, w * 0.72f, h)
        close()
    }
    drawPath(
        green,
        Brush.linearGradient(
            listOf(Aero.grass.copy(alpha = 0.0f), Aero.grass.copy(alpha = 0.62f), Color(0xFF2BB673).copy(alpha = 0.5f)),
            start = Offset(w * 0.5f, h), end = Offset(w, h * 0.45f),
        ),
    )
    val aqua = Path().apply {
        moveTo(0f, h * 0.78f)
        cubicTo(w * 0.18f, h * 0.7f, w * 0.34f, h * 0.9f, w * 0.52f, h)
        lineTo(w * 0.2f, h)
        cubicTo(w * 0.12f, h * 0.92f, w * 0.05f, h * 0.88f, 0f, h * 0.9f)
        close()
    }
    drawPath(
        aqua,
        Brush.linearGradient(
            listOf(Aero.aqua.copy(alpha = 0.5f), Aero.aqua.copy(alpha = 0.0f)),
            start = Offset(0f, h * 0.8f), end = Offset(w * 0.5f, h),
        ),
    )
}

private fun DrawScope.drawBubbles(bubbles: List<AeroBubble>, p: Float) {
    val w = size.width
    val h = size.height
    for (b in bubbles) {
        val rise = ((b.y - p * b.speed) % 1f + 1f) % 1f
        val cy = rise * (h + 60.dp.toPx()) - 30.dp.toPx()
        val cx = (b.x + 0.015f * sin((p * 2.0 * PI * b.sway * b.speed + b.x * 10.0)).toFloat()) * w
        val r = b.radiusDp.dp.toPx()
        val center = Offset(cx, cy)
        drawCircle(Color.White.copy(alpha = 0.10f), radius = r, center = center)
        drawCircle(Color.White.copy(alpha = 0.55f), radius = r, center = center, style = Stroke(width = 1.2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.17f, center = center + Offset(-r * 0.38f, -r * 0.38f))
    }
}

/** A small goldfish crossing the bottom three times per loop, bobbing a little. */
private fun DrawScope.drawFish(p: Float) {
    val w = size.width
    val h = size.height
    val lap = (p * 3f) % 1f
    val u = 1.dp.toPx()
    val x = -60f * u + lap * (w + 120f * u)
    val y = h - 46f * u + sin(lap * 2.0 * PI * 3.0).toFloat() * 5f * u
    val body = Path().apply {
        moveTo(x - 16f * u, y)
        cubicTo(x - 8f * u, y - 12f * u, x + 14f * u, y - 10f * u, x + 22f * u, y)
        cubicTo(x + 14f * u, y + 10f * u, x - 8f * u, y + 12f * u, x - 16f * u, y)
        close()
    }
    val tail = Path().apply {
        moveTo(x - 14f * u, y)
        lineTo(x - 32f * u, y - 12f * u)
        lineTo(x - 28f * u, y)
        lineTo(x - 32f * u, y + 12f * u)
        close()
    }
    val orange = Brush.verticalGradient(
        listOf(Color(0xFFFFB347), Color(0xFFFF6B1A)), startY = y - 12f * u, endY = y + 12f * u,
    )
    drawPath(tail, orange, alpha = 0.9f)
    drawPath(body, orange)
    drawCircle(Color.White, radius = 3f * u, center = Offset(x + 14f * u, y - 3f * u))
    drawCircle(Color(0xFF1B1B1B), radius = 1.6f * u, center = Offset(x + 15f * u, y - 3f * u))
}
