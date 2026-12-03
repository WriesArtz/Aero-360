package xendroid.compose.ui.design

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The two videos the person can bring: the one behind the screens and the one played when the app opens. */
enum class AeroSlot(val fileName: String) { BACKGROUND("aero_background.video"), INTRO("aero_intro.video") }

/**
 * The person's own Aero videos. A picked video is copied into the app's private folder, so it keeps
 * playing when the original is moved or its access is lost, and the settings can remove it for good.
 * The paths and the intro switch are observable, so a change shows on screen at once.
 */
object AeroMedia {
    private const val PREFS = "ui_look"
    private const val KEY_INTRO_ON = "aero_intro_enabled"

    var backgroundPath by mutableStateOf<String?>(null)
        private set
    var introPath by mutableStateOf<String?>(null)
        private set
    var introEnabled by mutableStateOf(true)
        private set
    private var loaded = false

    private fun dir(context: Context) = File(context.filesDir, "aero").apply { mkdirs() }
    private fun file(context: Context, slot: AeroSlot) = File(dir(context), slot.fileName)

    /** Reads what is on disk. Cheap, so every screen that needs the media may call it first. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        backgroundPath = file(app, AeroSlot.BACKGROUND).takeIf { it.isFile && it.length() > 0 }?.path
        introPath = file(app, AeroSlot.INTRO).takeIf { it.isFile && it.length() > 0 }?.path
        introEnabled = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_INTRO_ON, true)
    }

    fun setIntroEnabled(context: Context, on: Boolean) {
        introEnabled = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_INTRO_ON, on) }
    }

    /** Copies the picked video in and checks it has a video track. False (and nothing kept) when it cannot be read. */
    suspend fun import(context: Context, slot: AeroSlot, uri: Uri): Boolean {
        val app = context.applicationContext
        val target = file(app, slot)
        val temp = File(target.parentFile, slot.fileName + ".tmp")
        val ok = withContext(Dispatchers.IO) {
            try {
                app.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } } ?: return@withContext false
                if (!hasVideo(temp)) { temp.delete(); return@withContext false }
                target.delete()
                temp.renameTo(target)
            } catch (e: Exception) {
                temp.delete()
                false
            }
        }
        if (ok) set(slot, target.path)
        return ok
    }

    fun remove(context: Context, slot: AeroSlot) {
        file(context.applicationContext, slot).delete()
        set(slot, null)
    }

    /** A video that failed to play is dropped from use (the file stays, the person may fix it by choosing another). */
    fun markBroken(slot: AeroSlot) = set(slot, null)

    private fun set(slot: AeroSlot, path: String?) {
        when (slot) {
            AeroSlot.BACKGROUND -> backgroundPath = path
            AeroSlot.INTRO -> introPath = path
        }
    }

    private fun hasVideo(file: File): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
        } catch (e: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }
}

/**
 * Plays a video file filling its box (cropped to fit, never stretched). Looped it never ends; otherwise
 * [onEnded] is called at the end. [onError] is called when the phone cannot play it. It pauses with the
 * app and resumes with it, and holds no audio focus: a background is muted, an intro keeps its sound.
 */
@Composable
fun AeroVideo(
    path: String,
    modifier: Modifier = Modifier,
    muted: Boolean = true,
    loop: Boolean = true,
    onEnded: () -> Unit = {},
    onError: () -> Unit = {},
) {
    val endedNow by rememberUpdatedState(onEnded)
    val errorNow by rememberUpdatedState(onError)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val holder = remember(path) { PlayerHolder() }

    DisposableEffect(holder, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> holder.pause()
                Lifecycle.Event.ON_START -> holder.resume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); holder.release() }
    }

    key(path) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        holder.start(path, Surface(st), muted, loop, this@apply, { endedNow() }, { errorNow() })
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = holder.fit(this@apply)
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { holder.release(); return true }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
    )
    }
}

private class PlayerHolder {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var videoWidth = 0
    private var videoHeight = 0
    private var resumeAfterPause = false

    fun start(
        path: String, surface: Surface, muted: Boolean, loop: Boolean, view: TextureView,
        onEnded: () -> Unit, onError: () -> Unit,
    ) {
        release()
        this.surface = surface
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(path)
            mp.setSurface(surface)
            mp.isLooping = loop
            if (muted) mp.setVolume(0f, 0f)
            mp.setOnVideoSizeChangedListener { _, w, h -> videoWidth = w; videoHeight = h; fit(view) }
            mp.setOnCompletionListener { if (!loop) onEnded() }
            mp.setOnErrorListener { _, _, _ -> onError(); true }
            mp.setOnPreparedListener { it.start() }
            mp.prepareAsync()
        } catch (e: Exception) {
            release()
            onError()
        }
    }

    /** Scales the picture to cover the view, centred: what a "centre crop" does for an image. */
    fun fit(view: TextureView) {
        val vw = view.width.toFloat()
        val vh = view.height.toFloat()
        if (videoWidth <= 0 || videoHeight <= 0 || vw <= 0f || vh <= 0f) return
        val scale = maxOf(vw / videoWidth, vh / videoHeight)
        val sx = videoWidth * scale / vw
        val sy = videoHeight * scale / vh
        view.setTransform(Matrix().apply { setScale(sx, sy, vw / 2f, vh / 2f) })
    }

    fun pause() {
        val mp = player ?: return
        resumeAfterPause = runCatching { mp.isPlaying }.getOrDefault(false)
        if (resumeAfterPause) runCatching { mp.pause() }
    }

    fun resume() {
        if (resumeAfterPause) runCatching { player?.start() }
        resumeAfterPause = false
    }

    fun release() {
        player?.let { runCatching { it.setOnErrorListener(null); it.stop() }; runCatching { it.release() } }
        player = null
        surface?.release()
        surface = null
    }
}
