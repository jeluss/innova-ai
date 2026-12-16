package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.theme.GlassTokens
import com.innova.drive.core.design.components.Tile
import com.innova.drive.core.design.components.glassPanel
import com.innova.drive.core.design.components.LocalGlass
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.innova.drive.core.design.components.FitLine
import com.innova.drive.core.design.components.WeatherGlyph
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.navigation.GuidanceColors
import com.innova.drive.core.navigation.ManeuverGlyph
import com.innova.drive.core.navigation.MapInsets
import com.innova.drive.core.navigation.MapModel
import kotlin.math.roundToInt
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

// ---------------- Home while guiding ----------------

/**
 * Home's layout while a route is being guided: [sideBySide] = map pane ([mapWidth]) beside a side panel (media, glance
 * tiles); otherwise (split windows, portrait, narrow) a guidance card on top of the usual media + dock.
 */
@Immutable
internal data class HomeGuidanceSplit(val sideBySide: Boolean, val mapWidth: Dp, val panelWidth: Dp)

/**
 * Landscape areas ≥ 560 dp wide (aspect ≥ 1.3): the map takes ~60–65 % and the side panel the rest — at least 240 dp
 * (one media card) and at most 640 dp (ultra-wide panels give the extra width to the map). Pure, unit tested.
 */
internal fun homeGuidanceSplit(width: Dp, height: Dp, gap: Dp): HomeGuidanceSplit {
    val aspect = if (height.value <= 0f) 2f else width.value / height.value
    if (width < 560.dp || aspect < 1.3f) return HomeGuidanceSplit(false, width, width)
    val panel = (width * 0.38f).coerceIn(240.dp, 640.dp)
    return HomeGuidanceSplit(true, width - gap - panel, panel)
}

/**
 * Home while guiding (user: "navi açıkken ana sayfada dursun, ekranı naviye göre böl"). Wide areas: the live map with
 * the next maneuver and the arrival time on the left, the media card and glance tiles on the right; the whole map pane
 * opens the navigation screen. Narrow areas: a guidance card (maneuver, distance, street, arrival) over media + dock.
 */
@Composable
internal fun HomeGuidanceLayout(
    state: com.innova.drive.ui.car.state.NavScreenState,
    weather: com.innova.drive.core.model.UiState<com.innova.drive.core.model.WeatherReport>,
    fuel: com.innova.drive.core.model.UiState<com.innova.drive.ui.car.state.BestFuel>,
    onRetryFuel: () -> Unit,
    nav: CarNavState,
    shortcuts: List<HomeShortcut>,
    media: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    val compact = InnovaTheme.sizes.compact
    val gap = if (compact) 8.dp else 12.dp
    val openMap = { nav.open(CarSection.NAV) }
    BoxWithConstraints(modifier.fillMaxSize().testTag("home_guidance")) {
        val split = homeGuidanceSplit(maxWidth, maxHeight, gap)
        val areaHeight = maxHeight
        if (split.sideBySide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                HomeMapPane(state, onOpen = openMap, modifier = Modifier.width(split.mapWidth).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    media(Modifier.weight(1f).fillMaxWidth().glassPanel().padding(if (compact) 6.dp else 10.dp))
                    val tileH = InnovaTheme.sizes.minTouch + (if (compact) 8.dp else 16.dp)
                    // Glance tiles only where the media card keeps its transport row above them.
                    if (areaHeight - tileH - gap >= 168.dp) {
                        val three = split.panelWidth >= 400.dp
                        Row(Modifier.fillMaxWidth().height(tileH), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            if (three) WeatherTile(weather, onOpen = { nav.open(CarSection.WEATHER) }, modifier = Modifier.weight(1f).fillMaxHeight())
                            androidx.compose.foundation.layout.Box(
                                Modifier.weight(1f).fillMaxHeight().glassPanel().padding(horizontal = 12.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                FuelGlance(fuel, onClick = { nav.open(CarSection.FUEL) }, onRetry = onRetryFuel, modifier = Modifier.fillMaxWidth(), smallPrice = true)
                            }
                            Tile(InnovaIcons.AllApps, stringResource(R.string.car_tile_all), { nav.allAppsOpen = true }, Modifier.weight(1f).fillMaxHeight().glassPanel(), compact = true)
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                HomeGuidanceCard(state, onOpen = openMap, modifier = Modifier.fillMaxWidth())
                media(Modifier.weight(1f).fillMaxWidth().glassPanel().padding(if (compact) 6.dp else 10.dp))
                ShortcutDock(shortcuts, onAll = { nav.allAppsOpen = true })
            }
        }
    }
}

/** Temperature + condition as one glass tile (real weather only; nothing when it is not loaded). */
@Composable
private fun WeatherTile(
    weather: com.innova.drive.core.model.UiState<com.innova.drive.core.model.WeatherReport>,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val report = (weather as? com.innova.drive.core.model.UiState.Ready)?.data
    if (report == null) {
        Spacer(modifier)
        return
    }
    val c = report.current
    Row(
        modifier
            .glassPanel()
            .innovaClickable(shape = GlassTokens.shape, onClick = onOpen)
            .padding(horizontal = 12.dp)
            .testTag("home_guidance_weather"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeatherGlyph(c.condition, c.isDay, Modifier.size(36.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(stringResource(R.string.car_temp_c, c.temperatureC.roundToInt()), style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, maxLines = 1, softWrap = false)
            Text(conditionLabel(c.condition), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Live map of the running guidance with the next maneuver on top and the arrival at the bottom. Passive (no map
 * gestures): one tap anywhere on the pane opens the navigation screen. Reads the session itself, so GPS updates
 * recompose only this pane.
 */
@Composable
internal fun HomeMapPane(state: com.innova.drive.ui.car.state.NavScreenState, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val session by state.active.collectAsState()
    val s = session ?: return
    val openLabel = stringResource(R.string.car_navi_open_map)
    val shape = GlassTokens.shape
    BoxWithConstraints(modifier.clip(shape).border(1.dp, GuidanceColors.panelStroke, shape).testTag("home_nav_map")) {
        val h = maxHeight.value.coerceAtLeast(1f)
        val cardH = if (maxHeight < 300.dp) 64.dp else 84.dp
        val model = state.look(
            MapModel(
                s.position, s.headingDegrees, listOf(s.route), 0, s.destination.location,
                follow = !s.arrived,
                insets = MapInsets(0.04f, ((cardH + 16.dp).value / h).coerceAtMost(0.4f), 0.04f, ((56.dp + 16.dp).value / h).coerceAtMost(0.35f)),
                progressMeters = s.progress?.alongMeters, nextManeuver = s.progress?.next,
                distanceToNextMeters = s.progress?.distanceToNextMeters, speedKmh = s.speedKmh,
                stops = s.stops.map { it.location },
            ),
        )
        LocalCarPreviewMap.current(model, Modifier.fillMaxSize())
        // A card of readable width (ultra-wide panes do not stretch it across the map).
        GuidanceSummary(s, Modifier.align(Alignment.TopStart).padding(8.dp).widthIn(max = 460.dp).fillMaxWidth().height(cardH), glyph = cardH - 20.dp, big = cardH >= 84.dp)
        ArrivalStrip(s, Modifier.align(Alignment.BottomStart).padding(8.dp))
        // Top-most: the whole pane is one target (the map under it takes no touches).
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxSize()
                .innovaClickable(shape = shape, onClickLabel = openLabel, onClick = onOpen)
                .semantics { contentDescription = openLabel }
                .testTag("home_nav_open"),
        )
    }
}

/** Narrow Home while guiding: maneuver glyph, distance and street, arrival at the end; tap → navigation screen. */
@Composable
internal fun HomeGuidanceCard(state: com.innova.drive.ui.car.state.NavScreenState, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val session by state.active.collectAsState()
    val s = session ?: return
    val openLabel = stringResource(R.string.car_navi_open_map)
    val h = if (InnovaTheme.sizes.compact) 72.dp else 88.dp
    Row(
        modifier
            .height(h)
            .mapCard()
            .innovaClickable(shape = MapCardShape, onClickLabel = openLabel, onClick = onOpen)
            .testTag("home_nav_card_active"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GuidanceSummary(s, Modifier.weight(1f).fillMaxHeight(), glyph = h - 24.dp, framed = false, big = !InnovaTheme.sizes.compact)
        ArrivalColumn(s, Modifier.padding(end = 14.dp))
    }
}

/** Next maneuver: glyph, distance (hero numeral) and street; "Vardınız" / rerouting replace them. */
@Composable
private fun GuidanceSummary(s: com.innova.drive.core.model.NavSession, modifier: Modifier, glyph: Dp, framed: Boolean = true, big: Boolean = false) {
    val p = s.progress
    val next = p?.next
    Row(
        (if (framed) modifier.mapCard() else modifier).padding(horizontal = 12.dp).testTag("home_nav_maneuver"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ManeuverGlyph(next, Modifier.size(glyph.coerceIn(36.dp, 64.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            when {
                s.arrived -> Text(stringResource(R.string.car_navi_arrived), style = InnovaTheme.typography.title.copy(fontWeight = FontWeight.SemiBold), color = GuidanceColors.signText, maxLines = 1)
                s.rerouting -> Text(stringResource(R.string.car_navi_rerouting), style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = GuidanceColors.signText, maxLines = 2)
                else -> {
                    p?.distanceToNextMeters?.let {
                        FitLine(distanceText(it), (if (big) InnovaTheme.typography.headline else InnovaTheme.typography.title).copy(fontWeight = FontWeight.SemiBold), GuidanceColors.signText, Modifier.testTag("home_nav_distance"))
                    }
                    val road = next?.streetName ?: next?.message ?: s.destination.name
                    Text(road, style = InnovaTheme.typography.bodySmall, color = GuidanceColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("home_nav_street"))
                }
            }
        }
    }
}

/** Arrival clock over "12 dk · 4,1 km" — one small card at the map's bottom edge. */
@Composable
private fun ArrivalStrip(s: com.innova.drive.core.model.NavSession, modifier: Modifier) {
    Row(modifier.mapCard().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ArrivalColumn(s, Modifier)
    }
}

@Composable
private fun ArrivalColumn(s: com.innova.drive.core.model.NavSession, modifier: Modifier) {
    val zone = LocalCarZone.current
    val p = s.progress
    val arrival = p?.arrival ?: s.route.arrival
    Column(modifier.testTag("home_nav_eta"), horizontalAlignment = Alignment.End) {
        Text(
            arrival?.let { formatClock(it, zone) } ?: "—",
            style = InnovaTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = GuidanceColors.signText,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            durationText(p?.remaining ?: s.route.travelTime) + " · " + distanceText(p?.remainingMeters ?: s.route.lengthMeters),
            style = InnovaTheme.typography.caption,
            color = GuidanceColors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}
