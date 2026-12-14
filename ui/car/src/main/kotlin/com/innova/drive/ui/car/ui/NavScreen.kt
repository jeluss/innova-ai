package com.innova.drive.ui.car.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SpeedLimitSign
import com.innova.drive.core.design.components.glassPanel
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.navigation.InnovaMap
import com.innova.drive.core.navigation.MapInsets
import com.innova.drive.core.navigation.MapModel
import com.innova.drive.core.navigation.MapPalette
import com.innova.drive.core.navigation.RouteSketch
import com.innova.drive.core.navigation.maneuverIcon
import com.innova.drive.core.design.components.FitLine
import com.innova.drive.core.navigation.GuidanceColors
import com.innova.drive.core.navigation.RouteProgressBar
import com.innova.drive.core.navigation.SpeedReadout
import com.innova.drive.core.navigation.SignpostRow
import com.innova.drive.core.navigation.ManeuverGlyph
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.state.CarNavPhase
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.MediaTab
import com.innova.drive.ui.car.state.NavScreenState
import com.innova.drive.ui.car.state.StopPicker
import com.innova.drive.core.navigation.rememberVoiceSearch
import com.innova.drive.core.navigation.VoiceSearch
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.NavMapTheme
import java.time.Duration
import java.time.ZoneId

/**
 * Map renderer of the car navigation screen. The real GL map (MapLibre + TomTom) by default; the route sketch where GL
 * cannot run (Robolectric screenshots) — tests may provide their own.
 */
internal val LocalCarMap = staticCompositionLocalOf<@Composable (MapModel, Modifier) -> Unit> {
    { model, modifier ->
        // Callers resolve day/night (Ayarlar › Navigasyon › Harita); the VirtualDisplay needs the TextureView map.
        val m = model
        if (Build.FINGERPRINT == "robolectric") RouteSketch(m, modifier) else InnovaMap(
            m, onLongPress = {}, modifier = modifier, textureMode = true,
            carSurfaceGestures = true, capturesScroll = m.follow || m.routes.isNotEmpty(),
        )
    }
}

/**
 * Car navigation (TomTom): pick (search / favourites / recents) → route preview with alternatives → guidance.
 * Guidance layout: map beside a panel with the maneuver, ETA and the media controls ("navi one side, media the other");
 * narrow frames (Android Auto split screen, 800×480) stack the panel over the map instead.
 */
@Composable
internal fun NavScreen(holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    val state = holders.navigation
    val active by state.active.collectAsState()
    val phase by state.phase.collectAsState()
    val key by state.keyConfigured.collectAsState()
    val picker by state.stopPicker.collectAsState()
    val s = active
    val pk = picker
    when {
        pk != null -> StopPickerView(pk, state)
        s != null -> ActiveGuidance(s, state, holders, playback, nav)
        key == false -> NavMessage(stringResource(R.string.car_navi_key_title), stringResource(R.string.car_navi_key_body), onRetry = state::refresh)
        else -> when (val p = phase) {
            CarNavPhase.Pick -> PickDestination(state, holders)
            is CarNavPhase.Planning -> NavMessage(p.destination.name, stringResource(R.string.car_navi_planning), loading = true)
            is CarNavPhase.Preview -> RoutePreview(p, state)
            is CarNavPhase.Failed -> NavMessage(
                stringResource(navErrorText(p.error)),
                p.destination?.name,
                onRetry = { p.destination?.let(state::planTo) ?: state.back() },
                onBack = state::back,
            )
        }
    }
}

private fun navErrorText(e: AppError): Int = when (e) {
    is AppError.MissingApiKey -> R.string.car_navi_key_title
    is AppError.InvalidApiKey -> R.string.car_navi_key_invalid
    AppError.NoData -> R.string.car_navi_no_route
    is AppError.RateLimited -> R.string.car_navi_quota
    AppError.NoNetwork, AppError.Timeout -> R.string.car_navi_network
    AppError.LocationUnavailable, is AppError.PermissionDenied -> R.string.car_navi_location
    else -> R.string.car_navi_failed
}

@Composable
private fun NavMessage(title: String, body: String?, loading: Boolean = false, onRetry: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().padding(ScreenPadding).testTag("navi_message"), verticalArrangement = Arrangement.Center) {
        Text(title, style = InnovaTheme.typography.title, color = InnovaTheme.colors.textPrimary, maxLines = 2)
        body?.let { Text(it, style = InnovaTheme.typography.body, color = InnovaTheme.colors.textSecondary, maxLines = 3) }
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        if (loading) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.width(240.dp), color = InnovaTheme.colors.primary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
            onRetry?.let { PrimaryButton(stringResource(R.string.car_navi_retry), it, Modifier.testTag("navi_retry")) }
            onBack?.let { SecondaryButton(stringResource(R.string.car_navi_back), it) }
        }
    }
}

// ---------------- Pick ----------------

@Composable
private fun PickDestination(state: NavScreenState, holders: CarStateHolders) {
    val search by state.searchState.collectAsState()
    val favorites by state.favorites.collectAsState()
    val recents by state.recents.collectAsState()
    val saved by state.savedPlaces.collectAsState()
    val here by state.here.collectAsState()
    val safety by holders.deps.safety.state.collectAsState()
    // Typing only while the car is not moving (driver distraction); favourites and recents always work.
    val canType = !(safety.carConnected && safety.motion == MotionState.MOVING) || LocalDisplayTarget.current != com.innova.drive.core.model.DisplayTarget.CAR_SCREEN
    var typing by rememberSaveable { mutableStateOf(false) }
    val homeName = stringResource(R.string.car_navi_home)
    val workName = stringResource(R.string.car_navi_work)
    val layout = LocalCarLayout.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp && !layout.portraitish
        val shortFrame = maxHeight < 420.dp
        Row(Modifier.fillMaxSize().padding(ScreenPadding), horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
            Column(Modifier.weight(if (wide) 0.48f else 1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CarSearchField(
                        value = search.query,
                        hint = stringResource(R.string.car_navi_search_hint),
                        onClick = { if (canType) typing = true },
                        enabled = canType,
                        disabledHint = stringResource(R.string.car_navi_search_locked),
                        active = typing,
                        onClear = state::clearSearch,
                        modifier = Modifier.weight(1f).testTag("navi_search"),
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    VoiceSearchButton(state)
                }
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    val results = search.results
                    when {
                        search.loading -> item { BlockLine(stringResource(R.string.car_navi_searching)) }
                        search.error != null -> item { BlockLine(stringResource(navErrorText(search.error!!))) }
                        results != null && results.isEmpty() -> item { BlockLine(stringResource(R.string.car_navi_no_results)) }
                        results != null -> items(results, key = { "r" + it.id }) { r ->
                            ListRow(
                                title = r.name,
                                subtitle = r.address,
                                trailingValue = r.distanceMeters?.let { distanceText(it) },
                                leading = { Icon(if (r.isPoi) InnovaIcons.Places else InnovaIcons.Navigate, null, tint = InnovaTheme.colors.textSecondary) },
                                onClick = { state.planTo(Destination(r.name, r.location, r.address)) },
                                modifier = Modifier.testTag("navi_result_${r.id}"),
                            )
                        }
                        else -> {
                            favorites.firstOrNull { it.kind == FavoriteKind.HOME }?.let { f ->
                                item(key = "home") {
                                    ListRow(homeName, subtitle = f.address, leading = { Icon(InnovaIcons.Home, null, tint = InnovaTheme.colors.textSecondary) }, onClick = { state.planTo(Destination(homeName, f.location, f.address)) }, modifier = Modifier.testTag("navi_home"))
                                }
                            }
                            favorites.firstOrNull { it.kind == FavoriteKind.WORK }?.let { f ->
                                item(key = "work") {
                                    ListRow(workName, subtitle = f.address, leading = { Icon(InnovaIcons.Work, null, tint = InnovaTheme.colors.textSecondary) }, onClick = { state.planTo(Destination(workName, f.location, f.address)) }, modifier = Modifier.testTag("navi_work"))
                                }
                            }
                            if (saved.isNotEmpty()) item(key = "saved_label") { GroupLabel(stringResource(R.string.car_navi_saved)) }
                            items(saved, key = { "saved" + it.id }) { p ->
                                ListRow(p.name, subtitle = p.address, leading = { Icon(InnovaIcons.Bookmarked, null, tint = InnovaTheme.colors.textSecondary) }, onClick = { state.planTo(Destination(p.name, p.location, p.address)) }, modifier = Modifier.testTag("navi_saved_${p.id}"))
                            }
                            if (recents.isNotEmpty()) item(key = "recents_label") { GroupLabel(stringResource(R.string.car_navi_recents)) }
                            items(recents, key = { "rec" + it.location.latitude + it.location.longitude }) { d ->
                                ListRow(d.name, subtitle = d.address, leading = { Icon(InnovaIcons.History, null, tint = InnovaTheme.colors.textSecondary) }, onClick = { state.planTo(d) })
                            }
                            if (favorites.isEmpty() && recents.isEmpty() && saved.isEmpty()) item { BlockLine(stringResource(R.string.car_navi_empty)) }
                        }
                    }
                }
            }
            if (wide) {
                Box(Modifier.weight(0.52f).fillMaxHeight().clip(RoundedCornerShape(InnovaTheme.shapes.small))) {
                    LocalCarMap.current(state.look(MapModel(here, null, insets = MapInsets.PANEL_BESIDE)), Modifier.fillMaxSize())
                }
            }
        }
        if (typing && canType) {
            Box(Modifier.fillMaxSize().background(InnovaTheme.colors.background).padding(ScreenPadding), contentAlignment = Alignment.BottomCenter) {
                Column {
                    CarSearchField(value = search.query, hint = stringResource(R.string.car_navi_search_hint), onClick = {}, active = true, onClear = state::clearSearch)
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    CarKeyboard(
                        onText = { state.setQuery(search.query + it) },
                        onBackspace = { state.setQuery(search.query.dropLast(1)) },
                        onSubmit = {
                            typing = false
                            state.runSearch()
                        },
                        onHide = { typing = false },
                        submitLabel = stringResource(R.string.car_navi_search_go),
                        keyHeight = if (shortFrame) 44.dp else InnovaTheme.sizes.minTouch,
                    )
                }
            }
        }
    }
}

// ---------------- Preview ----------------

/** Map colours/buildings from Ayarlar › Navigasyon (AUTO follows the head unit's night mode). */
@Composable
private fun NavScreenState.look(model: MapModel): MapModel {
    val st by settings.collectAsState()
    val dark = when (st.navMapTheme) {
        NavMapTheme.DARK -> true
        NavMapTheme.LIGHT -> false
        NavMapTheme.AUTO -> InnovaTheme.colors.isDark
    }
    return model.copy(dark = dark, buildings3d = st.navBuildings3d)
}

/** Microphone next to the search field: Turkish speech → search. Works while moving (no typing needed). */
@Composable
private fun VoiceSearchButton(state: NavScreenState, modifier: Modifier = Modifier) {
    val voice = rememberVoiceSearch()
    val toast = LocalCarToast.current
    val permissionText = stringResource(R.string.car_navi_voice_permission)
    val unavailableText = stringResource(R.string.car_navi_voice_unavailable)
    val retryText = stringResource(R.string.car_navi_voice_retry)
    androidx.compose.runtime.LaunchedEffect(voice.state) {
        when (voice.state) {
            VoiceSearch.State.NO_PERMISSION -> { toast(permissionText); voice.dismiss() }
            VoiceSearch.State.UNAVAILABLE -> { toast(unavailableText); voice.dismiss() }
            VoiceSearch.State.NOT_UNDERSTOOD, VoiceSearch.State.FAILED -> { toast(retryText); voice.dismiss() }
            else -> Unit
        }
    }
    val listening = voice.state == VoiceSearch.State.LISTENING
    InnovaIconButton(
        InnovaIcons.Mic,
        stringResource(R.string.car_navi_voice),
        onClick = { if (listening) voice.cancel() else voice.start { state.searchFor(it) } },
        selected = listening,
        tint = if (listening) InnovaTheme.colors.primary else InnovaTheme.colors.textPrimary,
        modifier = modifier.testTag("navi_voice"),
    )
}

private val StopCategories = listOf(
    PlaceCategory.FUEL, PlaceCategory.PARKING, PlaceCategory.CAFE, PlaceCategory.RESTAURANT,
    PlaceCategory.EV_CHARGING, PlaceCategory.PHARMACY, PlaceCategory.REST_AREA, PlaceCategory.SUPERMARKET,
)

/** "Durak ekle": categories, then the places near the route ahead; one tap adds the stop. */
@Composable
private fun StopPickerView(p: StopPicker, state: NavScreenState) {
    Column(Modifier.fillMaxSize().padding(ScreenPadding).testTag("navi_stop_picker")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InnovaIconButton(InnovaIcons.Back, stringResource(R.string.car_navi_back), onClick = { if (p.category != null) state.stopCategoryBack() else state.closeStopPicker() })
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(
                p.category?.let { placeCategoryLabel(it) } ?: stringResource(R.string.car_navi_stop_title),
                style = InnovaTheme.typography.title,
                color = InnovaTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        val cat = p.category
        if (cat == null) {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(200.dp),
                horizontalArrangement = Arrangement.spacedBy(GroupGap),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(StopCategories.size) { i ->
                    val c = StopCategories[i]
                    com.innova.drive.core.design.components.Tile(
                        placeCategoryIcon(c), placeCategoryLabel(c), onClick = { state.stopCategory(c) }, compact = true,
                        modifier = Modifier.testTag("navi_stop_cat_${c.name}"),
                    )
                }
            }
        } else {
            val list = p.places
            LazyColumn(Modifier.fillMaxSize()) {
                when {
                    p.loading -> item { BlockLine(stringResource(R.string.car_navi_searching)) }
                    list.isNullOrEmpty() && p.error != null -> item { BlockLine(stringResource(navErrorText(p.error))) }
                    list.isNullOrEmpty() -> item { BlockLine(stringResource(R.string.car_navi_no_places)) }
                    else -> items(list, key = { it.id }) { place ->
                        ListRow(
                            title = place.name,
                            subtitle = place.address,
                            trailingValue = distanceText(place.distanceMeters),
                            leading = { Icon(placeCategoryIcon(place.category), null, tint = InnovaTheme.colors.textSecondary) },
                            onClick = { state.addStop(Destination(place.name, place.location, place.address)) },
                            modifier = Modifier.testTag("navi_stop_place_${place.id}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutePreview(p: CarNavPhase.Preview, state: NavScreenState) {
    val here by state.here.collectAsState()
    val zone = remember { ZoneId.systemDefault() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        val model = state.look(MapModel(here, null, p.plan.routes, p.selected, p.destination.location, insets = MapInsets.PANEL_BESIDE, stops = p.stops.map { it.location }))
        val panel: @Composable (Modifier) -> Unit = { m ->
            Column(m.glassPanel().padding(InnovaTheme.spacing.l), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                Text(p.destination.name, style = InnovaTheme.typography.title, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                p.plan.routes.forEachIndexed { i, r -> RouteRow(i, r, i == p.selected) { state.selectRoute(i) } }
                val r = p.route
                val facts = buildList {
                    r.arrival?.let { add(stringResource(R.string.car_navi_arrival, formatClock(it, zone))) }
                    if (r.trafficDelay.seconds >= 60) add(stringResource(R.string.car_navi_delay, durationText(r.trafficDelay)))
                    if (r.tolls.isNotEmpty()) add(stringResource(R.string.car_navi_toll))
                }
                if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, maxLines = 2)
                p.stops.forEachIndexed { i, st ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("navi_stop_$i")) {
                        Icon(InnovaIcons.AddStop, null, tint = MapPalette.trafficSlow, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(st.name, style = InnovaTheme.typography.body, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        InnovaIconButton(InnovaIcons.Close, stringResource(R.string.car_navi_remove_stop), { state.removeStop(i) })
                    }
                }
                Spacer(Modifier.weight(1f, fill = false))
                Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                    PrimaryButton(stringResource(R.string.car_navi_start), state::start, Modifier.weight(1f).testTag("navi_start"), icon = InnovaIcons.Navigate)
                    InnovaIconButton(InnovaIcons.AddStop, stringResource(R.string.car_navi_add_stop), state::openStopPicker, modifier = Modifier.testTag("navi_add_stop"))
                    SecondaryButton(stringResource(R.string.car_navi_back), state::back)
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize().padding(ScreenPadding), horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                Box(Modifier.weight(0.58f).fillMaxHeight().clip(RoundedCornerShape(InnovaTheme.shapes.small))) { LocalCarMap.current(model, Modifier.fillMaxSize()) }
                panel(Modifier.weight(0.42f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize().padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                Box(Modifier.weight(0.4f).fillMaxWidth().clip(RoundedCornerShape(InnovaTheme.shapes.small))) { LocalCarMap.current(model, Modifier.fillMaxSize()) }
                panel(Modifier.weight(0.6f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun RouteRow(index: Int, r: Route, selected: Boolean, onClick: () -> Unit) {
    val dev = r.deviationSeconds
    ListRow(
        title = durationText(r.travelTime),
        subtitle = distanceText(r.lengthMeters),
        trailingValue = if (index == 0 || dev == null || dev <= 0) stringResource(R.string.car_navi_fastest) else "+" + durationText(Duration.ofSeconds(dev.toLong())),
        selected = selected,
        onClick = onClick,
        modifier = Modifier.testTag("navi_route_$index"),
    )
}

// ---------------- Guidance ----------------

@Composable
private fun ActiveGuidance(s: NavSession, state: NavScreenState, holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    val p = s.progress
    val model = state.look(
        MapModel(
            s.position, s.headingDegrees, listOf(s.route), 0, s.destination.location,
            follow = !s.arrived, insets = MapInsets.PANEL_BESIDE,
            progressMeters = p?.alongMeters, nextManeuver = p?.next, distanceToNextMeters = p?.distanceToNextMeters, speedKmh = s.speedKmh,
            stops = s.stops.map { it.location },
        ),
    )
    val openMedia = { nav.open(CarSection.MEDIA) }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("navi_active")) {
        // Side by side when the frame is wide enough for a usable map and a panel; otherwise stacked (split screen).
        val sideBySide = maxWidth >= 640.dp && maxWidth / maxHeight >= 1.3f
        val tallPanel = maxHeight >= 480.dp
        val roomForMedia = maxHeight >= 300.dp
        val speedSize = if (tallPanel) 64.dp else 52.dp
        if (sideBySide) {
            Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(0.6f).fillMaxHeight().clip(RoundedCornerShape(InnovaTheme.shapes.small))) {
                    LocalCarMap.current(model, Modifier.fillMaxSize())
                    SpeedCluster(s, Modifier.align(Alignment.BottomStart).padding(12.dp), speedSize)
                }
                Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManeuverCard(s, Modifier.fillMaxWidth(), large = tallPanel)
                    EtaRow(s, state, Modifier.fillMaxWidth())
                    Spacer(Modifier.weight(1f))
                    MediaBar(playback, holders.externalMedia, onOpen = openMedia, height = if (tallPanel) 84.dp else 64.dp)
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                LocalCarMap.current(model.copy(insets = MapInsets(0.08f, 0.3f, 0.08f, 0.3f)), Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(8.dp)) {
                    ManeuverCard(s, Modifier.fillMaxWidth(), compact = true)
                    SpeedCluster(s, Modifier.padding(top = 6.dp), 44.dp)
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EtaRow(s, state, Modifier.fillMaxWidth())
                    if (roomForMedia) MediaBar(playback, holders.externalMedia, onOpen = openMedia, height = 56.dp)
                }
            }
        }
    }
}

/** Route speed limit sign next to the current GPS speed (red when above the limit). */
@Composable
private fun SpeedCluster(s: NavSession, modifier: Modifier, size: androidx.compose.ui.unit.Dp) {
    val limit = s.progress?.speedLimitKmh
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        limit?.let { SpeedLimitSign(it, size = size) }
        SpeedReadout(s.speedKmh, limit, size = size)
    }
}

private val GuidancePanel = GuidanceColors.panel

@Composable
private fun ManeuverCard(s: NavSession, modifier: Modifier, compact: Boolean = false, large: Boolean = false) {
    val p = s.progress
    val next = p?.next
    val glyph = when {
        compact -> 44.dp
        large -> 84.dp
        else -> 64.dp
    }
    Column(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(GuidancePanel)
            .border(1.dp, GuidanceColors.panelStroke, RoundedCornerShape(InnovaTheme.shapes.small))
            .testTag("navi_maneuver"),
    ) {
        Row(Modifier.padding(if (compact) 10.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            ManeuverGlyph(next, Modifier.size(glyph))
            Spacer(Modifier.width(if (compact) 10.dp else 14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when {
                    s.arrived -> Text(stringResource(R.string.car_navi_arrived), style = InnovaTheme.typography.title, color = Color.White)
                    s.rerouting -> Text(stringResource(R.string.car_navi_rerouting), style = InnovaTheme.typography.title, color = Color.White)
                    else -> {
                        p?.distanceToNextMeters?.let {
                            FitLine(distanceText(it), InnovaTheme.typography.numericLarge.copy(fontWeight = FontWeight.SemiBold), Color.White)
                        }
                        val road = next?.streetName ?: next?.message ?: s.route.instructions.firstOrNull()?.message ?: s.destination.name
                        Text(
                            road,
                            style = (if (compact) InnovaTheme.typography.body else InnovaTheme.typography.title).copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!compact && next?.streetName != null && next.message != null) {
                            Text(next.message!!, style = InnovaTheme.typography.bodySmall, color = GuidanceColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        SignpostRow(next?.signpost, next?.roadNumber, Modifier.padding(top = 4.dp), textSize = if (compact) 12 else 14)
                    }
                }
            }
        }
        val then = p?.then
        if (!compact && !s.arrived && then != null && next != null) {
            val gap = then.routeOffsetMeters - next.routeOffsetMeters
            Row(
                Modifier.fillMaxWidth().background(Color(0x14FFFFFF)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.car_navi_then_short), style = InnovaTheme.typography.bodySmall, color = GuidanceColors.textSecondary, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Icon(maneuverIcon(then.maneuver), null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (gap in 0.0..2_000.0) distanceText(gap) else (then.streetName ?: then.message ?: ""),
                    style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EtaRow(s: NavSession, state: NavScreenState, modifier: Modifier) {
    val zone = remember { ZoneId.systemDefault() }
    val p = s.progress
    Column(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(GuidancePanel)
            .border(1.dp, GuidanceColors.panelStroke, RoundedCornerShape(InnovaTheme.shapes.small))
            .testTag("navi_eta"),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val arrival = p?.arrival ?: s.route.arrival
                FitLine(arrival?.let { formatClock(it, zone) } ?: "—", InnovaTheme.typography.title.copy(fontWeight = FontWeight.SemiBold), Color.White)
                FitLine(
                    durationText(p?.remaining ?: s.route.travelTime) + " · " + distanceText(p?.remainingMeters ?: s.route.lengthMeters),
                    InnovaTheme.typography.bodySmall,
                    GuidanceColors.textSecondary,
                )
                s.stops.firstOrNull()?.let { st ->
                    Text(stringResource(R.string.car_navi_stop_line, st.name), style = InnovaTheme.typography.bodySmall, color = MapPalette.trafficSlow, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("navi_next_stop"))
                }
            }
            InnovaIconButton(InnovaIcons.AddStop, stringResource(R.string.car_navi_add_stop), state::openStopPicker, modifier = Modifier.testTag("navi_add_stop"))
            InnovaIconButton(
                if (s.muted) InnovaIcons.VolumeOff else InnovaIcons.VolumeOn,
                stringResource(if (s.muted) R.string.car_navi_unmute else R.string.car_navi_mute),
                state::toggleMute,
                modifier = Modifier.testTag("navi_mute"),
            )
            InnovaIconButton(InnovaIcons.Close, stringResource(R.string.car_navi_stop), state::stop, modifier = Modifier.testTag("navi_stop"))
        }
        val len = s.route.lengthMeters
        RouteProgressBar({ ((p?.alongMeters ?: 0.0) / len.coerceAtLeast(1.0)).toFloat() }, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp))
    }
}

/** Small "next turn" chip for other screens while guiding; tap returns to the map. */
@Composable
internal fun NavChip(s: NavSession, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = s.progress
    Row(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(GuidancePanel)
            .border(1.dp, MapPalette.route.copy(alpha = 0.6f), RoundedCornerShape(InnovaTheme.shapes.small))
            .innovaClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("navi_chip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(maneuverIcon(p?.next?.maneuver), null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(6.dp))
        Text(p?.distanceToNextMeters?.let { distanceText(it) } ?: s.destination.name, style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
    }
}
