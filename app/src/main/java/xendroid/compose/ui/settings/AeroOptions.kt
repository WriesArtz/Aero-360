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
