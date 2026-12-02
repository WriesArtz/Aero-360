package xendroid.compose.ui.library

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import coil.compose.AsyncImage
import xendroid.compose.R
import xendroid.compose.data.Game
import xendroid.compose.gamepad.NavRepeat
import xendroid.compose.ui.design.Aero
import xendroid.compose.ui.design.CFrame
import xendroid.compose.ui.design.LocalSwapConfirm
import xendroid.compose.ui.design.LocalXdNavigator
import xendroid.compose.ui.design.PadButton
import xendroid.compose.ui.design.XdEmpty
import xendroid.compose.ui.design.XdHint
import xendroid.compose.ui.design.XdIconButton
import xendroid.compose.ui.design.XdIcons
import xendroid.compose.ui.design.XdText

/** Whether the library shows the Aero dashboard (default) or the classic touch library. */
object AeroDashboardStore {
    private const val PREFS = "ui_look"
    private const val KEY = "aero_dashboard"
    fun read(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    fun write(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY, on) }
}

private val TileGap = 6.dp

/**
 * The library as an Aero dashboard: category words along the top, a mosaic of glass tiles around
 * the focused game's big tile, the water background behind, the button hints along the bottom.
 * It takes what [LibraryController] takes, so either can be shown for the same data. Left/Right
 * (or Up/Down) move through the games, A plays, X opens the sheet, Y favourites, LB/RB change
 * the category, LT/RT jump five games. In portrait the mosaic becomes the big tile and a grid.
 */
@Composable
fun LibraryAeroDashboard(
    data: LibraryData,
    tab: LibraryFilter,
    onTab: (LibraryFilter) -> Unit,
    focusedId: String?,
    onFocusedId: (String) -> Unit,
    artOf: (Game) -> CoverArt,
    @Suppress("UNUSED_PARAMETER") lastSession: (Game) -> String?,
    @Suppress("UNUSED_PARAMETER") patches: (Game) -> String?,
    onPlay: (Game) -> Unit,
    onOpen: (Game) -> Unit,
    onFavorite: (Game) -> Unit,
    gamertag: String?,
    preparing: Boolean,
    onMenu: (() -> Unit)? = null,
) {
    val tabs = controllerTabs(data)
    val current = tabs.firstOrNull { it == tab } ?: LibraryFilter.All
    val games = remember(data, current) {
        data.shown(current, "").let { if (current == LibraryFilter.All) data.sorted(it, LibrarySort.NAME_ASC) else it }
    }
    val index = games.indexOfFirst { it.stableId == focusedId }.coerceAtLeast(0)
    val game = games.getOrNull(index)
    var searching by remember { mutableStateOf(false) }
    val swap = LocalSwapConfirm.current
    val keys = remember { FocusRequester() }
    val repeat = remember { NavRepeat() }
    val shiftTab: (Int) -> Unit = { d ->
        val i = tabs.indexOf(current)
        onTab(tabs[Math.floorMod(i + d, tabs.size)])
    }
    val move: (Int) -> Unit = { d ->
        if (games.isNotEmpty()) onFocusedId(games[(index + d).coerceIn(0, games.lastIndex)].stableId)
    }
    CFrame(
        art = null,
        hints = listOf(
            XdHint(if (swap) "B" else "A", stringResource(R.string.lib_play)) { game?.let(onPlay) },
            XdHint("X", stringResource(R.string.xd_lib_sheet)) { game?.let(onOpen) },
            XdHint("Y", stringResource(if (game != null && data.favorite(game)) R.string.xd_lib_unfavorite else R.string.xd_lib_favorite)) { game?.let(onFavorite) },
            XdHint("LB/RB", stringResource(R.string.xd_hint_tabs)) { shiftTab(1) },
            XdHint("LT/RT", stringResource(R.string.xd_hint_jump)) { move(5) },
            XdHint("≡", stringResource(R.string.xd_hint_menu)),
        ),
        onShoulder = shiftTab,
        onPad = { b ->
            when (b) {
                PadButton.X -> { game?.let(onOpen); true }
                PadButton.Y -> { game?.let(onFavorite); true }
                PadButton.SELECT -> { searching = true; true }
                PadButton.LT -> { move(-5); true }
                PadButton.RT -> { move(5); true }
                else -> false
            }
        },
    ) { openGuide ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val portrait = maxHeight > maxWidth
            Column(Modifier.fillMaxSize().padding(horizontal = if (portrait) 12.dp else 28.dp)) {
                AeroTabs(
                    tabs = tabs, current = current, onTab = onTab, portrait = portrait,
                    gamertag = gamertag, onSearch = { searching = true }, onMenu = onMenu, onGuide = openGuide,
                )
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .focusRequester(keys)
                        .onPreviewKeyEvent { e ->
                            val code = e.nativeKeyEvent.keyCode
                            val dir = when (code) {
                                AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_UP -> -1
                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_DPAD_DOWN -> 1
                                else -> 0
                            }
                            if (dir != 0 && games.isNotEmpty()) {
                                if (e.type == KeyEventType.KeyUp) { repeat.release(); return@onPreviewKeyEvent true }
                                if (repeat.press(dir, SystemClock.uptimeMillis())) move(dir)
                                return@onPreviewKeyEvent true
                            }
                            if (code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER) {
                                if (game != null && !preparing && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) onPlay(game)
                                return@onPreviewKeyEvent true
                            }
                            false
                        }
                        .focusable(),
                ) {
                    when {
                        games.isEmpty() -> XdEmpty(stringResource(R.string.xd_lib_empty_tab))
                        portrait -> AeroPortrait(games, index, artOf, data, onSelect = { onFocusedId(games[it].stableId) }, onOpen = onOpen)
                        else -> AeroLandscape(games, index, artOf, data, onSelect = { onFocusedId(games[it].stableId) }, onOpen = onOpen, onTab = onTab)
                    }
                }
            }
        }
    }
    LaunchedEffect(current, games.isNotEmpty()) { if (games.isNotEmpty()) runCatching { keys.requestFocus() } }
    if (searching) SearchSheet(data, artOf, onDismiss = { searching = false }) { g ->
        searching = false
        onTab(LibraryFilter.All)
        onFocusedId(g.stableId)
    }
}

@Composable
private fun AeroTabs(
    tabs: List<LibraryFilter>,
    current: LibraryFilter,
    onTab: (LibraryFilter) -> Unit,
    portrait: Boolean,
    gamertag: String?,
    onSearch: () -> Unit,
    onMenu: (() -> Unit)?,
    onGuide: () -> Unit,
) {
    val nav = LocalXdNavigator.current
    Row(
        Modifier.fillMaxWidth().height(58.dp).padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            for (t in tabs) {
                val on = t == current
                Text(
                    tabTitle(t).lowercase(),
                    style = XdText.heroSm.copy(
                        fontSize = if (on) 28.sp else 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Normal,
                        shadow = Shadow(Color(0x66063B73), offset = Offset(0f, 2f), blurRadius = 6f),
                    ),
                    color = if (on) Color.White else Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Tab) { onTab(t) }
                        .semantics { selected = on }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
        XdIconButton(XdIcons.search, stringResource(R.string.lib_search), onSearch)
        if (onMenu != null) XdIconButton(XdIcons.more, stringResource(R.string.lib_more), onMenu)
        Row(
            Modifier.clip(RoundedCornerShape(50)).clickable { onGuide() }.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Icon(XdIcons.user, null, Modifier.size(16.dp), tint = Color.White)
            }
            if (!portrait) Text(gamertag ?: nav.gamertag.orEmpty(), style = XdText.labelSm, color = Color.White, maxLines = 1)
        }
    }
}

/** The mosaic: a previous game and two shortcuts on the left, the focused game big in the middle, the next ones around. */
@Composable
private fun AeroLandscape(
    games: List<Game>,
    index: Int,
    artOf: (Game) -> CoverArt,
    data: LibraryData,
    onSelect: (Int) -> Unit,
    onOpen: (Game) -> Unit,
    onTab: (LibraryFilter) -> Unit,
) {
    @Composable
    fun Slot(modifier: Modifier, i: Int) {
        val g = games.getOrNull(i)
        AeroGameTile(
            modifier, g, g?.let(artOf), favorite = g != null && data.favorite(g), focused = false, big = false,
            onClick = { onSelect(i) },
        )
    }
    Row(Modifier.fillMaxSize().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
            Slot(Modifier.weight(1f).fillMaxWidth(), index - 1)
            AeroQuickTile(Modifier.weight(1f).fillMaxWidth(), XdIcons.starFilled, stringResource(R.string.lib_favorites)) { onTab(LibraryFilter.Favorites) }
            AeroQuickTile(Modifier.weight(1f).fillMaxWidth(), XdIcons.clock, stringResource(R.string.xd_lib_recent)) { onTab(LibraryFilter.Recent) }
        }
        Column(Modifier.weight(2.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
            val g = games[index]
            AeroGameTile(
                Modifier.weight(2f).fillMaxWidth(), g, artOf(g), favorite = data.favorite(g), focused = true, big = true,
                onClick = { onOpen(g) },
            )
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                Slot(Modifier.weight(1f).fillMaxHeight(), index + 1)
                Slot(Modifier.weight(1f).fillMaxHeight(), index + 2)
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
            Slot(Modifier.weight(1f).fillMaxWidth(), index + 3)
            Slot(Modifier.weight(1f).fillMaxWidth(), index + 4)
            Slot(Modifier.weight(1f).fillMaxWidth(), index + 5)
        }
    }
}

/** Portrait: the focused game as a wide tile, then every game of the category in a two-column grid. */
@Composable
private fun AeroPortrait(
    games: List<Game>,
    index: Int,
    artOf: (Game) -> CoverArt,
    data: LibraryData,
    onSelect: (Int) -> Unit,
    onOpen: (Game) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        val g = games[index]
        AeroGameTile(
            Modifier.fillMaxWidth().height(190.dp), g, artOf(g), favorite = data.favorite(g), focused = true, big = true,
            onClick = { onOpen(g) },
        )
        Spacer(Modifier.height(TileGap))
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(TileGap), horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            items(games.size, key = { games[it].stableId }) { i ->
                val item = games[i]
                AeroGameTile(
                    Modifier.fillMaxWidth().height(96.dp), item, artOf(item), favorite = data.favorite(item), focused = i == index, big = false,
                    onClick = { onSelect(i) },
                )
            }
        }
    }
}

/** A glass tile with a game's art, a gloss on its upper half and its name on a bar at the bottom. A null game is an empty pane. */
@Composable
private fun AeroGameTile(
    modifier: Modifier,
    game: Game?,
    art: CoverArt?,
    favorite: Boolean,
    focused: Boolean,
    big: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(5.dp)
    val border = if (focused) BorderStroke(3.dp, Color.White) else BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
    Box(
        modifier.clip(shape).background(Aero.tileTint.copy(alpha = 0.5f)).border(border, shape)
            .then(if (game != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        if (game != null && art != null) {
            if (!art.smart) {
                AsyncImage(art.model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    AsyncImage(art.model, null, Modifier.fillMaxSize().blur(18.dp), contentScale = ContentScale.Crop, alpha = 0.9f)
                    val icon = minOf(maxWidth, maxHeight) * 0.5f
                    AsyncImage(
                        art.model, null,
                        Modifier.align(Alignment.Center).size(icon).clip(RoundedCornerShape(icon * 0.14f)),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.20f), 0.5f to Color.White.copy(alpha = 0.04f),
                    0.5f to Color.Transparent, 1f to Color.Transparent,
                ),
            ),
        )
        if (game != null) {
            if (favorite) Icon(XdIcons.starFilled, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(if (big) 22.dp else 16.dp), tint = Color(0xFFFFD54A))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Aero.bar.copy(alpha = 0.72f)).padding(horizontal = 10.dp, vertical = if (big) 8.dp else 5.dp)) {
                Text(
                    game.name, style = if (big) XdText.label else XdText.labelSm, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A glass shortcut tile (favourites, recent) with a big icon and its name at the bottom. */
@Composable
private fun AeroQuickTile(modifier: Modifier, icon: ImageVector, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier.clip(shape)
            .background(Brush.verticalGradient(listOf(Aero.aqua.copy(alpha = 0.42f), Aero.tileTint.copy(alpha = 0.55f))))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)), shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.20f), 0.5f to Color.White.copy(alpha = 0.04f),
                    0.5f to Color.Transparent, 1f to Color.Transparent,
                ),
            ),
        )
        Icon(icon, null, Modifier.align(Alignment.Center).size(44.dp), tint = Color.White.copy(alpha = 0.85f))
        Text(
            label, style = XdText.labelSm, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
