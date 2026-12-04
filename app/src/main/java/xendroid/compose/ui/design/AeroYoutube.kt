package xendroid.compose.ui.design

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.viewinterop.AndroidView

/**
 * YouTube as menu music. YouTube's player refuses to play when it is smaller than 200x200, so this
 * one is 220x220 and is placed FIRST in the root layout of the activity: every screen is drawn over
 * it (they all have an opaque background), so it is never seen and never touched. It plays only
 * while the app's screens are in front and the music switch is on.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AeroYoutubeMusic(modifier: Modifier = Modifier) {
    val ref = AeroMusic.youtubeRef
    if (!AeroMusic.enabled || ref == null) return
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<WebView>(1) }
    DisposableEffect(ref) {
        onDispose {
            holder[0]?.let { runCatching { it.loadUrl("about:blank"); it.destroy() } }
            holder[0] = null
        }
    }
    key(ref) {
        AndroidView(
            modifier = modifier.size(220.dp),
            factory = { ctx ->
                WebView(ctx).apply {
                    holder[0] = this
                    settings.javaScriptEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    setBackgroundColor(0xFF000000.toInt())
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onError(code: Int) { AeroMusic.youtubeError = code }
                    }, "AeroBridge")
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) = push(view)
                        // The page may only go to YouTube; anything else is refused.
                        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean = true
                    }
                    val origin = "https://" + ctx.packageName.lowercase()
                    loadDataWithBaseURL(origin, playerPage(ref, origin), "text/html", "utf-8", null)
                }
            },
            update = { view -> push(view) },
        )
    }
}

/** Hands the current play/pause and volume to the page; the page remembers them until its player is ready. */
private fun push(view: WebView) {
    val play = AeroMusic.menusVisible
    val volume = (AeroMusic.volume * 100f).toInt().coerceIn(0, 100)
    if (play) view.onResume()
    view.evaluateJavascript("if(window.aeroSet){aeroSet($play,$volume);}", null)
    if (!play) view.onPause()
}

private fun playerPage(ref: YoutubeRef, origin: String): String {
    val video = ref.video?.let { "videoId:'$it'," }.orEmpty()
    val source = if (ref.list != null) "listType:'playlist',list:'${ref.list}'," else "playlist:'${ref.video}',"
    return """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000}#p{width:100%;height:100%}</style></head>
<body><div id="p"></div>
<script>
var player=null,ready=false,WANT=false,VOL=50;
function apply(){ if(!ready)return; player.setVolume(VOL); if(WANT){player.playVideo();}else{player.pauseVideo();} }
function aeroSet(w,v){ WANT=w; VOL=v; apply(); }
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{width:'100%',height:'100%',$video
    playerVars:{${source}autoplay:1,loop:1,controls:0,playsinline:1,rel:0,fs:0,disablekb:1,origin:'$origin'},
    events:{
      onReady:function(){ready=true;apply();},
      onStateChange:function(e){ if(e.data===0&&WANT){player.playVideo();} },
      onError:function(e){ AeroBridge.onError(e.data); }
    }});
}
</script>
<script src="https://www.youtube.com/iframe_api"></script>
</body></html>
""".trimIndent()
}
