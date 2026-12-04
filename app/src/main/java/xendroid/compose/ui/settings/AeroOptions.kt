package xendroid.compose.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xendroid.compose.R
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import xendroid.compose.data.CoverOnlinePrefs
import xendroid.compose.ui.design.AeroGlass
import xendroid.compose.ui.design.AeroMusic
import xendroid.compose.ui.design.AeroWaterCanvas
import xendroid.compose.ui.design.aeroGlass
import xendroid.compose.ui.design.XdSlider
import xendroid.compose.ui.design.XdTextInput
import xendroid.compose.ui.design.AeroMedia
import xendroid.compose.ui.design.AeroSlot
import xendroid.compose.ui.design.LocalXdToast
import xendroid.compose.ui.design.XdButton
import xendroid.compose.ui.design.XdButtonSize
import xendroid.compose.ui.design.XdIconButton
import xendroid.compose.ui.design.XdIcons
import xendroid.compose.ui.design.XdSheetOption
import xendroid.compose.ui.design.XdSwitch

/**
 * The person's own Aero videos: one looping behind every screen, one played as the intro (with its
 * sound), and a switch to turn the intro off. A picked video is copied into the app, so it plays
 * even if the original is moved. With none picked, the animated water and the built-in intro are used.
 */
@Composable
fun AeroMediaOptions() {
    val context = LocalContext.current
    remember { AeroMedia.load(context) }
    val scope = rememberCoroutineScope()
    val toast = LocalXdToast.current
    var busy by remember { mutableStateOf(false) }
    val failed = stringResource(R.string.aero_video_failed)
    val saved = stringResource(R.string.aero_video_saved)

    fun pick(slot: AeroSlot): (android.net.Uri?) -> Unit = { uri ->
        if (uri != null) scope.launch {
            busy = true
            val ok = AeroMedia.import(context, slot, uri)
            busy = false
            toast.show(if (ok) saved else failed)
        }
    }
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), pick(AeroSlot.BACKGROUND))
    val introPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), pick(AeroSlot.INTRO))
    val videoOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        XdSheetOption(
            stringResource(R.string.aero_bg_video),
            subtitle = stringResource(if (AeroMedia.backgroundPath != null) R.string.aero_bg_video_on else R.string.aero_bg_video_off),
        ) {
            VideoButtons(
                hasVideo = AeroMedia.backgroundPath != null, busy = busy,
                onChoose = { backgroundPicker.launch(videoOnly) },
                onRemove = { AeroMedia.remove(context, AeroSlot.BACKGROUND) },
            )
        }
        XdSheetOption(
            stringResource(R.string.aero_intro_enabled),
            subtitle = stringResource(R.string.aero_intro_enabled_note),
        ) {
            XdSwitch(
                AeroMedia.introEnabled, { AeroMedia.setIntroEnabled(context, it) },
                contentDescription = stringResource(R.string.aero_intro_enabled),
            )
        }
        XdSheetOption(
            stringResource(R.string.aero_intro_video),
            subtitle = stringResource(if (AeroMedia.introPath != null) R.string.aero_intro_video_on else R.string.aero_intro_video_off),
        ) {
            VideoButtons(
                hasVideo = AeroMedia.introPath != null, busy = busy,
                onChoose = { introPicker.launch(videoOnly) },
                onRemove = { AeroMedia.remove(context, AeroSlot.INTRO) },
            )
        }
    }
}

@Composable
private fun VideoButtons(hasVideo: Boolean, busy: Boolean, onChoose: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 4.dp)) {
        XdButton(
            stringResource(if (hasVideo) R.string.aero_video_change else R.string.aero_video_choose), onChoose,
            size = XdButtonSize.SM, icon = XdIcons.image, enabled = !busy,
        )
        if (hasVideo) XdIconButton(XdIcons.trash, stringResource(R.string.aero_video_remove), onRemove, enabled = !busy)
    }
}

/** The four dials of the Vista glass, with a live pane to see them on. */
@Composable
fun AeroGlassOptions() {
    val context = LocalContext.current
    remember { AeroGlass.load(context) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(8.dp))) {
            AeroWaterCanvas(Modifier.matchParentSize())
            Box(Modifier.align(Alignment.Center).fillMaxWidth(0.6f).height(70.dp).clip(RoundedCornerShape(5.dp)).aeroGlass(5.dp, focused = false))
        }
        XdSheetOption(stringResource(R.string.aero_glass_opacity), subtitle = stringResource(R.string.aero_glass_opacity_note)) {
            XdSlider(AeroGlass.opacity, { AeroGlass.set(context, opacity = it) }, 0f..1f, steps = 0, label = stringResource(R.string.aero_glass_opacity))
        }
        XdSheetOption(stringResource(R.string.aero_glass_border), subtitle = stringResource(R.string.aero_glass_border_note)) {
            XdSlider(AeroGlass.border, { AeroGlass.set(context, border = it) }, 0f..1f, steps = 0, label = stringResource(R.string.aero_glass_border))
        }
        XdSheetOption(stringResource(R.string.aero_glass_blur), subtitle = stringResource(R.string.aero_glass_blur_note)) {
            XdSlider(AeroGlass.blur, { AeroGlass.set(context, blur = it) }, 0f..1f, steps = 0, label = stringResource(R.string.aero_glass_blur))
        }
        XdSheetOption(stringResource(R.string.aero_glass_reflections), subtitle = stringResource(R.string.aero_glass_reflections_note)) {
            XdSlider(AeroGlass.reflections, { AeroGlass.set(context, reflections = it) }, 0f..1f, steps = 0, label = stringResource(R.string.aero_glass_reflections))
        }
        XdButton(stringResource(R.string.aero_glass_reset), { AeroGlass.reset(context) }, size = XdButtonSize.SM, icon = XdIcons.reset)
    }
}

/** Menu music: a switch, a volume dial and the person's own audio files. */
@Composable
fun AeroMusicOptions() {
    val context = LocalContext.current
    remember { AeroMusic.load(context) }
    val scope = rememberCoroutineScope()
    val toast = LocalXdToast.current
    var busy by remember { mutableStateOf(false) }
    val added = stringResource(R.string.aero_music_added)
    val failed = stringResource(R.string.aero_music_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            val n = AeroMusic.add(context, uris)
            busy = false
            toast.show(if (n > 0) added.format(n) else failed)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        XdSheetOption(stringResource(R.string.aero_music_enabled), subtitle = stringResource(R.string.aero_music_enabled_note)) {
            XdSwitch(AeroMusic.enabled, { AeroMusic.setEnabled(context, it) }, contentDescription = stringResource(R.string.aero_music_enabled))
        }
        var link by remember { mutableStateOf(AeroMusic.youtubeLink) }
        val hasLink = link.isNotBlank()
        val valid = AeroMusic.youtubeRef != null
        XdSheetOption(
            stringResource(R.string.aero_music_yt),
            subtitle = when {
                !hasLink -> stringResource(R.string.aero_music_yt_note)
                !valid -> stringResource(R.string.aero_music_yt_bad)
                AeroMusic.youtubeError != 0 -> stringResource(R.string.aero_music_yt_error, AeroMusic.youtubeError)
                else -> stringResource(R.string.aero_music_yt_ok)
            },
        ) {
            XdTextInput(
                link, { link = it; AeroMusic.setYoutube(context, it) },
                Modifier, placeholder = stringResource(R.string.aero_music_yt_hint), mono = true, enabled = true, width = 220.dp,
            )
        }
        XdSheetOption(stringResource(R.string.aero_music_volume)) {
            XdSlider(AeroMusic.volume, { AeroMusic.setVolume(context, it) }, 0f..1f, steps = 0, label = stringResource(R.string.aero_music_volume))
        }
        XdSheetOption(
            stringResource(R.string.aero_music_tracks),
            subtitle = if (AeroMusic.trackCount == 0) stringResource(R.string.aero_music_none) else stringResource(R.string.aero_music_count, AeroMusic.trackCount),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 4.dp)) {
                XdButton(stringResource(R.string.aero_music_add), { picker.launch(arrayOf("audio/*")) }, size = XdButtonSize.SM, icon = XdIcons.plus, enabled = !busy)
                if (AeroMusic.trackCount > 0) XdIconButton(XdIcons.trash, stringResource(R.string.aero_music_clear), { AeroMusic.clear(context) }, enabled = !busy)
            }
        }
    }
}

/** The optional SteamGridDB key that widens the online cover search. */
@Composable
fun AeroCoverOptions() {
    val context = LocalContext.current
    remember { CoverOnlinePrefs.load(context) }
    var text by remember { mutableStateOf(CoverOnlinePrefs.key) }
    XdSheetOption(stringResource(R.string.cover_sgdb_key), subtitle = stringResource(R.string.cover_sgdb_key_note)) {
        XdTextInput(
            text, { text = it; CoverOnlinePrefs.set(context, it) },
            Modifier, placeholder = stringResource(R.string.cover_sgdb_key_hint), mono = true, enabled = true, width = 200.dp,
        )
    }
}
