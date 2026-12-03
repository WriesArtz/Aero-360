package xendroid.compose.ui.design

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay
import xendroid.compose.R

/** The intro plays once each time the app starts, whichever screen is made first (a turn of the phone does not replay it). */
object AeroIntroGate {
    private var played = false

    /** True the first time it is asked, and only when the person has the intro on. */
    fun take(context: android.content.Context): Boolean {
        AeroMedia.load(context)
        if (played) return false
        played = true
        return AeroMedia.introEnabled
    }
}

/**
 * The opening of the app: the person's own video when they chose one (with its sound), otherwise the
 * built-in Aero intro. A tap, any key or button, or Back ends it at once. [onFinished] is called once.
 */
@Composable
fun AeroIntro(onFinished: () -> Unit) {
    val context = LocalContext.current
    remember { AeroMedia.load(context) }
    var done by remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!done) {
            done = true
            onFinished()
        }
    }
    val focus = remember { FocusRequester() }
    val custom = AeroMedia.introPath
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(700)
        hint = true
    }
    BackHandler(onBack = finish)
    Box(
        Modifier.fillMaxSize()
            .then(if (custom != null) Modifier.background(Color.Black) else Modifier)
            .pointerInput(Unit) { detectTapGestures { finish() } }
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) { finish(); true } else false
            }
            .focusable(),
    ) {
        if (custom != null) {
            AeroVideo(
                custom, Modifier.fillMaxSize(), muted = false, loop = false,
                onEnded = finish, onError = { AeroMedia.markBroken(AeroSlot.INTRO) },
            )
        } else {
            AeroBuiltInIntro(onEnded = finish)
        }
        if (hint) {
            Text(
                stringResource(R.string.aero_intro_skip),
                style = XdText.small.copy(shadow = Shadow(Color(0x99063B73), offset = Offset(0f, 2f), blurRadius = 6f)),
                color = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            )
        }
    }
}

/** About four seconds: rings and bubbles open from the middle, the title comes up through them, then it all fades out into the app. */
@Composable
private fun AeroBuiltInIntro(onEnded: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(4200, easing = LinearEasing))
        onEnded()
    }
    val p = progress.value
    val appear = ((p - 0.12f) / 0.30f).coerceIn(0f, 1f)
    val vanish = ((1f - p) / 0.14f).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = vanish }) {
        AeroWaterCanvas(Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) { drawIntroBurst(p, appear) }
        Column(
            Modifier.align(Alignment.Center).graphicsLayer {
                alpha = appear
                val s = 0.88f + 0.12f * appear
                scaleX = s
                scaleY = s
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val glow = Shadow(Color(0xAA063B73), offset = Offset(0f, 4f), blurRadius = 16f)
            Text(
                "AERO",
                style = XdText.heroSm.copy(fontSize = 64.sp, lineHeight = 66.sp, fontWeight = FontWeight.Light, letterSpacing = 16.sp, shadow = glow),
                color = Color.White,
            )
            Text(
                "3 6 0",
                style = XdText.heroSm.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = 10.sp, shadow = glow),
                color = Aero.aqua,
            )
        }
    }
}

private fun DrawScope.drawIntroBurst(p: Float, appear: Float) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val reach = min(size.width, size.height)

    // A glass orb the title sits in.
    val orb = reach * 0.30f * appear
    if (orb > 0f) {
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.40f), Aero.aqua.copy(alpha = 0.14f), Color.Transparent),
                center = center, radius = orb,
            ),
            radius = orb, center = center,
        )
        drawCircle(Color.White.copy(alpha = 0.55f * appear), radius = orb * 0.82f, center = center, style = Stroke(width = 1.5.dp.toPx()))
    }

    // Rings that open outwards one after another.
    for (i in 0 until 3) {
        val r = ((p * 1.5f - i * 0.16f)).coerceIn(0f, 1f)
        if (r > 0f && r < 1f) {
            drawCircle(
                Color.White.copy(alpha = (1f - r) * 0.55f),
                radius = reach * (0.18f + 0.6f * r), center = center, style = Stroke(width = (2.5f - 1.5f * r).dp.toPx()),
            )
        }
    }

    // Bubbles thrown outwards that then drift up.
    for (k in 0 until 24) {
        val angle = k * (2.0 * PI / 24.0) + (k % 3) * 0.17
        val speed = 0.35f + 0.5f * ((k * 37) % 10) / 10f
        val life = ((p * 1.25f) - (k % 6) * 0.03f).coerceIn(0f, 1f)
        if (life <= 0f) continue
        val dist = reach * speed * (1f - (1f - life) * (1f - life))
        val x = center.x + cos(angle).toFloat() * dist * 1.25f
        val y = center.y + sin(angle).toFloat() * dist - life * reach * 0.12f
        val r = (3f + (k * 13) % 11).dp.toPx()
        val fade = (1f - life * 0.6f)
        drawCircle(Color.White.copy(alpha = 0.14f * fade), radius = r, center = Offset(x, y))
        drawCircle(Color.White.copy(alpha = 0.6f * fade), radius = r, center = Offset(x, y), style = Stroke(width = 1.2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.85f * fade), radius = r * 0.17f, center = Offset(x - r * 0.38f, y - r * 0.38f))
    }
}
