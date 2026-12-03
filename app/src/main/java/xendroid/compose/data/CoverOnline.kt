package xendroid.compose.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** The person's optional SteamGridDB key (free, made at steamgriddb.com under Preferences → API). */
object CoverOnlinePrefs {
    private const val PREFS = "ui_look"
    private const val KEY = "steamgriddb_key"

    var key by mutableStateOf("")
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        key = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
    }

    fun set(context: Context, value: String) {
        key = value.trim()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, key) }
    }
}

/**
 * Finds a game's box art on the web by its name. Nothing about the person is sent: only the game's
 * title, over HTTPS. Two sources, tried in this order:
 *  1. SteamGridDB, when the person has given a key. Its community grids cover most games.
 *  2. libretro-thumbnails' Xbox 360 set, which needs no key (names matched loosely, the US cover preferred).
 * Steam's own store has no Xbox 360 games, so it is not a source.
 */
object CoverOnline {
    private const val SGDB = "https://www.steamgriddb.com/api/v2"
    private const val LIBRETRO_TREE = "https://api.github.com/repos/libretro-thumbnails/Microsoft_-_Xbox_360/git/trees/%s?recursive=1"
    private const val LIBRETRO_FILES = "https://thumbnails.libretro.com/Microsoft%20-%20Xbox%20360/Named_Boxarts/"
    private const val BOXARTS = "Named_Boxarts/"
    private const val INDEX_FILE = "libretro_xbox360_boxarts.txt"
    private const val INDEX_MAX_AGE_MS = 7L * 24 * 3600 * 1000
    private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
    private const val MAX_JSON_BYTES = 8 * 1024 * 1024
    private const val MIN_MATCH = 0.80

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }

    /** The cover image's bytes (any format the phone can decode), or a [CoverNotFound] / [IOException] saying why not. */
    suspend fun find(context: Context, title: String): ByteArray = withContext(Dispatchers.IO) {
        val name = title.trim()
        if (name.isEmpty()) throw CoverNotFound("This game has no name to search for")
        val key = context.applicationContext.getSharedPreferences("ui_look", Context.MODE_PRIVATE).getString("steamgriddb_key", "").orEmpty()
        var failure: IOException? = null
        if (key.isNotBlank()) {
            try {
                steamGridDb(name, key)?.let { return@withContext it }
            } catch (e: IOException) {
                failure = e
            }
        }
        try {
            libretro(context.applicationContext, name)?.let { return@withContext it }
        } catch (e: IOException) {
            failure = failure ?: e
        }
        throw failure ?: CoverNotFound("No cover found for \"$name\"")
    }

    // ---- SteamGridDB ----------------------------------------------------------------------

    private fun steamGridDb(title: String, key: String): ByteArray? {
        val auth = mapOf("Authorization" to "Bearer $key")
        val search = get("$SGDB/search/autocomplete/${encode(title)}", auth, MAX_JSON_BYTES, authFailure = "SteamGridDB rejected the key") ?: return null
        val games = JSONObject(String(search)).optJSONArray("data") ?: return null
        if (games.length() == 0) return null
        val want = simplify(title)
        var pick = games.getJSONObject(0)
        for (i in 0 until games.length()) {
            val g = games.getJSONObject(i)
            if (simplify(g.optString("name")) == want) { pick = g; break }
        }
        val id = pick.optLong("id", -1L)
        if (id < 0) return null
        val grids = get(
            "$SGDB/grids/game/$id?dimensions=600x900&types=static&nsfw=false&mimes=image/png,image/jpeg",
            auth, MAX_JSON_BYTES, authFailure = "SteamGridDB rejected the key",
        ) ?: return null
        val list = JSONObject(String(grids)).optJSONArray("data") ?: return null
        for (i in 0 until list.length()) {
            val url = list.getJSONObject(i).optString("url")
            if (url.startsWith("https://")) get(url, emptyMap(), MAX_IMAGE_BYTES)?.let { return it }
        }
        return null
    }

    // ---- libretro-thumbnails ---------------------------------------------------------------

    private fun libretro(context: Context, title: String): ByteArray? {
        val names = libretroIndex(context)
        val match = bestMatch(title, names) ?: return null
        return get(LIBRETRO_FILES + encode(match), emptyMap(), MAX_IMAGE_BYTES)
    }

    /** The names of every Xbox 360 box art, kept a week on disk (one request for the whole set). */
    private fun libretroIndex(context: Context): List<String> {
        val cache = File(context.cacheDir, INDEX_FILE)
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < INDEX_MAX_AGE_MS
        if (fresh) return cache.readLines().filter { it.isNotBlank() }
        try {
            var body: ByteArray? = null
            for (ref in listOf("master", "HEAD")) {
                body = get(LIBRETRO_TREE.format(ref), mapOf("Accept" to "application/vnd.github+json"), MAX_JSON_BYTES)
                if (body != null) break
            }
            val tree = JSONObject(String(body ?: throw IOException("The cover list could not be loaded"))).optJSONArray("tree")
                ?: throw IOException("The cover list is empty")
            val names = ArrayList<String>()
            for (i in 0 until tree.length()) {
                val path = tree.getJSONObject(i).optString("path")
                if (path.startsWith(BOXARTS) && path.endsWith(".png")) names += path.removePrefix(BOXARTS)
            }
            if (names.isEmpty()) throw IOException("The cover list is empty")
            cache.writeText(names.joinToString("\n"))
            return names
        } catch (e: IOException) {
            // Offline or rate-limited: an older copy still serves.
            if (cache.isFile) return cache.readLines().filter { it.isNotBlank() }
            throw e
        }
    }

    // ---- matching ---------------------------------------------------------------------------

    /** Lowercase letters and digits only, no accents, no (region) tags, no leading "the". */
    internal fun simplify(raw: String): String {
        var t = Normalizer.normalize(raw, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        t = t.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        t = t.replace("&", " and ")
        t = t.replace(Regex("[^a-z0-9]+"), " ").trim()
        return t.removePrefix("the ")
    }

    /** The best file for [title] among [names], or null when nothing is close enough. The US cover wins ties. */
    internal fun bestMatch(title: String, names: List<String>): String? {
        val want = simplify(title)
        if (want.isEmpty()) return null
        val wantTokens = want.split(' ').toSet()
        var best: String? = null
        var bestScore = 0.0
        for (n in names) {
            val base = n.removeSuffix(".png")
            val got = simplify(base)
            val similarity = if (got == want) {
                1.0
            } else {
                val gotTokens = got.split(' ').toSet()
                val union = (wantTokens + gotTokens).size.toDouble()
                if (union == 0.0) 0.0 else wantTokens.intersect(gotTokens).size / union * 0.95
            }
            if (similarity < MIN_MATCH) continue
            val region = when {
                base.contains("(USA") -> 0.03
                base.contains("(World") -> 0.02
                base.contains("(Europe") -> 0.01
                else -> 0.0
            }
            val score = similarity + region - base.length * 0.00001
            if (score > bestScore) { bestScore = score; best = n }
        }
        return best
    }

    // ---- HTTP -------------------------------------------------------------------------------

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** The body of a GET, or null for a 404. HTTPS only, size-capped. */
    private fun get(url: String, headers: Map<String, String>, max: Int, authFailure: String? = null): ByteArray? {
        if (!url.startsWith("https://")) throw IOException("Only HTTPS addresses are used")
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (authFailure != null && (response.code == 401 || response.code == 403)) throw IOException(authFailure)
            if (!response.isSuccessful) throw IOException("The server answered ${response.code}")
            val body = response.body ?: throw IOException("The server sent nothing")
            if (body.contentLength() > max) throw IOException("The file is too large")
            return body.byteStream().use { readCapped(it, max) }
        }
    }

    private fun readCapped(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > max) throw IOException("The file is too large")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}

class CoverNotFound(message: String) : IOException(message)
