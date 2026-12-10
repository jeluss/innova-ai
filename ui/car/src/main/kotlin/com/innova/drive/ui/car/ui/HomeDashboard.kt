package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.SpeedLimitSign
import com.innova.drive.core.design.components.Tile
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.SpeedSign

/** One Home shortcut. [accent] null = `primary`. */
@Immutable
internal data class HomeShortcut(val icon: ImageVector, val title: String, val subtitle: String, val accent: Color?, val onClick: () -> Unit)

/** Every section is reachable from Home, so sections that leave the rail on short screens are never lost. */
@Composable
internal fun homeShortcuts(nav: CarNavState): List<HomeShortcut> {
    val colors = InnovaTheme.colors
    return listOf(
        HomeShortcut(InnovaIcons.Media, stringResource(R.string.car_tile_media), stringResource(R.string.car_tile_media_sub), null) { nav.open(CarSection.MEDIA) },
        HomeShortcut(InnovaIcons.Fuel, stringResource(R.string.car_tile_fuel), stringResource(R.string.car_tile_fuel_sub), null) { nav.open(CarSection.FUEL) },
        HomeShortcut(InnovaIcons.Weather, stringResource(R.string.car_tile_weather), stringResource(R.string.car_tile_weather_sub), null) { nav.open(CarSection.WEATHER) },
        HomeShortcut(InnovaIcons.Traffic, stringResource(R.string.car_tile_traffic), stringResource(R.string.car_tile_traffic_sub), null) { nav.open(CarSection.WEATHER) },
        HomeShortcut(InnovaIcons.Trip, stringResource(R.string.car_tile_trip), stringResource(R.string.car_tile_trip_sub), null) { nav.open(CarSection.TRIP) },
        HomeShortcut(InnovaIcons.Places, stringResource(R.string.car_tile_places_short), stringResource(R.string.car_tile_places_sub), null) { nav.open(CarSection.PLACES) },
        HomeShortcut(InnovaIcons.Pharmacy, stringResource(R.string.car_tile_pharmacy), stringResource(R.string.car_tile_pharmacy_sub), colors.success) { nav.open(CarSection.PHARMACY) },
        HomeShortcut(InnovaIcons.Earthquake, stringResource(R.string.car_tile_quake), stringResource(R.string.car_tile_quake_sub), colors.warning) { nav.open(CarSection.EARTHQUAKE) },
    )
}

/**
 * One row of tiles. All tiles share the width when each gets at least [minWidth]; otherwise the row scrolls
 * horizontally with fixed-width tiles (touch drag, rotary/D-pad focus brings off-screen tiles into view).
 */
@Composable
internal fun ShortcutRow(shortcuts: List<HomeShortcut>, vertical: Boolean, modifier: Modifier = Modifier) {
    val gutter = InnovaTheme.spacing.m
    val minWidth = if (vertical) 128.dp else 176.dp
    BoxWithConstraints(modifier.fillMaxWidth().testTag("home_shortcuts")) {
        val perTile = (maxWidth - gutter * (shortcuts.size - 1)) / shortcuts.size
        if (perTile >= minWidth) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                shortcuts.forEach { s -> ShortcutTile(s, vertical, Modifier.weight(1f)) }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(gutter), modifier = Modifier.fillMaxWidth()) {
                items(shortcuts, key = { it.title }) { s -> ShortcutTile(s, vertical, Modifier.width(minWidth)) }
            }
        }
    }
}

/** Tiles in a fixed-column grid (ultra-wide side column, portrait-ish bottom block). */
@Composable
internal fun ShortcutGrid(shortcuts: List<HomeShortcut>, columns: Int, vertical: Boolean, modifier: Modifier = Modifier) {
    val gutter = InnovaTheme.spacing.m
    Column(modifier.testTag("home_shortcuts"), verticalArrangement = Arrangement.spacedBy(gutter)) {
        shortcuts.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                row.forEach { s -> ShortcutTile(s, vertical, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortcutTile(s: HomeShortcut, vertical: Boolean, modifier: Modifier) {
    Tile(s.icon, s.title, s.onClick, modifier, subtitle = s.subtitle, compact = !vertical, accent = s.accent)
}

/**
 * OSM speed limit: regulatory roundel, "OSM · levhalar geçerlidir" and "varsayılan" for legal defaults.
 * Only composed when a limit is known; never shows speed cameras.
 */
@Composable
internal fun SpeedLimitCard(sign: SpeedSign, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val compact = LocalCarLayout.current.compact
    Panel(modifier.testTag("speed_limit"), contentPadding = PaddingValues(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SpeedLimitSign(sign.kmh, size = if (compact) 52.dp else 60.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.car_speed_title), style = type.label, color = colors.textPrimary, maxLines = 1)
                Text(stringResource(R.string.car_speed_osm_label), style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sign.legalDefault) {
                    Spacer(Modifier.height(2.dp))
                    InfoPill(stringResource(R.string.car_speed_default))
                }
            }
        }
    }
}
