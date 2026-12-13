package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.theme.GlassTokens
import com.innova.drive.core.design.components.Tile
import com.innova.drive.core.design.components.glassPanel
import com.innova.drive.core.design.components.LocalGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.LineEdge
import com.innova.drive.core.design.components.ShortcutItem
import com.innova.drive.core.design.components.hairlineEdge
import com.innova.drive.core.design.components.shortcutItemWidth
import androidx.compose.foundation.layout.fillMaxHeight
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection

/** One launcher shortcut: a single short word under an icon. */
@Immutable
internal data class HomeShortcut(val icon: ImageVector, val title: String, val onClick: () -> Unit)

/** Home dock, most useful while driving first. Every section stays reachable through "Tümü". */
@Composable
internal fun dockShortcuts(nav: CarNavState, videoAllowed: Boolean): List<HomeShortcut> = listOf(
    HomeShortcut(InnovaIcons.Media, stringResource(R.string.car_tile_media)) { nav.open(CarSection.MEDIA) },
    HomeShortcut(InnovaIcons.Fuel, stringResource(R.string.car_tile_fuel)) { nav.open(CarSection.FUEL) },
    HomeShortcut(InnovaIcons.Weather, stringResource(R.string.car_tile_weather)) { nav.open(CarSection.WEATHER) },
    HomeShortcut(InnovaIcons.Traffic, stringResource(R.string.car_tile_traffic)) { nav.open(CarSection.TRAFFIC) },
    HomeShortcut(InnovaIcons.YouTube, stringResource(R.string.car_media_tab_youtube)) { nav.openYouTube(videoAllowed) },
    HomeShortcut(InnovaIcons.Trip, stringResource(R.string.car_tile_trip)) { nav.open(CarSection.TRIP) },
    HomeShortcut(InnovaIcons.Places, stringResource(R.string.car_tile_places_short)) { nav.open(CarSection.PLACES) },
    HomeShortcut(InnovaIcons.Pharmacy, stringResource(R.string.car_tile_pharmacy)) { nav.open(CarSection.PHARMACY) },
    HomeShortcut(InnovaIcons.Earthquake, stringResource(R.string.car_tile_quake)) { nav.open(CarSection.EARTHQUAKE) },
)

/** "Tümü" page: every section, including the ones that left the rail on short screens. */
@Composable
internal fun allShortcuts(nav: CarNavState, videoAllowed: Boolean): List<HomeShortcut> =
    dockShortcuts(nav, videoAllowed) + HomeShortcut(InnovaIcons.Settings, stringResource(R.string.car_nav_settings)) { nav.open(CarSection.SETTINGS) }

/** Label widths in [style], in dp. */
@Composable
private fun labelWidths(labels: List<String>, style: TextStyle): List<Dp> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, style, density) {
        with(density) { labels.map { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width.toDp() } }
    }
}

/** Columns of [tileWidth] that fit in [available] with [gap]. */
internal fun launcherColumns(available: Dp, tileWidth: Dp, gap: Dp): Int = ((available + gap) / (tileWidth + gap)).toInt()

/**
 * How many dock slots fit: the largest n (≤ [maxSlots]) for which the first n − 1 shortcuts plus "Tümü" (or all of
 * them), each at its own measured width ([itemWidths], [allWidth]), fit in [available] with [gap]. Pure.
 */
internal fun dockSlots(itemWidths: List<Dp>, allWidth: Dp, available: Dp, gap: Dp, maxSlots: Int): Int {
    for (n in minOf(maxSlots, itemWidths.size) downTo 3) {
        val shown = if (n >= itemWidths.size) itemWidths else itemWidths.take(n - 1) + allWidth
        val total = shown.fold(0.dp) { acc, w -> acc + w } + gap * (n - 1)
        if (total <= available) return n
    }
    return 3
}

/**
 * v4 dock: one row of inline icon + label shortcuts under a hairline, left-aligned on the content grid (no tiles,
 * no wells). Shows as many as fit at full size (at most six); when some do not fit, the last slot is "Tümü".
 * Labels are measured, so they are never shrunk or ellipsized.
 */
@Composable
internal fun ShortcutDock(shortcuts: List<HomeShortcut>, onAll: () -> Unit, modifier: Modifier = Modifier) {
    val allLabel = stringResource(R.string.car_tile_all)
    val style = InnovaTheme.typography.label
    val labels = labelWidths(shortcuts.map { it.title } + allLabel, style)
    val widths = labels.map { shortcutItemWidth(it) }
    val gap = if (InnovaTheme.sizes.compact) InnovaTheme.spacing.xs else InnovaTheme.spacing.m
    val glass = LocalGlass.current
    BoxWithConstraints((if (glass) modifier.fillMaxWidth() else modifier.fillMaxWidth().hairlineEdge(LineEdge.TOP).padding(top = 1.dp)).testTag("home_shortcuts")) {
        val slots = dockSlots(widths.dropLast(1), widths.last(), maxWidth, gap, MaxDockSlots)
        val visible = if (slots >= shortcuts.size) shortcuts else shortcuts.take(slots - 1) + HomeShortcut(InnovaIcons.AllApps, allLabel, onAll)
        if (glass) {
            // v5.1: one glass bar holding the shortcuts, evenly spread.
            Row(Modifier.fillMaxWidth().glassPanel(GlassTokens.railShape), horizontalArrangement = Arrangement.SpaceEvenly) {
                visible.forEach { s -> ShortcutItem(s.icon, s.title, s.onClick, plain = true) }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                visible.forEach { s -> ShortcutItem(s.icon, s.title, s.onClick) }
            }
        }
    }
}

private const val MaxDockSlots = 6

/**
 * All sections (Home › Tümü), v4: a menu in columns — inline icon + label entries separated by hairlines, not a grid
 * of identical tiles. Columns follow the widest label; wide panels keep a readable group width.
 */
@Composable
internal fun AllAppsScreen(shortcuts: List<HomeShortcut>) {
    val style = InnovaTheme.typography.label
    val itemWidth = shortcutItemWidth(labelWidths(shortcuts.map { it.title }, style).max())
    val gap = if (InnovaTheme.sizes.compact) InnovaTheme.spacing.m else InnovaTheme.spacing.xl
    BoxWithConstraints(Modifier.fillMaxSize().padding(ScreenPadding).testTag("all_apps")) {
        val minWidth = maxOf(itemWidth, 180.dp)
        val columns = launcherColumns(maxWidth, minWidth, gap).coerceIn(2, 4)
        val groupWidth = minOf(maxWidth, (minWidth + 120.dp) * columns + gap * (columns - 1))
        Column(Modifier.width(groupWidth).fillMaxHeight().verticalScroll(rememberScrollState())) {
            shortcuts.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { s ->
                        if (LocalGlass.current) {
                            // v5.1: a grid of glass tiles, icon over label.
                            Tile(s.icon, s.title, s.onClick, Modifier.weight(1f).padding(vertical = 6.dp))
                        } else {
                            ShortcutItem(s.icon, s.title, s.onClick, Modifier.weight(1f).hairlineEdge(LineEdge.BOTTOM))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
