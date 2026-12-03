package xendroid.compose.ui.design

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background music for the menus: the person's own audio files, copied into the app and played one
 * after another in a loop. It plays only while the app's own screens are visible (the activity pauses
 * it when it stops, so it never plays over a game), and it stops when the switch is turned off.
 */
object AeroMusic {
    private const val PREFS = "ui_look"
    private const val DIR = "aero/music"
    private const val MAX_TRACKS = 30

    var enabled by mutableStateOf(false)
        private set
    var volume by mutableStateOf(0.5f)
        private set
    var trackCount by mutableIntStateOf(0)
        private set

    private var loaded = false
    private var player: MediaPlayer? = null
    private var index = 0
    private var wanted = false
    private var failures = 0

    private fun dir(context: Context) = File(context.applicationContext.filesDir, DIR)
    private fun tracks(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".track") }?.sortedBy { it.name }.orEmpty()

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        enabled = p.getBoolean("aero_music_on", false)
        volume = p.getFloat("aero_music_volume", 0.5f).coerceIn(0f, 1f)
        trackCount = tracks(context).size
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("aero_music_on", on) }
        if (on) resume(context) else stop()
    }

    fun setVolume(context: Context, value: Float) {
        volume = value.coerceIn(0f, 1f)
        player?.setVolume(volume, volume)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putFloat("aero_music_volume", volume) }
    }

    /** Copies the chosen audio files in; returns how many could be added. */
    suspend fun add(context: Context, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val folder = dir(app).apply { mkdirs() }
        var added = 0
        for (uri in uris) {
            if (tracks(app).size >= MAX_TRACKS) break
            val out = File(folder, "${System.currentTimeMillis()}_${added}.track")
            val ok = runCatching {
                app.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } } ?: error("no stream")
                // Reject anything that is not audio the phone can open.
                val probe = MediaPlayer()
                try { probe.setDataSource(out.absolutePath); probe.prepare() } finally { probe.release() }
            }.isSuccess
            if (ok) added++ else out.delete()
        }
        withContext(Dispatchers.Main) {
            trackCount = tracks(app).size
            if (enabled && added > 0) resume(app)
        }
        added
    }

    fun clear(context: Context) {
        stop()
        dir(context).deleteRecursively()
        trackCount = 0
    }

    /** Starts (or carries on) the music when it is on and there is something to play. */
    fun resume(context: Context) {
        if (!enabled) return
        wanted = true
        val current = player
        if (current != null) {
            if (!current.isPlaying) runCatching { current.start() }
            return
        }
        failures = 0
        playTrack(context.applicationContext)
    }

    /** Pauses without forgetting the place in the song (the app went to the background). */
    fun pause() {
        wanted = false
        runCatching { player?.takeIf { it.isPlaying }?.pause() }
    }

    private fun stop() {
        wanted = false
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private fun playTrack(app: Context) {
        val list = tracks(app)
        if (list.isEmpty() || !wanted) return
        if (failures >= list.size) { stop(); return }
        index = ((index % list.size) + list.size) % list.size
        val file = list[index]
        player?.release()
        player = null
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
            )
            next.setDataSource(file.absolutePath)
            next.setVolume(volume, volume)
            next.setOnCompletionListener { failures = 0; index++; playTrack(app) }
            next.setOnErrorListener { _, _, _ -> failures++; index++; playTrack(app); true }
            next.prepare()
            player = next
            if (wanted) next.start()
        } catch (e: Exception) {
            runCatching { next.release() }
            failures++
            index++
            playTrack(app)
        }
    }
}
