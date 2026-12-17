package com.innova.drive.ui.phone.navigation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.settings.SettingsChoiceRow
import com.innova.drive.ui.phone.settings.SettingsRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.NavMapTheme
import com.innova.drive.core.model.NavRouteType
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.RouteAvoid
import com.innova.drive.core.model.SavedPlace
import com.innova.drive.core.model.SavedPlacesRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneSwitchRow
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.core.design.components.InnovaIconButton
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ayarlar › Navigasyon: routing preferences, voice, map look, saved places (shared with the car screen). */
@HiltViewModel
class NavSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val saved: SavedPlacesRepository,
    session: NavigationSession,
) : ViewModel() {
    val state: StateFlow<AppSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val places: StateFlow<List<SavedPlace>> = saved.places.catch { emit(emptyList()) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recents: StateFlow<List<Destination>> = session.recents.catch { emit(emptyList()) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun update(t: (AppSettings) -> AppSettings) = viewModelScope.launch { settings.update(t) }

    fun toggleAvoid(a: RouteAvoid) = update { s -> s.copy(navAvoids = if (a in s.navAvoids) s.navAvoids - a else s.navAvoids + a) }
    fun setRouteType(t: NavRouteType) = update { it.copy(navRouteType = t) }
    fun setVoice(on: Boolean) = update { it.copy(navVoiceGuidance = on) }
    fun setCameras(on: Boolean) = update { it.copy(navSpeedCameras = on) }
    fun setBuildings(on: Boolean) = update { it.copy(navBuildings3d = on) }
    fun setMapTheme(t: NavMapTheme) = update { it.copy(navMapTheme = t) }

    fun save(d: Destination) = viewModelScope.launch { saved.add(d.name, d.location, d.address) }
    fun rename(id: Long, name: String) = viewModelScope.launch { saved.rename(id, name) }
    fun remove(id: Long) = viewModelScope.launch { saved.remove(id) }
}

@Composable
fun NavSettingsRoute(onBack: () -> Unit, onOpenHomeWork: () -> Unit, viewModel: NavSettingsViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val places by viewModel.places.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    NavSettingsScreen(s, places, recents, viewModel, onBack, onOpenHomeWork)
}

@Composable
fun NavSettingsScreen(
    s: AppSettings?,
    places: List<SavedPlace>,
    recents: List<Destination>,
    vm: NavSettingsViewModel?,
    onBack: () -> Unit,
    onOpenHomeWork: () -> Unit,
) {
    val context = LocalContext.current
    var micGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var newName by rememberSaveable { mutableStateOf("") }

    PhoneScreen(title = stringResource(R.string.phone_navset_title), onBack = onBack) {
        if (s == null) return@PhoneScreen
        item(key = "route") {
            SettingsGroup(stringResource(R.string.phone_navset_route)) {
                NavRouteType.entries.forEachIndexed { i, t ->
                    if (i > 0) GroupDivider(0.dp)
                    SettingsChoiceRow(routeTypeLabel(t), selected = s.navRouteType == t, onClick = { vm?.setRouteType(t) }, modifier = Modifier.testTag("navset_type_${t.name}"))
                }
            }
        }
        item(key = "avoid") {
            SettingsGroup(stringResource(R.string.phone_navset_avoid)) {
                RouteAvoid.entries.forEachIndexed { i, a ->
                    if (i > 0) GroupDivider(0.dp)
                    PhoneSwitchRow(avoidLabel(a), checked = a in s.navAvoids, onCheckedChange = { vm?.toggleAvoid(a) }, modifier = Modifier.testTag("navset_avoid_${a.name}"))
                }
            }
        }
        item(key = "guidance") {
            SettingsGroup(stringResource(R.string.phone_navset_guidance)) {
                PhoneSwitchRow(stringResource(R.string.phone_navset_voice), checked = s.navVoiceGuidance, onCheckedChange = { vm?.setVoice(it) }, modifier = Modifier.testTag("navset_voice"))
                GroupDivider(0.dp)
                PhoneSwitchRow(stringResource(R.string.phone_navset_cameras), checked = s.navSpeedCameras, onCheckedChange = { vm?.setCameras(it) }, modifier = Modifier.testTag("navset_cameras"))
                GroupDivider(0.dp)
                SettingsRow(
                    stringResource(R.string.phone_navset_mic),
                    value = stringResource(if (micGranted) R.string.phone_navset_mic_on else R.string.phone_navset_mic_off),
                    valueColor = if (micGranted) null else InnovaTheme.colors.primary,
                    onClick = if (micGranted) null else ({ micLauncher.launch(Manifest.permission.RECORD_AUDIO) }),
                    modifier = Modifier.testTag("navset_mic"),
                )
            }
        }
        item(key = "map") {
            SettingsGroup(stringResource(R.string.phone_navset_map)) {
                NavMapTheme.entries.forEachIndexed { i, t ->
                    if (i > 0) GroupDivider(0.dp)
                    SettingsChoiceRow(mapThemeLabel(t), selected = s.navMapTheme == t, onClick = { vm?.setMapTheme(t) }, modifier = Modifier.testTag("navset_theme_${t.name}"))
                }
                GroupDivider(0.dp)
                PhoneSwitchRow(stringResource(R.string.phone_navset_buildings), checked = s.navBuildings3d, onCheckedChange = { vm?.setBuildings(it) }, modifier = Modifier.testTag("navset_buildings"))
            }
        }
        item(key = "places") {
            SettingsGroup(stringResource(R.string.phone_navset_places)) {
                SettingsRow(stringResource(R.string.phone_navset_home_work), onClick = onOpenHomeWork, modifier = Modifier.testTag("navset_home_work"))
                places.forEach { p ->
                    GroupDivider(0.dp)
                    PlaceRow(
                        p.name,
                        p.address,
                        modifier = Modifier.testTag("navset_place_${p.id}"),
                    ) {
                        InnovaIconButton(InnovaIcons.Edit, stringResource(R.string.phone_navset_rename), { renaming = p.id; newName = p.name })
                        InnovaIconButton(InnovaIcons.Delete, stringResource(R.string.phone_navset_delete), { vm?.remove(p.id) }, modifier = Modifier.testTag("navset_delete_${p.id}"))
                    }
                }
                if (places.isEmpty()) {
                    GroupDivider(0.dp)
                    SettingsRow(stringResource(R.string.phone_navset_places_empty), enabled = false)
                }
            }
        }
        if (recents.isNotEmpty()) {
            item(key = "recents") {
                SettingsGroup(stringResource(R.string.phone_navset_recents)) {
                    recents.forEachIndexed { i, d ->
                        if (i > 0) GroupDivider(0.dp)
                        val isSaved = places.any { it.location.distanceTo(d.location) < 30.0 }
                        PlaceRow(d.name, d.address) {
                            if (!isSaved) {
                                InnovaIconButton(InnovaIcons.BookmarkBorder, stringResource(R.string.phone_navset_save), { vm?.save(d) }, modifier = Modifier.testTag("navset_save_$i"))
                            }
                        }
                    }
                }
            }
        }
    }
    val id = renaming
    if (id != null) {
        InnovaDialog(
            title = stringResource(R.string.phone_navset_rename),
            onDismiss = { renaming = null },
            buttons = {
                QuietButton(stringResource(R.string.phone_navset_cancel), { renaming = null })
                PrimaryButton(stringResource(R.string.phone_navset_save), {
                    vm?.rename(id, newName)
                    renaming = null
                }, enabled = newName.isNotBlank())
            },
        ) {
            InnovaTextField(newName, { newName = it.take(40) }, label = stringResource(R.string.phone_navset_name), modifier = Modifier.testTag("navset_name"))
        }
    }
}

/** Saved / recent place: name over address, trailing icon actions. */
@Composable
private fun PlaceRow(name: String, address: String?, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = InnovaTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
            if (address != null) Text(address, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
        }
        actions()
    }
}

@Composable
private fun routeTypeLabel(t: NavRouteType) = stringResource(
    when (t) {
        NavRouteType.FAST -> R.string.phone_navset_type_fast
        NavRouteType.SHORT -> R.string.phone_navset_type_short
        NavRouteType.EFFICIENT -> R.string.phone_navset_type_eco
    },
)

@Composable
private fun avoidLabel(a: RouteAvoid) = stringResource(
    when (a) {
        RouteAvoid.TOLL_ROADS -> R.string.phone_navset_avoid_toll
        RouteAvoid.MOTORWAYS -> R.string.phone_navset_avoid_motorway
        RouteAvoid.FERRIES -> R.string.phone_navset_avoid_ferry
        RouteAvoid.UNPAVED -> R.string.phone_navset_avoid_unpaved
        RouteAvoid.TUNNELS -> R.string.phone_navset_avoid_tunnel
    },
)

@Composable
private fun mapThemeLabel(t: NavMapTheme) = stringResource(
    when (t) {
        NavMapTheme.AUTO -> R.string.phone_navset_theme_auto
        NavMapTheme.DARK -> R.string.phone_navset_theme_dark
        NavMapTheme.LIGHT -> R.string.phone_navset_theme_light
    },
)
