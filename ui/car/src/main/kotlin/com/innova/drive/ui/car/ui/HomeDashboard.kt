package com.innova.drive.ui.car.ui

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
import com.innova.drive.core.design.components.Tile
import com.innova.drive.core.design.components.launcherTileWidth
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
    HomeShortcut(InnovaIcons.Traffic, stringResource(R.string.car_tile_traffic)) { nav.open(CarSection.WEATHER) },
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
 * How many dock slots fit: the largest n (≤ [maxSlots]) for which n equal tiles, each wide enough for the widest
 * label actually shown (the first n − 1 shortcuts plus "Tümü", or all of them), fit in [available]. Pure.
 */
internal fun dockSlots(labelWidths: List<Dp>, allWidth: Dp, available: Dp, gap: Dp, minTouch: Dp, maxSlots: Int): Int {
    for (n in minOf(maxSlots, labelWidths.size) downTo 3) {
        val shown = if (n >= labelWidths.size) labelWidths else labelWidths.take(n - 1) + allWidth
        val tile = launcherTileWidth(shown.max(), minTouch)
        if (tile * n + gap * (n - 1) <= available) return n
    }
    return 3
}

/**
 * One row of large icon-over-label shortcuts. Shows as many as fit at full size (at most six); when some do not
 * fit, the last slot is "Tümü". Labels are measured, so they are never shrunk or ellipsized.
 */
@Composable
internal fun ShortcutDock(shortcuts: List<HomeShortcut>, onAll: () -> Unit, modifier: Modifier = Modifier) {
    val allLabel = stringResource(R.string.car_tile_all)
    val style = InnovaTheme.typography.label
    val widths = labelWidths(shortcuts.map { it.title } + allLabel, style)
    val minTouch = InnovaTheme.sizes.minTouch
    val gap = InnovaTheme.spacing.s
    BoxWithConstraints(modifier.fillMaxWidth().testTag("home_shortcuts")) {
        val slots = dockSlots(widths.dropLast(1), widths.last(), maxWidth, gap, minTouch, MaxDockSlots)
        val visible = if (slots >= shortcuts.size) shortcuts else shortcuts.take(slots - 1) + HomeShortcut(InnovaIcons.AllApps, allLabel, onAll)
        // Wide panels: tiles keep a comfortable width and the dock is centred instead of stretched.
        val share = (maxWidth - gap * (visible.size - 1)) / visible.size
        val shownWidest = visible.maxOf { v -> widths.getOrElse(shortcuts.indexOf(v)) { widths.last() } }
        val width = minOf(share, maxOf(200.dp, launcherTileWidth(shownWidest, minTouch)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
            visible.forEach { s -> Tile(s.icon, s.title, s.onClick, Modifier.width(width)) }
        }
    }
}

private const val MaxDockSlots = 6

/** All sections as a launcher grid (Home › Tümü). */
@Composable
internal fun AllAppsScreen(shortcuts: List<HomeShortcut>) {
    val style = InnovaTheme.typography.label
    val tileWidth = launcherTileWidth(labelWidths(shortcuts.map { it.title }, style).max(), InnovaTheme.sizes.minTouch)
    val gap = InnovaTheme.spacing.m
    BoxWithConstraints(Modifier.fillMaxSize().padding(ScreenPadding).testTag("all_apps")) {
        val minWidth = maxOf(tileWidth, 120.dp)
        val columns = launcherColumns(maxWidth, minWidth, gap).coerceIn(2, 6)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
            shortcuts.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { s -> Tile(s.icon, s.title, s.onClick, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
