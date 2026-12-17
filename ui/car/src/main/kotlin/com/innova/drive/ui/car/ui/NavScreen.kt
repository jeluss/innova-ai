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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.innova.drive.core.navigation.AverageSpeedChip
import com.innova.drive.core.navigation.CameraBadge
import com.innova.drive.core.navigation.DeadReckoningPill
import com.innova.drive.core.navigation.ConnectionPill
import com.innova.drive.core.navigation.guidanceConnection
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
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.innova.drive.core.navigation.JunctionDiagram
import com.innova.drive.core.navigation.Junctions
import com.innova.drive.core.navigation.RouteMetrics
import com.innova.drive.core.navigation.RouteTrafficBar
import com.innova.drive.core.navigation.SpokenPhrases
import com.innova.drive.core.navigation.hasTraffic
import com.innova.drive.core.navigation.isMotorwayManeuver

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
            carSurfaceGestures = true, capturesScroll = m.follow || m.routes.isNotEmpty(), recenterAboveInsets = true,
        )
    }
}

/**
 * Passive map of Home's guidance pane: same renderer, but it never takes Android Auto's drags / pinches (the pane is one
 * "open the map" target) and draws at most 30 fps.
 */
internal val LocalCarPreviewMap = staticCompositionLocalOf<@Composable (MapModel, Modifier) -> Unit> {
    { model, modifier ->
        if (Build.FINGERPRINT == "robolectric") RouteSketch(model, modifier) else InnovaMap(
            model, onLongPress = {}, modifier = modifier, textureMode = true, maxFps = 30, carSurfaceGestures = false,
        )
    }
}

/**
 * Car navigation (TomTom): pick (search / favourites / recents) → route preview with alternatives → guidance.
 * Map-first, like Android Auto's split view: the map fills the content area and everything else floats over it
 * ([navOverlay]): maneuver card top-start, ETA strip bottom, a small media card in the bottom-end corner. Narrow
 * windows (split screen, portrait) stack the cards along the top and bottom edges instead.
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
    when (val p = navScreenContent(pk != null, s != null, key, phase)) {
        NavContent.StopPicker -> StopPickerView(requireNotNull(pk) { "stop picker shown without state" }, state)
        NavContent.Guidance -> ActiveGuidance(requireNotNull(s) { "guidance shown without a session" }, state, holders, playback, nav)
        NavContent.MissingKey -> NavMessage(stringResource(R.string.car_navi_key_title), stringResource(R.string.car_navi_key_body), onRetry = state::refresh)
        is NavContent.Phase -> when (val ph = p.phase) {
            CarNavPhase.Pick -> PickDestination(state, holders, playback, nav)
            is CarNavPhase.Planning -> NavMessage(ph.destination.name, stringResource(R.string.car_navi_planning), loading = true)
            is CarNavPhase.Preview -> RoutePreview(ph, state, holders, playback, nav)
            is CarNavPhase.Failed -> NavMessage(
                stringResource(navErrorText(ph.error)),
                ph.destination?.name,
                onRetry = { ph.destination?.let(state::planTo) ?: state.back() },
                onBack = state::back,
            )
        }
    }
}

/** What the navigation screen shows. */
internal sealed interface NavContent {
    data object StopPicker : NavContent
    data object Guidance : NavContent
    data object MissingKey : NavContent
    data class Phase(val phase: CarNavPhase) : NavContent
}

/**
 * Stop picker first; then a route being planned / previewed / failed — also while guiding: "Yol tarifi" from another
 * screen during guidance plans a new route, and before, that preview stayed hidden behind the running guidance (it
 * popped up only after the guidance ended). Back from it returns to the guidance; "Başlat" replaces the guidance.
 * Then guidance, then the missing-key state, then the picker. Pure.
 */
internal fun navScreenContent(stopPicker: Boolean, guiding: Boolean, keyConfigured: Boolean?, phase: CarNavPhase): NavContent = when {
    stopPicker -> NavContent.StopPicker
    phase != CarNavPhase.Pick && (guiding || keyConfigured != false) -> NavContent.Phase(phase)
    guiding -> NavContent.Guidance
    keyConfigured == false -> NavContent.MissingKey
    else -> NavContent.Phase(phase)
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
private fun PickDestination(state: NavScreenState, holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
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
    val topEnd = LocalTopEndBox.current
    val hasMedia = rememberHasAnyMedia(playback, holders.externalMedia)
    val mediaHeight = mediaCardTouch() + 8.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ov = navOverlay(maxWidth, maxHeight, topEnd, InnovaTheme.sizes.compact, mediaHeight, hasMedia)
        val withMap = ov.wide && maxWidth >= 640.dp && !layout.portraitish
        val list: @Composable (Modifier, Modifier) -> Unit = { m, searchRow ->
            Column(m) {
                Row(searchRow, verticalAlignment = Alignment.CenterVertically) {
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
                val defaultItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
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
                    // One row per place: the same spot twice would also crash the list (duplicate keys).
                    val recentRows = recents.distinctBy { it.location }
                    if (recentRows.isNotEmpty()) item(key = "recents_label") { GroupLabel(stringResource(R.string.car_navi_recents)) }
                    items(recentRows, key = { "rec" + it.location.latitude + "," + it.location.longitude }) { d ->
                        ListRow(d.name, subtitle = d.address, leading = { Icon(InnovaIcons.History, null, tint = InnovaTheme.colors.textSecondary) }, onClick = { state.planTo(d) })
                    }
                    if (favorites.isEmpty() && recents.isEmpty() && saved.isEmpty()) item(key = "empty") { BlockLine(stringResource(R.string.car_navi_empty)) }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("navi_pick_list"), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    val results = search.results
                    when {
                        search.loading -> item(key = "searching") { BlockLine(stringResource(R.string.car_navi_searching)) }
                        search.error != null -> {
                            item(key = "search_error") { BlockLine(stringResource(searchErrorText(search.error!!))) }
                            // Offline: home, work, saved and recent places still work (routes need the connection back).
                            if (search.error == AppError.NoNetwork || search.error == AppError.Timeout) defaultItems()
                        }
                        results != null && results.isEmpty() -> item(key = "no_results") { BlockLine(stringResource(R.string.car_navi_no_results)) }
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
                        else -> defaultItems()
                    }
                }
            }
        }
        if (withMap) {
            val w = maxWidth.value
            val model = state.look(MapModel(here, null, insets = MapInsets((ov.panelWidth + ov.margin * 2).value / w, 0.1f, 0.06f, 0.1f)))
            LocalCarMap.current(model, Modifier.fillMaxSize())
            list(
                Modifier
                    .padding(start = ov.margin, top = ov.cardTop, bottom = ov.margin)
                    .width(ov.panelWidth)
                    .fillMaxHeight()
                    .mapPanel()
                    .padding(InnovaTheme.spacing.m)
                    .testTag("navi_pick_panel"),
                Modifier,
            )
            if (ov.mediaBesidePanel(maxWidth)) {
                NavMediaCard(playback, holders.externalMedia, onOpen = openMediaAction(playback, nav), modifier = Modifier.align(Alignment.BottomEnd).padding(ov.margin).width(ov.mediaWidth))
            }
        } else {
            // Narrow / split windows: the list is the screen; the search row ends before the host's top-end box.
            list(Modifier.fillMaxSize().padding(ScreenPadding), Modifier.padding(end = if (topEnd.height > 0.dp) topEnd.width else 0.dp))
        }
        if (typing && canType) {
            CarKeyboardOverlay(
                value = search.query,
                hint = stringResource(R.string.car_navi_search_hint),
                // Applied to the state's current query (not this composition's copy): quick taps are never lost.
                onText = state::appendQuery,
                onBackspace = state::deleteLast,
                onSubmit = {
                    // Too short to search: the keyboard stays open instead of closing on nothing.
                    if (state.runSearch()) typing = false
                },
                onHide = { typing = false },
                submitLabel = stringResource(R.string.car_navi_search_go),
                onClear = state::clearSearch,
            )
        }
    }
}

/** Search errors: the key / quota / network lines are shared with routing; anything else is "Arama yapılamadı". */
private fun searchErrorText(e: AppError): Int = when (e) {
    is AppError.MissingApiKey, is AppError.InvalidApiKey, is AppError.RateLimited, AppError.NoNetwork, AppError.Timeout,
    AppError.LocationUnavailable, is AppError.PermissionDenied -> navErrorText(e)
    else -> R.string.car_navi_search_failed
}

/** Media card tap: our own item → Now Playing; another app's session (Spotify & co.) → its tab. */
private fun openMediaAction(playback: CarPlayback, nav: CarNavState): () -> Unit = {
    if (playback.state.value.hasMedia) nav.openNowPlaying() else { nav.open(CarSection.MEDIA); nav.mediaTab = MediaTab.SPOTIFY }
}

/** Pick / preview panels over the map: theme background (legible in day and night), hairline edge, 16 dp corners. */
@Composable
private fun Modifier.mapPanel(): Modifier {
    val c = InnovaTheme.colors
    return this.clip(MapCardShape).background(c.background.copy(alpha = 0.95f), MapCardShape).border(1.dp, c.outline, MapCardShape)
}

// ---------------- Preview ----------------

/** Map colours/buildings from Ayarlar › Navigasyon (AUTO follows the head unit's night mode). */
@Composable
internal fun NavScreenState.look(model: MapModel): MapModel {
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
private fun RoutePreview(p: CarNavPhase.Preview, state: NavScreenState, holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    val here by state.here.collectAsState()
    val zone = remember { ZoneId.systemDefault() }
    val topEnd = LocalTopEndBox.current
    val hasMedia = rememberHasAnyMedia(playback, holders.externalMedia)
    val mediaHeight = mediaCardTouch() + 8.dp
    BoxWithConstraints(Modifier.fillMaxSize().testTag("navi_preview")) {
        val ov = navOverlay(maxWidth, maxHeight, topEnd, InnovaTheme.sizes.compact, mediaHeight, hasMedia)
        val panelHeight = maxHeight * 0.58f
        val model = state.look(
            MapModel(here, null, p.plan.routes, p.selected, p.destination.location, insets = ov.previewInsets(maxWidth, maxHeight, panelHeight), stops = p.stops.map { it.location }),
        )
        LocalCarMap.current(model, Modifier.fillMaxSize())
        val panelModifier = if (ov.wide) {
            Modifier.padding(start = ov.margin, top = ov.cardTop, bottom = ov.margin).width(ov.panelWidth).fillMaxHeight()
        } else {
            Modifier.align(Alignment.BottomCenter).padding(ov.margin).fillMaxWidth().height(panelHeight)
        }
        Column(panelModifier.mapPanel().padding(InnovaTheme.spacing.m).testTag("navi_preview_panel"), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
            Text(p.destination.name, style = InnovaTheme.typography.title, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Routes, facts and stops scroll; the actions stay pinned at the bottom of the panel.
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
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
            }
            Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(stringResource(R.string.car_navi_start), state::start, Modifier.weight(1f).testTag("navi_start"), icon = InnovaIcons.Navigate)
                InnovaIconButton(InnovaIcons.AddStop, stringResource(R.string.car_navi_add_stop), state::openStopPicker, modifier = Modifier.testTag("navi_add_stop"))
                InnovaIconButton(InnovaIcons.Close, stringResource(R.string.car_navi_back), state::back, modifier = Modifier.testTag("navi_preview_back"))
            }
        }
        if (ov.mediaBesidePanel(maxWidth)) {
            NavMediaCard(playback, holders.externalMedia, onOpen = openMediaAction(playback, nav), modifier = Modifier.align(Alignment.BottomEnd).padding(ov.margin).width(ov.mediaWidth))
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
    val topEnd = LocalTopEndBox.current
    val hasMedia = rememberHasAnyMedia(playback, holders.externalMedia)
    val mediaHeight = mediaCardTouch() + 8.dp
    // The corner media card folds to artwork + play / pause: by the user's choice, else when the host draws its own
    // dock along an edge (Android Auto's media controls live there, the full card would only repeat them).
    val foldedChoice by state.mediaCardFolded.collectAsState()
    val folded = foldedChoice ?: LocalHostDock.current
    BoxWithConstraints(Modifier.fillMaxSize().testTag("navi_active")) {
        val ov = navOverlay(maxWidth, maxHeight, topEnd, InnovaTheme.sizes.compact, mediaHeight, hasMedia, mediaFolded = folded)
        val compactCard = !ov.wide || maxHeight < 420.dp
        // Junction diagram in its own band where the frame has the height for it.
        val bigDiagram = (ov.wide && !compactCard && maxHeight >= 560.dp) || (!ov.wide && maxHeight >= 700.dp)
        val large = ov.wide && maxHeight >= 480.dp && ov.cardWidth >= 360.dp
        val speedSize = when {
            large -> 64.dp
            ov.wide -> 52.dp
            else -> 44.dp
        }
        // Camera badge / average-speed chip beside the speed signs, or on a row of its own where the width is short.
        val extraWidth = when {
            s.averageSpeed != null -> speedSize + 120.dp
            s.camera != null -> maxOf(speedSize * 2, 110.dp)
            else -> 0.dp
        }
        val signsWidth = speedSize * 2 + 8.dp
        val clusterWidth = signsWidth + if (extraWidth > 0.dp) extraWidth + 8.dp else 0.dp
        // Short wide frames: the speed signs sit beside the maneuver card (top row) so the start column stays clear of
        // the ETA strip; everywhere else they hang below the card.
        val roomBeside = maxWidth - topEnd.width - ov.margin * 3 - ov.cardWidth
        val speedBeside = ov.wide && maxHeight < 480.dp && roomBeside >= signsWidth
        val stacked = extraWidth > 0.dp && clusterWidth > (if (speedBeside) roomBeside else ov.cardWidth)
        // Estimated card heights for the camera's free area (the camera only needs them roughly).
        val diagramShown = bigDiagram && Junctions.showDiagram(p?.next, p?.distanceToNextMeters, s.speedKmh)
        val cardHeight = (if (compactCard) 84.dp else if (large) 168.dp else 136.dp) + speedSize + 8.dp + (if (diagramShown) 126.dp else 0.dp) +
            (if (stacked && !speedBeside) speedSize + 8.dp else 0.dp)
        val etaHeight = if (InnovaTheme.sizes.compact) 72.dp else 88.dp
        val model = state.look(
            MapModel(
                s.position, s.headingDegrees, listOf(s.route), 0, s.destination.location,
                follow = !s.arrived, insets = ov.guidanceInsets(maxWidth, maxHeight, cardHeight, etaHeight),
                progressMeters = p?.alongMeters, nextManeuver = p?.next, distanceToNextMeters = p?.distanceToNextMeters, speedKmh = s.speedKmh,
                stops = s.stops.map { it.location },
            ),
        )
        LocalCarMap.current(model, Modifier.fillMaxSize())
        val connection = guidanceConnection(s)
        if ((s.deadReckoning && !s.arrived) || connection != null) {
            // Tunnel mode / offline: small pills just above the bottom cards, centred in the free map area (near the car).
            Column(
                Modifier.fillMaxSize().padding(
                    start = maxWidth * model.insets.left.coerceIn(0f, 0.6f) + ov.margin,
                    end = ov.margin,
                    bottom = maxHeight * model.insets.bottom.coerceIn(0f, 0.6f) + 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                connection?.let { ConnectionPill(it) }
                if (s.deadReckoning && !s.arrived) DeadReckoningPill(s.inTunnel)
            }
        }
        if (speedBeside) {
            Row(Modifier.padding(start = ov.margin, top = ov.cardTop), horizontalArrangement = Arrangement.spacedBy(ov.margin)) {
                ManeuverCard(s, Modifier.width(ov.cardWidth), compact = compactCard, large = large, bigDiagram = bigDiagram)
                SpeedCluster(s, Modifier, speedSize, stacked)
            }
        } else {
            Column(Modifier.padding(start = ov.margin, top = ov.cardTop).width(ov.cardWidth)) {
                ManeuverCard(s, Modifier.fillMaxWidth(), compact = compactCard, large = large, bigDiagram = bigDiagram)
                SpeedCluster(s, Modifier.padding(top = 8.dp), speedSize, stacked)
            }
        }
        val traffic = remember(s.route) { hasTraffic(s.route) }
        val trafficCd = stringResource(R.string.car_navi_traffic_bar_cd)
        if (traffic && ov.wide) {
            // Right edge of the map, between the host's top-end box and the recenter button above the bottom cards.
            val top = (if (topEnd.height > 0.dp) topEnd.height else 0.dp) + ov.margin
            val recenterTop = maxHeight - (maxHeight * model.insets.bottom.coerceIn(0f, 0.6f) + 4.dp) - 12.dp - 56.dp
            val h = minOf(maxHeight * 0.4f, recenterTop - ov.margin - top)
            if (h >= 72.dp) {
                RouteTrafficBar(
                    s.route, { s.progress?.alongMeters ?: 0.0 }, vertical = true,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = top, end = ov.margin + 4.dp).width(10.dp).height(h),
                    contentDescription = trafficCd,
                )
            }
        }
        val openMedia = openMediaAction(playback, nav)
        if (ov.wide && !ov.mediaAboveEta) {
            EtaRow(s, state, Modifier.align(Alignment.BottomStart).padding(ov.margin).width(ov.etaWidth))
            if (ov.hasMedia) {
                NavMediaCard(playback, holders.externalMedia, onOpen = openMedia, modifier = Modifier.align(Alignment.BottomEnd).padding(ov.margin).width(ov.mediaWidth), folded = folded, onFold = state::setMediaCardFolded)
            }
        } else {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(ov.margin),
                verticalArrangement = Arrangement.spacedBy(ov.margin),
                horizontalAlignment = Alignment.End,
            ) {
                if (ov.hasMedia) NavMediaCard(playback, holders.externalMedia, onOpen = openMedia, modifier = Modifier.width(ov.mediaWidth), folded = folded, onFold = state::setMediaCardFolded)
                if (traffic && !ov.wide) {
                    RouteTrafficBar(
                        s.route, { s.progress?.alongMeters ?: 0.0 }, vertical = false,
                        modifier = Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 4.dp),
                        contentDescription = trafficCd,
                    )
                }
                EtaRow(s, state, if (ov.wide) Modifier.width(ov.etaWidth).align(Alignment.Start) else Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Route speed limit sign next to the current speed (red when above the limit), then the camera ahead (≤ 1 km) or, inside
 * an average-speed section, its chip — on the same row, or below the signs when [stacked].
 */
@Composable
private fun SpeedCluster(s: NavSession, modifier: Modifier, size: androidx.compose.ui.unit.Dp, stacked: Boolean = false) {
    val limit = s.progress?.speedLimitKmh
    val zone = s.averageSpeed
    val camera = s.camera
    val extra: (@Composable () -> Unit)? = when {
        s.arrived -> null
        zone != null -> { { AverageSpeedChip(zone, height = size, routeLimitKmh = limit) } }
        camera != null -> { { CameraBadge(camera, s.speedKmh, height = size) } }
        else -> null
    }
    val signs: @Composable () -> Unit = {
        limit?.let { SpeedLimitSign(it, size = size) }
        SpeedReadout(s.speedKmh, limit, size = size)
    }
    if (stacked && extra != null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { signs() }
            extra()
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            signs()
            extra?.invoke()
        }
    }
}

private val GuidancePanel = GuidanceColors.panel

/**
 * Top-start maneuver card: big junction glyph, distance to the maneuver, the road to take and what to do there; a
 * motorway / city signpost when TomTom has one (green on motorways). Close to the junction (≤ 300 m in town, ≤ 800 m on
 * fast roads) the glyph becomes a large junction diagram with a bar filling up to the junction; a maneuver following
 * right after it is shown as a "Sonra" row.
 */
@Composable
private fun ManeuverCard(s: NavSession, modifier: Modifier, compact: Boolean = false, large: Boolean = false, bigDiagram: Boolean = false) {
    val p = s.progress
    val next = p?.next
    val d = p?.distanceToNextMeters
    val junction = !s.arrived && !s.rerouting && Junctions.showDiagram(next, d, s.speedKmh)
    val glyph = when {
        compact -> if (junction) 60.dp else 44.dp
        large -> 84.dp
        junction -> 80.dp
        else -> 64.dp
    }
    val pad = if (compact) 10.dp else 14.dp
    Column(modifier.mapCard().testTag("navi_maneuver")) {
        // Roomy frames: the diagram gets its own band above the text, as wide as the card.
        if (junction && bigDiagram && next != null) {
            JunctionDiagram(next, Modifier.fillMaxWidth().height(if (large) 150.dp else 116.dp).padding(top = 10.dp))
        }
        Row(Modifier.padding(pad), verticalAlignment = Alignment.CenterVertically) {
            when {
                junction && next != null && !bigDiagram -> JunctionDiagram(next, Modifier.size(glyph))
                !(junction && bigDiagram) -> ManeuverGlyph(next, Modifier.size(glyph))
            }
            if (!(junction && bigDiagram)) Spacer(Modifier.width(pad))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when {
                    s.arrived -> Text(stringResource(R.string.car_navi_arrived), style = InnovaTheme.typography.title, color = Color.White)
                    s.rerouting -> Text(stringResource(R.string.car_navi_rerouting), style = InnovaTheme.typography.title, color = Color.White)
                    else -> {
                        d?.let { FitLine(navDistanceText(it), InnovaTheme.typography.numericLarge.copy(fontWeight = FontWeight.SemiBold), Color.White) }
                        // What to do, short (the signpost below carries exit number and direction).
                        val action = next?.let { SpokenPhrases.action(it.copy(signpost = null), withStreet = false) }?.replaceFirstChar { it.titlecase(TurkishLocale) }
                        val road = next?.streetName ?: action ?: s.destination.name
                        Text(
                            road,
                            style = (if (compact) InnovaTheme.typography.body else InnovaTheme.typography.title).copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!compact && action != null && action != road) {
                            Text(action, style = InnovaTheme.typography.bodySmall, color = GuidanceColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        SignpostRow(next?.signpost, next?.roadNumber, Modifier.padding(top = 4.dp), textSize = if (compact) 12 else 14, motorway = isMotorwayManeuver(next?.maneuver))
                    }
                }
            }
        }
        if (junction) {
            val fill = Junctions.closeness(d, s.speedKmh)
            RouteProgressBar({ fill }, Modifier.padding(start = pad, end = pad, bottom = pad).testTag("navi_junction_bar"))
        }
        val then = p?.then
        if (!s.arrived && then != null && next != null) {
            val metrics = remember(s.route) { RouteMetrics.of(s.route) }
            val gap = metrics.positionOf(then) - metrics.positionOf(next)
            if (Junctions.chained(then, gap, s.speedKmh)) {
                Row(
                    Modifier.fillMaxWidth().background(GuidanceColors.panelRaised).padding(horizontal = pad, vertical = if (compact) 4.dp else 8.dp).testTag("navi_then"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.car_navi_then_chip), style = InnovaTheme.typography.bodySmall, color = GuidanceColors.textSecondary, maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    Icon(maneuverIcon(then.maneuver), null, tint = Color.White, modifier = Modifier.size(if (compact) 20.dp else 24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        navDistanceText(gap),
                        style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Bottom ETA strip: arrival clock big, remaining time and distance beside it, the traffic delay still ahead when TomTom
 * reports one, the next stop; then add stop / mute / end. Before the first GPS fix (and right after a reroute) the
 * route's own totals are shown from now, never the planning-time arrival.
 */
@Composable
private fun EtaRow(s: NavSession, state: NavScreenState, modifier: Modifier) {
    val zone = LocalCarZone.current
    val now = carNow() ?: Instant.now()
    val p = s.progress
    val arrival = p?.arrival ?: now.plus(s.route.travelTime)
    val remainingMeters = p?.remainingMeters ?: s.route.lengthMeters
    val metrics = remember(s.route) { RouteMetrics.of(s.route) }
    val delayMin = (metrics.remainingDelaySeconds(p?.alongMeters ?: 0.0) / 60.0).roundToLong()
    val clock = formatClock(arrival, zone)
    val arrivalCd = stringResource(R.string.car_navi_arrival_cd, clock)
    Column(modifier.mapCard().testTag("navi_eta")) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    FitLine(
                        clock,
                        InnovaTheme.typography.title.copy(fontWeight = FontWeight.SemiBold, fontSize = InnovaTheme.typography.title.fontSize * 1.25f),
                        Color.White,
                        Modifier.weight(1f, fill = false).semantics { contentDescription = arrivalCd }.testTag("navi_arrival"),
                    )
                    if (delayMin >= 1) {
                        val delay = navMinutesText(delayMin)
                        val cd = stringResource(R.string.car_navi_traffic_delay_cd, delay)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.car_navi_traffic_delay, delay),
                            style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (delayMin >= 10) MapPalette.trafficQueue else MapPalette.trafficSlow,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 2.dp).semantics { contentDescription = cd }.testTag("navi_delay"),
                        )
                    }
                }
                FitLine(
                    navMinutesText(navRemainingMinutes(arrival, now, zone)) + " · " + navDistanceText(remainingMeters),
                    InnovaTheme.typography.bodySmall,
                    GuidanceColors.textSecondary,
                    Modifier.testTag("navi_remaining"),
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
            InnovaIconButton(InnovaIcons.Close, stringResource(R.string.car_navi_stop), state::stop, tint = InnovaTheme.colors.danger, modifier = Modifier.testTag("navi_stop"))
        }
        RouteProgressBar({ (((p?.alongMeters ?: 0.0) / metrics.pathLength.coerceAtLeast(1.0))).toFloat() }, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp))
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
        Text(p?.distanceToNextMeters?.let { navDistanceText(it) } ?: s.destination.name, style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
    }
}
