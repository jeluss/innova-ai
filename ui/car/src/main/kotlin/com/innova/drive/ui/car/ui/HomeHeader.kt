package com.innova.drive.ui.car.ui

import com.innova.drive.ui.car.state.BestFuel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.innova.drive.core.design.components.SpeedLimitSign
import com.innova.drive.core.design.components.Tile
import com.innova.drive.core.design.components.WeatherGlyph
import com.innova.drive.core.design.components.glassPanel
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.GlassTokens
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.rememberCarNavigator
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.SpeedSign
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val LongDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM EEEE", TurkishLocale)

private val TileMin = 72.dp
private val FourColTile = 120.dp

private fun headerHeight(height: Dp): Dp = (height * 0.28f).coerceIn(84.dp, 200.dp)
private fun gapFor(width: Dp): Dp = if (width < 900.dp) 12.dp else 16.dp

/** Right column of the v5.3 home: tile columns and whether the navigation card has its own row. */
internal data class HomeTiles(val cols: Int, val navCard: Boolean)

/**
 * Right column layout: navigation card + 2×2 tiles when two rows fit under it; else card + 4 tiles in a row when each
 * is wide enough; else (short head units such as the CN7) navigation becomes one of the 2×2 tiles. Null = the v5.3
 * home does not fit. Pure.
 */
internal fun homeTiles(rightWidth: Dp, rightHeight: Dp, gap: Dp, navHeight: Dp): HomeTiles? {
    val rest = rightHeight - navHeight - gap
    return when {
        rest >= TileMin * 2 + gap -> HomeTiles(2, navCard = true)
        rest >= TileMin && (rightWidth - gap * 3) / 4 >= FourColTile -> HomeTiles(4, navCard = true)
        rightHeight >= TileMin * 2 + gap && (rightWidth - gap) / 2 >= 110.dp -> HomeTiles(2, navCard = false)
        else -> null
    }
}

/**
 * Whether the v5.3 home (sky header + cards) fits the content area ([width] × [height]); otherwise the card layout is
 * kept (short head units). Pure, mirrors [HomeHeaderLayout]'s measurements.
 */
internal fun homeHeaderFits(width: Dp, height: Dp, navHeight: Dp): Boolean {
    if (width < 540.dp || height < 290.dp) return false
    val gap = gapFor(width)
    val bottom = height - headerHeight(height) - gap
    val right = (width - gap) * 0.46f
    return homeTiles(right, bottom, gap, navHeight) != null
}

/**
 * Home v5.3 (user reference): the sky of the current weather with mountains behind a big clock + date on the left and
 * an illustrated weather summary on the right; below, the media card and a column with the navigation card and four
 * shortcut tiles. Every value is real (no weather → no weather block; no home favourite → "Yakınımda bir yer seç").
 */
@Composable
internal fun HomeHeaderLayout(
    weather: UiState<WeatherReport>,
    fuel: UiState<BestFuel>,
    onRetryFuel: () -> Unit,
    sign: SpeedSign?,
    favorites: List<FavoriteLocation>,
    nav: CarNavState,
    media: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().testTag("home_v5")) {
        val narrow = maxWidth < 900.dp
        val gap = gapFor(maxWidth)
        val headerH = headerHeight(maxHeight)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth().height(headerH).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ClockBlock(headerH, sign, Modifier.weight(1f))
                (weather as? UiState.Ready)?.data?.let { report ->
                    WeatherHeader(report, headerH, onOpen = { nav.open(CarSection.WEATHER) })
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                media(Modifier.weight(0.54f).fillMaxHeight().glassPanel().padding(if (narrow) 8.dp else 12.dp))
                RightColumn(fuel, onRetryFuel, favorites, nav, gap, Modifier.weight(0.46f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun ClockBlock(headerH: Dp, sign: SpeedSign?, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val now = carNow() ?: Instant.now()
    val zone = LocalCarZone.current
    val clockSize = when {
        headerH >= 170.dp -> 92.sp
        headerH >= 130.dp -> 72.sp
        else -> 54.sp
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text(
                formatClock(now, zone),
                style = type.numericHero.copy(fontSize = clockSize, lineHeight = clockSize * 1.05f, fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.testTag("home_clock"),
            )
            if (headerH >= 110.dp) {
                Text(LongDate.withZone(zone).format(now), style = type.body, color = colors.textSecondary, maxLines = 1, softWrap = false)
            }
        }
        if (sign != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            SpeedLimitSign(sign.kmh, Modifier.testTag("speed_limit"), size = if (headerH >= 130.dp) 64.dp else 52.dp)
        }
    }
}

@Composable
private fun WeatherHeader(report: WeatherReport, headerH: Dp, onOpen: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val c = report.current
    val glyph = (headerH * 0.62f).coerceIn(56.dp, 120.dp)
    val zone = LocalCarZone.current
    val today = (carNow() ?: Instant.now()).atZone(zone).toLocalDate()
    val todays = report.hourly.filter { it.time.atZone(zone).toLocalDate() == today }.map { it.temperatureC }
    val hiLo = if (todays.size >= 4) todays.max().roundToInt() to todays.min().roundToInt() else null
    Row(
        Modifier
            .innovaClickable(shape = GlassTokens.shape, onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("home_weather"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeatherGlyph(c.condition, c.isDay, Modifier.size(glyph))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column {
            if (headerH >= 150.dp) {
                report.placeName?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(InnovaIcons.Places, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(it, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(220.dp))
                    }
                }
            }
            val temp = stringResource(R.string.car_temp_c, c.temperatureC.roundToInt())
            if (headerH >= 110.dp) {
                Text(temp, style = type.numericLarge.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 1, softWrap = false)
                Text(conditionLabel(c.condition), style = type.body, color = colors.textPrimary, maxLines = 1, softWrap = false)
            } else {
                // Short header: temperature and condition on one line.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(temp, style = type.title.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 1, softWrap = false)
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    Text(conditionLabel(c.condition), style = type.body, color = colors.textSecondary, maxLines = 1, softWrap = false)
                }
            }
            if (hiLo != null && headerH >= 120.dp) {
                Text(
                    stringResource(R.string.car_home_hilo, stringResource(R.string.car_temp, hiLo.first), stringResource(R.string.car_temp, hiLo.second)),
                    style = type.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Icon(InnovaIcons.Chevron, null, tint = colors.textSecondary, modifier = Modifier.padding(start = 4.dp).size(28.dp))
    }
}

@Composable
private fun RightColumn(fuel: UiState<BestFuel>, onRetryFuel: () -> Unit, favorites: List<FavoriteLocation>, nav: CarNavState, gap: Dp, modifier: Modifier) {
    val navigator = rememberCarNavigator()
    val toast = LocalCarToast.current
    val home = favorites.firstOrNull { it.kind == FavoriteKind.HOME }
    val noApp = stringResource(R.string.car_home_nav_no_app)
    BoxWithConstraints(modifier) {
        val navH = InnovaTheme.sizes.minTouch
        val layout = homeTiles(maxWidth, maxHeight, gap, navH) ?: HomeTiles(2, navCard = false)
        val cols = layout.cols
        val tileW = (maxWidth - gap * (cols - 1)) / cols
        val long = tileW >= 150.dp
        val wideCard = maxWidth >= 330.dp
        val navTitle = stringResource(if (home != null) R.string.car_home_nav_home else R.string.car_home_nav_title)
        val onNav = {
            if (home != null) {
                if (!navigator.navigate(NavigationTarget(home.label, home.location, home.address))) toast(noApp)
            } else {
                nav.open(CarSection.PLACES)
            }
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (layout.navCard) NavCard(
                title = navTitle,
                // The hint line only where it fits whole (narrow columns show the title alone).
                subtitle = if (wideCard) stringResource(if (home != null) R.string.car_home_nav_maps else R.string.car_home_nav_pick) else null,
                onClick = onNav,
                modifier = Modifier.fillMaxWidth().height(navH),
            )
            // The fuel tile shows the best price itself (real data only; loading / error states as on the v4 glance).
            val fuelTile: @Composable (Modifier) -> Unit = { m ->
                Box(m.glassPanel().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                    FuelGlance(fuel, onClick = { nav.open(CarSection.FUEL) }, onRetry = onRetryFuel, modifier = Modifier.fillMaxWidth(), smallPrice = tileW < 200.dp)
                }
            }
            val tiles = listOf(
                Triple(InnovaIcons.Traffic, if (long) R.string.car_home_tile_traffic else R.string.car_tile_traffic) { nav.open(CarSection.TRAFFIC) },
                Triple(InnovaIcons.Places, R.string.car_tile_places_short) { nav.open(CarSection.PLACES) },
                Triple(InnovaIcons.AllApps, if (long) R.string.car_home_tile_all else R.string.car_tile_all) { nav.allAppsOpen = true },
            )
            val navTile: @Composable (Modifier) -> Unit = { m -> Tile(InnovaIcons.Navigate, navTitle, onNav, m.testTag("home_nav_card"), accent = InnovaTheme.colors.primary) }
            val shortcutTiles = tiles.map { (icon, label, onClick) -> @Composable { m: Modifier -> Tile(icon, stringResource(label), onClick, m) } }
            // Without its own card row, navigation takes the traffic tile's place (traffic stays under "Tümü" and the rail).
            val cells: List<@Composable (Modifier) -> Unit> =
                if (layout.navCard) listOf(fuelTile) + shortcutTiles else listOf(navTile, fuelTile, shortcutTiles[1], shortcutTiles[2])
            cells.chunked(cols).forEach { row ->
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { cell -> cell(Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun NavCard(title: String, subtitle: String?, onClick: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Row(
        modifier
            .glassPanel()
            .innovaClickable(shape = GlassTokens.shape, onClick = onClick)
            .padding(horizontal = InnovaTheme.spacing.m)
            .testTag("home_nav_card"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            InnovaIcons.Navigate,
            null,
            tint = colors.primary,
            modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.14f)).padding(8.dp),
        )
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = type.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(InnovaIcons.Chevron, null, tint = colors.textSecondary, modifier = Modifier.size(28.dp))
    }
}
