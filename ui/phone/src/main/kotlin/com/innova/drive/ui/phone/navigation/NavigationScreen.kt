@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.innova.drive.ui.phone.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.UiState
import com.innova.drive.core.navigation.InnovaMap
import com.innova.drive.core.navigation.MapModel
import com.innova.drive.core.navigation.MapPalette
import com.innova.drive.core.navigation.RouteSketch
import com.innova.drive.core.navigation.maneuverIcon
import com.innova.drive.core.navigation.RouteProgressBar
import com.innova.drive.core.navigation.GuidanceColors
import com.innova.drive.core.navigation.ConnectionPill
import com.innova.drive.core.navigation.SpeedReadout
import com.innova.drive.core.navigation.SignpostRow
import com.innova.drive.core.navigation.ManeuverGlyph
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.durationText
import com.innova.drive.ui.phone.common.formatMoney
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.common.priceText
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.PhoneCardShape
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.SecondaryButton
import java.time.Duration

/** Callbacks of the navigation screen (one object keeps the composable signature small). */
class NavActions(
    val onPick: (Destination) -> Unit = {},
    val onCategory: (PlaceCategory?) -> Unit = {},
    val onSelectRoute: (Int) -> Unit = {},
    val onStart: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onToggleMute: () -> Unit = {},
    val onStations: () -> Unit = {},
    val onBackToBrowse: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpenKeys: () -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onPickResult: (com.innova.drive.core.model.SearchResult) -> Unit = {},
    val onClose: () -> Unit = {},
    val onVoice: () -> Unit = {},
    val onAddStop: () -> Unit = {},
    val onStopCategory: (PlaceCategory) -> Unit = {},
    val onStopBack: () -> Unit = {},
    val onCloseStops: () -> Unit = {},
    val onPickStop: (Destination) -> Unit = {},
    val onRemoveStop: (Int) -> Unit = {},
    val onSaveDestination: (Destination) -> Unit = {},
)

@Composable
fun NavigationRoute(onBack: () -> Unit, onOpenKeys: () -> Unit, viewModel: NavigationViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pinName = stringResource(R.string.phone_nav_pin)
    // Phone voice search: the system speech dialog (no microphone permission needed by INNOVA itself).
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        if (!text.isNullOrEmpty()) viewModel.setQuery(text)
    }
    val voiceUnavailable = stringResource(R.string.phone_nav_voice_unavailable)
    NavigationScreen(
        state = state,
        actions = NavActions(
            onVoice = {
                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.phone_nav_where))
                runCatching { voice.launch(intent) }.onFailure { android.widget.Toast.makeText(context, voiceUnavailable, android.widget.Toast.LENGTH_SHORT).show() }
            },
            onAddStop = viewModel::openStopPicker,
            onStopCategory = viewModel::stopCategory,
            onStopBack = viewModel::stopCategoryBack,
            onCloseStops = viewModel::closeStopPicker,
            onPickStop = viewModel::addStop,
            onRemoveStop = viewModel::removeStop,
            onSaveDestination = viewModel::saveDestination,
            onPick = viewModel::navigateTo,
            onCategory = viewModel::showCategory,
            onSelectRoute = viewModel::selectRoute,
            onStart = viewModel::start,
            onStop = viewModel::stop,
            onToggleMute = viewModel::toggleMute,
            onStations = viewModel::loadStationsAlongRoute,
            onBackToBrowse = viewModel::backToBrowse,
            onRetry = {
                viewModel.refreshKey()
                (state.phase as? NavPhase.Failed)?.destination?.let(viewModel::navigateTo) ?: viewModel.backToBrowse()
            },
            onOpenKeys = onOpenKeys,
            onQuery = viewModel::setQuery,
            onPickResult = viewModel::pick,
            onClose = onBack,
        ),
        // Phone: SurfaceView map (smoother pan/zoom than the TextureView the car VirtualDisplay needs).
        map = { model -> InnovaMap(model, onLongPress = { p -> viewModel.navigateTo(Destination(pinName, p)) }, Modifier.fillMaxSize(), textureMode = false) },
    )
}

/** Map model for the current state. Pure. */
fun mapModelOf(state: NavUiState, systemDark: Boolean = true): MapModel {
    val base = when (val p = state.phase) {
        is NavPhase.Preview -> MapModel(state.here, state.headingDegrees, p.plan.routes, p.selected, p.destination.location, stops = p.stops.map { it.location })
        is NavPhase.Active -> MapModel(
            state.here, state.headingDegrees, listOf(p.route), 0, p.destination.location, follow = true,
            progressMeters = p.progress?.alongMeters, nextManeuver = p.progress?.next, distanceToNextMeters = p.progress?.distanceToNextMeters,
            speedKmh = state.speedKmh, stops = p.stops.map { it.location },
        )
        is NavPhase.Planning -> MapModel(state.here, state.headingDegrees, destination = p.destination.location)
        else -> MapModel(state.here, state.headingDegrees)
    }
    val dark = when (state.mapTheme) {
        com.innova.drive.core.model.NavMapTheme.DARK -> true
        com.innova.drive.core.model.NavMapTheme.LIGHT -> false
        com.innova.drive.core.model.NavMapTheme.AUTO -> systemDark
    }
    return base.copy(dark = dark, buildings3d = state.buildings3d)
}

/**
 * Full-screen map with minimal controls: maneuver banner on top while guiding, one bottom panel per phase. No
 * gradients or glows over the map; panels are solid graphite.
 */
@Composable
fun NavigationScreen(state: NavUiState, actions: NavActions, map: @Composable (MapModel) -> Unit) {
    Box(Modifier.fillMaxSize().background(MapPalette.canvas).testTag("navigation_screen")) {
        val systemDark = InnovaTheme.colors.isDark
        if (state.keyConfigured != false) map(mapModelOf(state, systemDark)) else RouteSketch(mapModelOf(state, systemDark))
        val phase = state.phase
        Column(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(12.dp)) {
            when (phase) {
                is NavPhase.Active -> {
                    ManeuverBanner(phase)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        phase.progress?.speedLimitKmh?.let { SpeedSign(it) }
                        SpeedReadout(state.speedKmh, phase.progress?.speedLimitKmh)
                    }
                    phase.connection?.let { ConnectionPill(it, Modifier.padding(top = 8.dp)) }
                }
                else -> TopBar(phase, actions)
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(12.dp),
        ) {
            Panel {
                val picker = state.stopPicker
                if (picker != null) StopPickerPanel(picker, actions) else when (phase) {
                    NavPhase.Browse -> BrowsePanel(state, actions)
                    is NavPhase.Planning -> PlanningPanel(phase.destination, actions)
                    is NavPhase.Preview -> PreviewPanel(phase, actions)
                    is NavPhase.Active -> ActivePanel(phase, state.muted, actions)
                    is NavPhase.Arrived -> ArrivedPanel(phase.destination, actions)
                    is NavPhase.Failed -> FailedPanel(phase, state, actions)
                }
            }
        }
    }
}

private val PanelColor = Color(0xF21B1E23)
private val PanelStroke = Color(0x22FFFFFF)

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PhoneCardShape)
            .background(PanelColor)
            .border(1.dp, PanelStroke, PhoneCardShape)
            .padding(16.dp)
            .testTag("nav_panel"),
    ) { content() }
}

@Composable
private fun TopBar(phase: NavPhase, actions: NavActions) {
    val back = if (phase is NavPhase.Browse) actions.onClose else actions.onBackToBrowse
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(PanelColor)
            .innovaClickable(shape = CircleShape, onClickLabel = stringResource(R.string.phone_nav_back), onClick = back)
            .testTag("nav_back"),
        contentAlignment = Alignment.Center,
    ) { Icon(InnovaIcons.Back, stringResource(R.string.phone_nav_back), tint = Color.White) }
}

@Composable
private fun BrowsePanel(state: NavUiState, actions: NavActions) {
    val colors = InnovaTheme.colors
    if (state.keyConfigured == false) {
        Text(stringResource(R.string.phone_nav_where), style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        Spacer(Modifier.height(10.dp))
        KeyMissing(actions)
        return
    }
    Row(verticalAlignment = Alignment.Bottom) {
        com.innova.drive.ui.phone.components.InnovaTextField(
            value = state.query,
            onValueChange = actions.onQuery,
            label = stringResource(R.string.phone_nav_where),
            placeholder = stringResource(R.string.phone_nav_search_hint),
            testTag = "nav_search",
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        val micLabel = stringResource(R.string.phone_nav_voice)
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color(0x14FFFFFF))
                .innovaClickable(shape = CircleShape, onClickLabel = micLabel, onClick = actions.onVoice)
                .testTag("nav_voice"),
            contentAlignment = Alignment.Center,
        ) { Icon(InnovaIcons.Mic, micLabel, tint = Color.White) }
    }
    Spacer(Modifier.height(10.dp))
    state.results?.let { res ->
        when (res) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> Text(stringResource(searchErrorRes(res.error)), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall, modifier = Modifier.testTag("nav_search_error"))
            is UiState.Ready -> if (res.data.isEmpty()) {
                Text(stringResource(R.string.phone_nav_no_results), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
            } else {
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    res.data.forEach { r ->
                        ListLine(r.name, listOfNotNull(r.distanceMeters?.let { distanceText(it) }, r.address).joinToString(" · "), "nav_result_${r.id}") { actions.onPickResult(r) }
                    }
                }
            }
        }
        return
    }
    val home = state.favorites.firstOrNull { it.kind == FavoriteKind.HOME }
    val work = state.favorites.firstOrNull { it.kind == FavoriteKind.WORK }
    val homeName = stringResource(R.string.phone_nav_home)
    val workName = stringResource(R.string.phone_nav_work)
    val parkedName = stringResource(R.string.phone_nav_parked)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        home?.let { Chip(InnovaIcons.Home, homeName, "nav_home") { actions.onPick(Destination(homeName, it.location, it.address)) } }
        work?.let { Chip(PhoneIcons.Work, workName, "nav_work") { actions.onPick(Destination(workName, it.location, it.address)) } }
        state.parked?.let { Chip(PhoneIcons.Parking, parkedName, "nav_parked") { actions.onPick(Destination(parkedName, it.location, it.note)) } }
        state.saved.forEach { p -> Chip(InnovaIcons.Bookmarked, p.name, "nav_saved_${p.id}") { actions.onPick(Destination(p.name, p.location, p.address)) } }
        categories().forEach { (cat, icon, label) ->
            Chip(icon, stringResource(label), "nav_cat_${cat.name.lowercase()}", selected = state.category == cat) {
                actions.onCategory(if (state.category == cat) null else cat)
            }
        }
    }
    if (state.recents.isNotEmpty() && state.places == null) {
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
            state.recents.take(5).forEachIndexed { i, d -> ListLine(d.name, d.address, "nav_recent_$i") { actions.onPick(d) } }
        }
    }
    state.places?.let { places ->
        Spacer(Modifier.height(10.dp))
        when (places) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> Text(stringResource(searchErrorRes(places.error)), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
            is UiState.Ready -> if (places.data.isEmpty()) {
                Text(stringResource(R.string.phone_nav_no_places), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
            } else {
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    places.data.take(12).forEach { p ->
                        ListLine(p.name, listOfNotNull(distanceText(p.distanceMeters), p.address).joinToString(" · "), "nav_place_${p.id}") {
                            actions.onPick(Destination(p.name, p.location, p.address))
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.phone_nav_pick_hint), style = PhoneTheme.typography.caption, color = colors.textTertiary)
}

private fun categories() = listOf(
    Triple(PlaceCategory.FUEL, InnovaIcons.Fuel, R.string.phone_nav_cat_fuel),
    Triple(PlaceCategory.PARKING, PhoneIcons.Parking, R.string.phone_nav_cat_parking),
    Triple(PlaceCategory.REST_AREA, PhoneIcons.Rest, R.string.phone_nav_cat_rest),
    Triple(PlaceCategory.CAFE, PhoneIcons.Cafe, R.string.phone_nav_cat_cafe),
    Triple(PlaceCategory.RESTAURANT, PhoneIcons.Restaurant, R.string.phone_nav_cat_restaurant),
    Triple(PlaceCategory.EV_CHARGING, PhoneIcons.EvCharging, R.string.phone_nav_cat_ev),
)

@Composable
private fun Chip(icon: ImageVector, label: String, tag: String, selected: Boolean = false, onClick: () -> Unit) {
    val accent = InnovaTheme.colors.primary
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else Color(0x14FFFFFF))
            .border(1.dp, if (selected) accent else Color(0x1FFFFFFF), shape)
            .innovaClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) accent else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, style = PhoneTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun ListLine(title: String, subtitle: String?, tag: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .innovaClickable(shape = RoundedCornerShape(12.dp), onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(tag),
    ) {
        Text(title, color = Color.White, style = PhoneTheme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) Text(subtitle, color = InnovaTheme.colors.textSecondary, style = PhoneTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlanningPanel(destination: Destination, actions: NavActions) {
    Text(destination.name, color = Color.White, style = PhoneTheme.typography.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(8.dp))
    InlineLoading(text = stringResource(R.string.phone_nav_planning))
}

@Composable
private fun PreviewPanel(p: NavPhase.Preview, actions: NavActions) {
    val colors = InnovaTheme.colors
    val zone = LocalPhoneZone.current
    Text(p.destination.name, color = Color.White, style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        p.plan.routes.forEachIndexed { i, r -> RouteOption(i, r, i == p.selected) { actions.onSelectRoute(i) } }
    }
    Spacer(Modifier.height(10.dp))
    val r = p.route
    val facts = buildList {
        r.arrival?.let { add(stringResource(R.string.phone_nav_arrival, formatTime(it, zone))) }
        add(
            if (r.trafficDelay.seconds >= 60) stringResource(R.string.phone_nav_traffic_delay, durationText(r.trafficDelay))
            else stringResource(R.string.phone_nav_no_delay),
        )
        r.traffic.count { (it.delaySeconds ?: 0) > 0 }.takeIf { it > 0 }?.let { add(stringResource(R.string.phone_nav_incidents, it)) }
        if (r.tolls.isNotEmpty()) add(stringResource(R.string.phone_nav_toll))
        p.extras.fuelCost?.let { add(stringResource(R.string.phone_nav_fuel_cost, stringResource(R.string.phone_price_try, formatMoney(it)))) }
    }
    Text(facts.joinToString("  ·  "), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall, modifier = Modifier.testTag("nav_facts"))
    StopList(p.stops, actions)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        PrimaryButton(stringResource(R.string.phone_nav_start), actions.onStart, Modifier.weight(1f).testTag("nav_start"), icon = InnovaIcons.Navigate)
        SecondaryButton(stringResource(R.string.phone_nav_stations), actions.onStations, Modifier.weight(1f).testTag("nav_stations"), icon = InnovaIcons.Fuel)
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        QuietButton(stringResource(R.string.phone_nav_add_stop), actions.onAddStop, Modifier.testTag("nav_add_stop"), icon = InnovaIcons.AddStop)
        QuietButton(stringResource(R.string.phone_nav_save_place), { actions.onSaveDestination(p.destination) }, Modifier.testTag("nav_save_place"), icon = InnovaIcons.Bookmark)
    }
    p.extras.stationsAlongRoute?.let { st ->
        Spacer(Modifier.height(8.dp))
        when (st) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> Text(stringResource(searchErrorRes(st.error)), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
            is UiState.Ready -> if (st.data.isEmpty()) {
                Text(stringResource(R.string.phone_nav_stations_empty), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
            } else {
                val type = p.extras.fuelType
                Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    st.data.take(10).forEach { s ->
                        val price = type?.let { s.priceFor(it) }
                        ListLine(
                            s.brandDisplayName ?: s.name,
                            listOfNotNull(price?.let { "${priceText(it.pricePerLiter)} (${it.sourceName})" }).joinToString(),
                            "nav_station_${s.id}",
                        ) { actions.onPickStop(Destination(s.brandDisplayName ?: s.name, s.location, s.address)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteOption(index: Int, r: Route, selected: Boolean, onClick: () -> Unit) {
    val accent = InnovaTheme.colors.primary
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else Color(0x10FFFFFF))
            .border(1.dp, if (selected) accent else Color(0x1FFFFFFF), shape)
            .innovaClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("nav_route_$index"),
    ) {
        Text(durationText(r.travelTime), color = Color.White, style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.SemiBold))
        Text(distanceText(r.lengthMeters), color = InnovaTheme.colors.textSecondary, style = PhoneTheme.typography.caption)
        val dev = r.deviationSeconds
        Text(
            if (index == 0 || dev == null || dev <= 0) stringResource(R.string.phone_nav_fastest)
            else stringResource(R.string.phone_nav_slower, durationText(Duration.ofSeconds(dev.toLong()))),
            color = if (selected) accent else InnovaTheme.colors.textTertiary,
            style = PhoneTheme.typography.caption,
        )
    }
}

@Composable
private fun ManeuverBanner(a: NavPhase.Active) {
    val p = a.progress
    val next = p?.next
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PhoneCardShape)
            .background(GuidanceColors.panel)
            .border(1.dp, PanelStroke, PhoneCardShape)
            .testTag("nav_maneuver"),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ManeuverGlyph(next, Modifier.size(60.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (a.rerouting) {
                    Text(stringResource(R.string.phone_nav_rerouting), color = Color.White, style = PhoneTheme.typography.title)
                } else {
                    p?.distanceToNextMeters?.let {
                        Text(distanceText(it), color = Color.White, style = PhoneTheme.typography.numeric.copy(fontSize = 30.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                    }
                    Text(
                        next?.streetName ?: next?.message ?: a.route.instructions.firstOrNull()?.message ?: a.destination.name,
                        color = Color.White,
                        style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (next?.streetName != null && next.message != null) {
                        Text(next.message!!, color = GuidanceColors.textSecondary, style = PhoneTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SignpostRow(next?.signpost, next?.roadNumber, Modifier.padding(top = 4.dp), textSize = 13)
                }
            }
        }
        val then = p?.then
        if (!a.rerouting && then != null && next != null) {
            val gap = then.routeOffsetMeters - next.routeOffsetMeters
            Row(
                Modifier.fillMaxWidth().background(Color(0x14FFFFFF)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.phone_nav_then_short), color = GuidanceColors.textSecondary, style = PhoneTheme.typography.caption, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Icon(maneuverIcon(then.maneuver), null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (gap in 0.0..2_000.0) distanceText(gap) else (then.streetName ?: then.message ?: ""),
                    color = Color.White,
                    style = PhoneTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Road-sign style limit (white disc, red ring), only from TomTom route sections. */
@Composable
private fun SpeedSign(kmh: Int) {
    val cd = stringResource(R.string.phone_nav_speed_limit_cd, kmh)
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(6.dp, Color(0xFFD32F2F), CircleShape)
            .semantics { contentDescription = cd }
            .testTag("nav_speed_limit"),
        contentAlignment = Alignment.Center,
    ) { Text(kmh.toString(), color = Color.Black, style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.Bold)) }
}


@Composable
private fun ActivePanel(a: NavPhase.Active, muted: Boolean, actions: NavActions) {
    val zone = LocalPhoneZone.current
    val p = a.progress
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).testTag("nav_eta")) {
            val arrival = p?.arrival ?: a.route.arrival
            Text(
                arrival?.let { formatTime(it, zone) } ?: "—",
                color = Color.White,
                style = PhoneTheme.typography.numeric.copy(fontSize = 28.sp, fontWeight = FontWeight.SemiBold),
            )
            Text(
                stringResource(
                    R.string.phone_nav_remaining,
                    durationText(p?.remaining ?: a.route.travelTime),
                    distanceText(p?.remainingMeters ?: a.route.lengthMeters),
                ),
                color = InnovaTheme.colors.textSecondary,
                style = PhoneTheme.typography.bodySmall,
            )
        }
        val muteLabel = stringResource(if (muted) R.string.phone_nav_unmute else R.string.phone_nav_mute)
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color(0x14FFFFFF))
                .innovaClickable(shape = CircleShape, onClickLabel = muteLabel, onClick = actions.onToggleMute)
                .testTag("nav_mute"),
            contentAlignment = Alignment.Center,
        ) { Icon(if (muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp, muteLabel, tint = Color.White) }
        Spacer(Modifier.width(10.dp))
        QuietButton(stringResource(R.string.phone_nav_stop), actions.onStop, Modifier.testTag("nav_stop"), icon = InnovaIcons.Close)
    }
    StopList(a.stops, actions)
    Spacer(Modifier.height(10.dp))
    RouteProgressBar({ ((p?.alongMeters ?: 0.0) / a.route.lengthMeters.coerceAtLeast(1.0)).toFloat() })
    Spacer(Modifier.height(6.dp))
    QuietButton(stringResource(R.string.phone_nav_add_stop), actions.onAddStop, Modifier.testTag("nav_add_stop"), icon = InnovaIcons.AddStop)
}

@Composable
private fun StopList(stops: List<Destination>, actions: NavActions) {
    stops.forEachIndexed { i, st ->
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("nav_stop_$i"), verticalAlignment = Alignment.CenterVertically) {
            Icon(InnovaIcons.AddStop, null, tint = MapPalette.trafficSlow, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.phone_nav_stop_line, st.name), color = Color.White, style = PhoneTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val label = stringResource(R.string.phone_nav_remove_stop)
            Box(
                Modifier.size(40.dp).clip(CircleShape).innovaClickable(shape = CircleShape, onClickLabel = label, onClick = { actions.onRemoveStop(i) }),
                contentAlignment = Alignment.Center,
            ) { Icon(InnovaIcons.Close, label, tint = InnovaTheme.colors.textSecondary, modifier = Modifier.size(18.dp)) }
        }
    }
}

/** "Durak ekle": category chips, then places near the route ahead; a tap adds the stop. */
@Composable
private fun StopPickerPanel(p: PhoneStopPicker, actions: NavActions) {
    val colors = InnovaTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("nav_stop_picker")) {
        Text(stringResource(R.string.phone_nav_stop_title), color = Color.White, style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        QuietButton(stringResource(R.string.phone_nav_back), { if (p.category != null) actions.onStopBack() else actions.onCloseStops() })
    }
    Spacer(Modifier.height(8.dp))
    val cat = p.category
    if (cat == null) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories().forEach { (c, icon, label) ->
                Chip(icon, stringResource(label), "nav_stop_cat_${c.name.lowercase()}") { actions.onStopCategory(c) }
            }
        }
        return
    }
    when (val pl = p.places) {
        null, UiState.Loading -> InlineLoading()
        is UiState.Failed -> Text(stringResource(searchErrorRes(pl.error)), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
        is UiState.Ready -> if (pl.data.isEmpty()) {
            Text(stringResource(R.string.phone_nav_no_places_near), color = colors.textSecondary, style = PhoneTheme.typography.bodySmall)
        } else {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                pl.data.take(12).forEach { place ->
                    ListLine(place.name, listOfNotNull(distanceText(place.distanceMeters), place.address).joinToString(" · "), "nav_stop_place_${place.id}") {
                        actions.onPickStop(Destination(place.name, place.location, place.address))
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrivedPanel(d: Destination, actions: NavActions) {
    Text(stringResource(R.string.phone_nav_arrived), color = Color.White, style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.SemiBold))
    Text(d.name, color = InnovaTheme.colors.textSecondary, style = PhoneTheme.typography.body)
    Spacer(Modifier.height(10.dp))
    PrimaryButton(stringResource(R.string.phone_nav_close), actions.onBackToBrowse, Modifier.fillMaxWidth().testTag("nav_arrived_close"))
}

@Composable
private fun KeyMissing(actions: NavActions) {
    Text(stringResource(R.string.phone_nav_err_key), color = Color.White, style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.Medium))
    Text(stringResource(R.string.phone_nav_err_key_body), color = InnovaTheme.colors.textSecondary, style = PhoneTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
    PrimaryButton(stringResource(R.string.phone_nav_open_keys), actions.onOpenKeys, Modifier.fillMaxWidth().testTag("nav_open_keys"))
}

/**
 * One line for a failed search / nearby list: key, quota, network and location say so; anything else is "Arama
 * yapılamadı" (before, nearby-place errors read "Rota alınamadı" and every search error the same generic line).
 */
internal fun searchErrorRes(e: AppError): Int = when (e) {
    is AppError.MissingApiKey -> R.string.phone_nav_err_key
    is AppError.InvalidApiKey -> R.string.phone_nav_err_key_invalid
    is AppError.RateLimited -> R.string.phone_nav_err_quota
    AppError.NoNetwork, AppError.Timeout -> R.string.phone_nav_err_network
    AppError.LocationUnavailable, is AppError.PermissionDenied -> R.string.phone_nav_err_location
    else -> R.string.phone_nav_err_search
}

@Composable
private fun FailedPanel(f: NavPhase.Failed, state: NavUiState, actions: NavActions) {
    when (val e = f.error) {
        is AppError.MissingApiKey -> KeyMissing(actions)
        else -> {
            val title = when (e) {
                is AppError.InvalidApiKey -> R.string.phone_nav_err_key_invalid
                AppError.NoData -> R.string.phone_nav_err_no_route
                is AppError.RateLimited -> R.string.phone_nav_err_quota
                AppError.NoNetwork, AppError.Timeout -> R.string.phone_nav_err_network
                AppError.LocationUnavailable, is AppError.PermissionDenied -> R.string.phone_nav_err_location
                else -> R.string.phone_nav_err_generic
            }
            Text(stringResource(title), color = Color.White, style = PhoneTheme.typography.title, modifier = Modifier.testTag("nav_error"))
            f.destination?.let { Text(it.name, color = InnovaTheme.colors.textSecondary, style = PhoneTheme.typography.bodySmall) }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (e is AppError.InvalidApiKey) {
                    PrimaryButton(stringResource(R.string.phone_nav_open_keys), actions.onOpenKeys, Modifier.weight(1f))
                } else {
                    PrimaryButton(stringResource(R.string.phone_nav_retry), actions.onRetry, Modifier.weight(1f).testTag("nav_retry"))
                }
                SecondaryButton(stringResource(R.string.phone_nav_back), actions.onBackToBrowse, Modifier.weight(1f).testTag("nav_error_back"))
            }
            // No connection: the places the user drives to stay one tap away (retry from there when it is back).
            if (e == AppError.NoNetwork || e == AppError.Timeout) OfflineQuickPicks(state, f.destination, actions)
        }
    }
}

/** Saved places and recent destinations under the "İnternet yok" state (other than the one that just failed). */
@Composable
private fun OfflineQuickPicks(state: NavUiState, failed: Destination?, actions: NavActions) {
    val saved = state.saved.map { Destination(it.name, it.location, it.address) }
    val picks = (saved + state.recents)
        .filter { d -> failed == null || d.location.distanceTo(failed.location) >= 50.0 }
        .distinctBy { it.location }
        .take(OFFLINE_PICKS)
    if (picks.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()).testTag("nav_offline_picks")) {
        picks.forEachIndexed { i, d -> ListLine(d.name, d.address, "nav_offline_pick_$i") { actions.onPick(d) } }
    }
}

private const val OFFLINE_PICKS = 4
