package xendroid.compose.ui.design

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit

/**
 * The look of the Aero glass, each from 0 to 1, kept between runs. The tiles of the dashboard read
 * these while they draw, so moving a slider in Settings changes the screen at once.
 *  - [opacity]: how much of the blue body shows (low is clear glass, high is tinted glass).
 *  - [border]: how bright the white frame and its dark inner line are.
 *  - [blur]: how soft the backdrop is behind the glass (the drawn water only; a video background is not blurred).
 *  - [reflections]: the gloss on the upper half, the diagonal sheen and the glow along the bottom.
 */
object AeroGlass {
    private const val PREFS = "ui_look"
    const val DEFAULT_OPACITY = 0.55f
    const val DEFAULT_BORDER = 0.70f
    const val DEFAULT_BLUR = 0.50f
    const val DEFAULT_REFLECTIONS = 0.65f

    var opacity by mutableStateOf(DEFAULT_OPACITY)
        private set
    var border by mutableStateOf(DEFAULT_BORDER)
        private set
    var blur by mutableStateOf(DEFAULT_BLUR)
        private set
    var reflections by mutableStateOf(DEFAULT_REFLECTIONS)
        private set
    private var loaded = false

    /** The blur radius the backdrop gets, 0 to 28 dp. */
    val blurRadius: Dp get() = (blur * 28f).dp

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        opacity = p.getFloat("glass_opacity", DEFAULT_OPACITY).coerceIn(0f, 1f)
        border = p.getFloat("glass_border", DEFAULT_BORDER).coerceIn(0f, 1f)
        blur = p.getFloat("glass_blur", DEFAULT_BLUR).coerceIn(0f, 1f)
        reflections = p.getFloat("glass_reflections", DEFAULT_REFLECTIONS).coerceIn(0f, 1f)
    }

    fun set(context: Context, opacity: Float? = null, border: Float? = null, blur: Float? = null, reflections: Float? = null) {
        opacity?.let { this.opacity = it.coerceIn(0f, 1f) }
        border?.let { this.border = it.coerceIn(0f, 1f) }
        blur?.let { this.blur = it.coerceIn(0f, 1f) }
        reflections?.let { this.reflections = it.coerceIn(0f, 1f) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putFloat("glass_opacity", this@AeroGlass.opacity)
            putFloat("glass_border", this@AeroGlass.border)
            putFloat("glass_blur", this@AeroGlass.blur)
            putFloat("glass_reflections", this@AeroGlass.reflections)
        }
    }

    fun reset(context: Context) = set(context, DEFAULT_OPACITY, DEFAULT_BORDER, DEFAULT_BLUR, DEFAULT_REFLECTIONS)
}

/**
 * A pane of Vista glass: the blue body (see-through by [AeroGlass.opacity]), the bright gloss on the upper
 * half, a diagonal sheen, a glow along the bottom edge, and a white frame with a dark line just inside it.
 * [focused] adds the thick white ring and an aqua halo. Put it after the clip of the shape it is drawn in.
 */
fun Modifier.aeroGlass(radius: Dp = 6.dp, focused: Boolean = false, tint: Color = Aero.tileTint): Modifier =
    this
        .drawBehind {
            val o = AeroGlass.opacity
            drawRoundRect(
                Brush.verticalGradient(
                    listOf(Aero.aqua.copy(alpha = 0.60f * o), tint.copy(alpha = 0.90f * o)),
                ),
                cornerRadius = CornerRadius(radius.toPx()),
            )
        }
        .drawWithContent {
            drawContent()
            drawGlassOverlay(radius.toPx(), focused)
        }

private fun DrawScope.drawGlassOverlay(radius: Float, focused: Boolean) {
    val refl = AeroGlass.reflections
    val b = AeroGlass.border
    val w = size.width
    val h = size.height

    if (refl > 0f) {
        // Gloss: bright on the upper half, ending in a crisp horizon line, as on Vista's title bars.
        drawRect(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.36f * refl),
                0.5f to Color.White.copy(alpha = 0.07f * refl),
                0.5f to Color.Transparent,
                1f to Color.Transparent,
            ),
            size = Size(w, h),
        )
        // Two diagonal streaks of light running from the bottom left to the top right.
        val wide = Path().apply {
            moveTo(w * 0.04f, h); lineTo(w * 0.34f, h); lineTo(w * 0.74f, 0f); lineTo(w * 0.44f, 0f); close()
        }
        drawPath(
            wide,
            Brush.horizontalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.20f * refl), Color.Transparent),
                startX = w * 0.04f, endX = w * 0.74f,
            ),
        )
        val thin = Path().apply {
            moveTo(w * 0.40f, h); lineTo(w * 0.48f, h); lineTo(w * 0.88f, 0f); lineTo(w * 0.80f, 0f); close()
        }
        drawPath(
            thin,
            Brush.horizontalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.13f * refl), Color.Transparent),
                startX = w * 0.40f, endX = w * 0.88f,
            ),
        )
        // A light glow gathering along the bottom edge.
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent, 1f to Aero.aqua.copy(alpha = 0.22f * refl),
                startY = h * 0.78f, endY = h,
            ),
            topLeft = Offset(0f, h * 0.78f), size = Size(w, h * 0.22f),
        )
    }

    // Frame: a white outer edge and a thin dark line inside it.
    val outer = 1.5.dp.toPx()
    val inner = 1.dp.toPx()
    drawRoundRect(
        Color.White.copy(alpha = 0.22f + 0.68f * b),
        topLeft = Offset(outer / 2f, outer / 2f), size = Size(w - outer, h - outer),
        cornerRadius = CornerRadius(radius), style = Stroke(width = outer),
    )
    val inset = outer + inner / 2f
    drawRoundRect(
        Aero.abyss.copy(alpha = 0.40f * b),
        topLeft = Offset(inset, inset), size = Size(w - 2 * inset, h - 2 * inset),
        cornerRadius = CornerRadius((radius - outer).coerceAtLeast(0f)), style = Stroke(width = inner),
    )
    if (focused) {
        val ring = 3.dp.toPx()
        drawRoundRect(
            Aero.aqua.copy(alpha = 0.30f),
            topLeft = Offset(ring, ring), size = Size(w - 2 * ring, h - 2 * ring),
            cornerRadius = CornerRadius(radius), style = Stroke(width = 6.dp.toPx()),
        )
        drawRoundRect(
            Color.White,
            topLeft = Offset(ring / 2f, ring / 2f), size = Size(w - ring, h - ring),
            cornerRadius = CornerRadius(radius), style = Stroke(width = ring),
        )
    }
}

/** Where the glass panes are on screen, so the soft backdrop is drawn only behind them. */
object AeroGlassRegions {
    internal val rects = mutableStateMapOf<Any, Pair<Rect, Float>>()
}

/** Marks this pane as glass for the backdrop blur; it is forgotten when the pane leaves the screen. */
fun Modifier.aeroGlassRegion(key: Any, radius: Dp = 6.dp): Modifier = composed {
    val radiusPx = with(LocalDensity.current) { radius.toPx() }
    DisposableEffect(key) { onDispose { AeroGlassRegions.rects.remove(key) } }
    onGloballyPositioned { AeroGlassRegions.rects[key] = it.boundsInRoot() to radiusPx }
}

/**
 * A blurred twin of the drawn water, shown only inside the glass panes: behind the glass the water is
 * soft, around it sharp, as in Vista. It needs Android 12 or later; with a video background it is off
 * (a video cannot be drawn twice), and the glass shows the video through its tint instead.
 */
@Composable
fun AeroGlassBackdrop(modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (AeroGlass.blur < 0.02f || AeroMedia.backgroundPath != null) return
    val regions = AeroGlassRegions.rects.values.toList()
    if (regions.isEmpty()) return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val shape = remember(regions, origin) {
        GenericShape { _, _ ->
            regions.forEach { (rect, radius) ->
                addRoundRect(RoundRect(rect.translate(-origin), CornerRadius(radius)))
            }
        }
    }
    Box(
        modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .clip(shape),
    ) {
        AeroWaterCanvas(Modifier.fillMaxSize().blur(AeroGlass.blurRadius, BlurredEdgeTreatment.Unbounded))
    }
}
