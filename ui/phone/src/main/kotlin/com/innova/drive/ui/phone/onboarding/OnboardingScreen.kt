package com.innova.drive.ui.phone.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.GhostButton
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaWordmark
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SegmentedTab
import com.innova.drive.core.design.components.SegmentedTabs
import com.innova.drive.core.design.components.TintedIconCircle
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.compat.AllScreensExplainer
import com.innova.drive.ui.phone.compat.InstallSourceNote
import com.innova.drive.ui.phone.compat.UnknownSourcesCard
import com.innova.drive.ui.phone.components.NoticeCard
import com.innova.drive.ui.phone.components.enterMotion
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.common.spotifyStateLabel
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.StepProgress
import com.innova.drive.ui.phone.keys.KeyValidation
import com.innova.drive.ui.phone.keys.validationMessage
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.settings.BrandChips
import com.innova.drive.ui.phone.settings.SettingsLimits
import com.innova.drive.ui.phone.settings.StepperRow
import com.innova.drive.ui.phone.settings.SupportedLanguages

/** Side effects the wizard needs from the platform; the route wires real ones, tests pass no-ops. */
class OnboardingPlatformActions(
    val requestPermissions: (List<String>) -> Unit,
    val openAppSettings: () -> Unit,
    val openApp: (String) -> Unit,
    val openAndroidAutoSettings: () -> AaSettingsOutcome = { AaSettingsOutcome.FAILED },
)

@Composable
fun OnboardingRoute(viewModel: OnboardingViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onPermissionsResult()
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshEnvironment()
        onPauseOrDispose { }
    }
    OnboardingFlow(
        viewModel,
        OnboardingPlatformActions(
            requestPermissions = { perms -> if (perms.isNotEmpty()) launcher.launch(perms.toTypedArray()) },
            openAppSettings = { PhoneIntents.openAppSettings(context) },
            openApp = { pkg -> PhoneIntents.openApp(context, pkg) },
            openAndroidAutoSettings = {
                PhoneIntents.openAndroidAutoSettings(context, viewModel.state.value.environment.androidAuto != null)
            },
        ),
    )
}

@Composable
fun OnboardingFlow(viewModel: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(enabled = !state.isFirst) { viewModel.back() }
    val total = OnboardingStep.entries.size
    val step = state.step
    val listState = rememberLazyListState()
    LaunchedEffect(step) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize().background(InnovaTheme.colors.background)) {
        Box(Modifier.fillMaxWidth().weight(1f).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxSize().testTag("onboarding_list"),
                contentPadding = PaddingValues(start = InnovaTheme.spacing.l, end = InnovaTheme.spacing.l, bottom = InnovaTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
            ) {
                item(key = "header") { StepHeader(step, total) }
                when (step) {
                    OnboardingStep.LANGUAGE -> languageStep(state, viewModel)
                    OnboardingStep.ANDROID_AUTO -> androidAutoStep(state, platform)
                    OnboardingStep.AA_ALL_SCREENS -> allScreensStep(state, platform)
                    OnboardingStep.PERMISSIONS -> permissionsStep(state, viewModel, platform)
                    OnboardingStep.SPOTIFY -> spotifyStep(state, viewModel)
                    OnboardingStep.LOCATION -> locationStep(state, viewModel, platform)
                    OnboardingStep.FUEL -> fuelStep(state, viewModel)
                    OnboardingStep.WEATHER_TRAFFIC -> weatherStep()
                    OnboardingStep.CAR_TEST -> carTestStep(state)
                    OnboardingStep.SUMMARY -> summaryStep(state)
                }
            }
        }
        Footer(state, onBack = viewModel::back, onNext = viewModel::next, onFinish = viewModel::finish)
    }
}

private fun stepTitle(step: OnboardingStep): Int = when (step) {
    OnboardingStep.LANGUAGE -> R.string.phone_ob_language_title
    OnboardingStep.ANDROID_AUTO -> R.string.phone_ob_aa_title
    OnboardingStep.AA_ALL_SCREENS -> R.string.phone_v3_ob_all_screens_title
    OnboardingStep.PERMISSIONS -> R.string.phone_ob_perm_title
    OnboardingStep.SPOTIFY -> R.string.phone_ob_spotify_title
    OnboardingStep.LOCATION -> R.string.phone_ob_location_title
    OnboardingStep.FUEL -> R.string.phone_ob_fuel_title
    OnboardingStep.WEATHER_TRAFFIC -> R.string.phone_ob_weather_title
    OnboardingStep.CAR_TEST -> R.string.phone_ob_car_title
    OnboardingStep.SUMMARY -> R.string.phone_ob_summary_title
}

private fun stepSubtitle(step: OnboardingStep): Int = when (step) {
    OnboardingStep.LANGUAGE -> R.string.phone_ob_language_sub
    OnboardingStep.ANDROID_AUTO -> R.string.phone_ob_aa_sub
    OnboardingStep.AA_ALL_SCREENS -> R.string.phone_v3_ob_all_screens_sub
    OnboardingStep.PERMISSIONS -> R.string.phone_ob_perm_sub
    OnboardingStep.SPOTIFY -> R.string.phone_ob_spotify_keyless_sub
    OnboardingStep.LOCATION -> R.string.phone_ob_location_sub
    OnboardingStep.FUEL -> R.string.phone_ob_fuel_sub
    OnboardingStep.WEATHER_TRAFFIC -> R.string.phone_ob_weather_keyless_sub
    OnboardingStep.CAR_TEST -> R.string.phone_ob_car_sub
    OnboardingStep.SUMMARY -> R.string.phone_ob_summary_sub
}

/** Steps the user may leave without completing anything. */
private fun skippable(state: OnboardingUiState): Boolean = when (state.step) {
    OnboardingStep.PERMISSIONS -> !(state.environment.anyLocation && (!state.environment.notificationsApply || state.environment.notificationsGranted))
    OnboardingStep.SPOTIFY -> SecretKey.SPOTIFY_CLIENT_ID !in state.configuredKeys
    OnboardingStep.LOCATION -> !state.environment.anyLocation
    OnboardingStep.WEATHER_TRAFFIC -> false
    OnboardingStep.CAR_TEST -> !state.carConnected
    else -> false
}

@Composable
private fun StepHeader(step: OnboardingStep, total: Int) {
    val colors = InnovaTheme.colors
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = InnovaTheme.spacing.l)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InnovaWordmark(Modifier.weight(1f))
            Text(
                stringResource(R.string.phone_onboarding_step_of, step.ordinal + 1, total),
                style = InnovaTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                color = colors.textSecondary,
                modifier = Modifier.testTag("onboarding_step"),
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        StepProgress(step.ordinal, total)
        Spacer(Modifier.height(InnovaTheme.spacing.xl))
        Text(
            stringResource(stepTitle(step)),
            style = InnovaTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() }.testTag("onboarding_title"),
        )
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        Text(stringResource(stepSubtitle(step)), style = InnovaTheme.typography.body, color = colors.textSecondary)
        Spacer(Modifier.height(InnovaTheme.spacing.s))
    }
}

@Composable
private fun Footer(state: OnboardingUiState, onBack: () -> Unit, onNext: () -> Unit, onFinish: () -> Unit) {
    val colors = InnovaTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        com.innova.drive.core.design.components.Hairline()
        Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxWidth().padding(InnovaTheme.spacing.l),
                horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
            ) {
                if (!state.isFirst) {
                    SecondaryButton(stringResource(R.string.phone_back), onBack, icon = InnovaIcons.Back, modifier = Modifier.weight(1f).testTag("onboarding_back"))
                }
                when {
                    state.isLast -> PrimaryButton(stringResource(R.string.phone_ob_finish), onFinish, icon = InnovaIcons.Success, modifier = Modifier.weight(1.4f).testTag("onboarding_finish"))
                    skippable(state) -> PrimaryButton(stringResource(R.string.phone_ob_skip), onNext, modifier = Modifier.weight(1.4f).testTag("onboarding_next"))
                    else -> PrimaryButton(stringResource(R.string.phone_next), onNext, modifier = Modifier.weight(1.4f).testTag("onboarding_next"))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ steps

private fun LazyListScope.languageStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    item(key = "lang") {
        val current = state.settings?.languageTag?.take(2) ?: "tr"
        SettingsGroup(null, footer = stringResource(R.string.phone_ob_language_footer)) {
            SupportedLanguages.forEachIndexed { i, (tag, label) ->
                if (i > 0) GroupDivider()
                ListRow(
                    title = stringResource(label),
                    subtitle = if (tag == "tr") stringResource(R.string.phone_lang_tr_sub) else stringResource(R.string.phone_lang_en_sub),
                    leading = { RowIcon(PhoneIcons.Language) },
                    selected = current == tag,
                    trailingContent = if (current == tag) {
                        { RowIcon(InnovaIcons.Success) }
                    } else {
                        null
                    },
                    onClick = { vm.setLanguage(tag) },
                    modifier = Modifier.testTag("lang_$tag"),
                )
            }
        }
    }
    item(key = "welcome") {
        AlertCard(InnovaIcons.Info, stringResource(R.string.phone_ob_welcome_title), AlertTone.INFO, body = stringResource(R.string.phone_ob_welcome_body))
    }
}

@Composable
private fun AppStatusRow(icon: ImageVector, name: String, app: InstalledApp?, onOpen: () -> Unit) {
    ListRow(
        title = name,
        subtitle = if (app != null) {
            stringResource(R.string.phone_diag_installed_version, app.versionName ?: stringResource(R.string.phone_unknown))
        } else {
            stringResource(R.string.phone_diag_not_installed)
        },
        leading = { RowIcon(icon) },
        trailingContent = {
            if (app != null) {
                StatusPill(stringResource(R.string.phone_ready), AlertTone.SUCCESS)
            } else {
                GhostButton(stringResource(R.string.phone_install), onOpen)
            }
        },
    )
}

private fun LazyListScope.androidAutoStep(state: OnboardingUiState, platform: OnboardingPlatformActions) {
    item(key = "apps") {
        SettingsGroup(stringResource(R.string.phone_ob_aa_apps)) {
            AppStatusRow(InnovaIcons.Car, stringResource(R.string.phone_app_android_auto), state.environment.androidAuto) { platform.openApp(KnownPackages.ANDROID_AUTO) }
            GroupDivider()
            AppStatusRow(PhoneIcons.Map, stringResource(R.string.phone_app_google_maps), state.environment.googleMaps) { platform.openApp(KnownPackages.GOOGLE_MAPS) }
        }
    }
    item(key = "next_hint") {
        NoticeCard(
            title = stringResource(R.string.phone_v3_ob_aa_two_parts_title),
            body = stringResource(R.string.phone_v3_ob_aa_two_parts_body),
            tone = AlertTone.INFO,
            icon = InnovaIcons.Car,
        )
    }
}

private fun LazyListScope.allScreensStep(state: OnboardingUiState, platform: OnboardingPlatformActions) {
    item(key = "explainer") { AllScreensExplainer(Modifier.enterMotion(0)) }
    item(key = "install_source") { InstallSourceNote(state.environment.installer) }
    item(key = "steps") { UnknownSourcesCard(state.environment.androidAuto != null, platform.openAndroidAutoSettings) }
    item(key = "after") {
        NoticeCard(
            title = stringResource(R.string.phone_v3_ob_all_screens_after_title),
            body = stringResource(R.string.phone_v3_ob_all_screens_after_body),
            tone = AlertTone.SUCCESS,
            icon = PhoneIcons.Apps,
        )
    }
}

@Composable
private fun PermissionCard(icon: ImageVector, title: String, body: String, granted: Boolean, applies: Boolean) {
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(icon)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(title, style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
            StatusPill(
                stringResource(
                    when {
                        !applies -> R.string.phone_diag_not_applicable
                        granted -> R.string.phone_diag_granted
                        else -> R.string.phone_perm_not_granted
                    },
                ),
                if (granted || !applies) AlertTone.SUCCESS else AlertTone.INFO,
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        Text(body, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
    }
}

private fun LazyListScope.permissionsStep(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val env = state.environment
    item(key = "loc") {
        PermissionCard(InnovaIcons.Places, stringResource(R.string.phone_perm_location), stringResource(R.string.phone_perm_location_why), env.anyLocation, true)
    }
    item(key = "notif") {
        PermissionCard(PhoneIcons.Notifications, stringResource(R.string.phone_perm_notifications), stringResource(R.string.phone_perm_notifications_why), env.notificationsGranted, env.notificationsApply)
    }
    item(key = "action") { PermissionAction(state, vm, platform) }
}

@Composable
private fun PermissionAction(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val missing = vm.permissionsToRequest()
    when {
        missing.isEmpty() ->
            AlertCard(InnovaIcons.Success, stringResource(R.string.phone_perm_all_granted), AlertTone.SUCCESS)
        !state.permissionsRequested -> PrimaryButton(
            stringResource(R.string.phone_perm_grant),
            { platform.requestPermissions(missing.map { it.manifestName }) },
            icon = InnovaIcons.Success,
            modifier = Modifier.fillMaxWidth().testTag("grant_permissions"),
        )
        else -> Column(verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
            Text(stringResource(R.string.phone_perm_denied_note), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            SecondaryButton(stringResource(R.string.phone_open_app_settings), platform.openAppSettings, icon = InnovaIcons.Settings, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Masked secret entry used by the Spotify and traffic steps. Typed text is never saved to instance state. */
@Composable
private fun SecretEntry(key: SecretKey, configured: Boolean, saved: Boolean, onSave: (String) -> KeyValidation) {
    var input by remember(key) { mutableStateOf("") }
    var error by remember(key) { mutableStateOf<KeyValidation?>(null) }
    var editing by rememberSaveable(key.name, configured) { mutableStateOf(!configured) }
    if (configured && !editing) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(stringResource(R.string.phone_key_configured), AlertTone.SUCCESS)
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(stringResource(R.string.phone_ob_key_hidden), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
            GhostButton(stringResource(R.string.phone_key_change), { editing = true })
        }
        if (saved) Text(stringResource(R.string.phone_ob_key_saved), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.success)
    } else {
        InnovaTextField(
            input,
            {
                input = it
                error = null
            },
            label = stringResource(R.string.phone_key_input_label, stringResource(if (key == SecretKey.SPOTIFY_CLIENT_ID) R.string.phone_key_spotify else R.string.phone_key_tomtom)),
            placeholder = stringResource(R.string.phone_key_input_placeholder),
            masked = true,
            error = error?.let { validationMessage(it) },
            testTag = "ob_input_${key.name}",
        )
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        PrimaryButton(
            stringResource(R.string.phone_save),
            {
                val v = onSave(input)
                if (v == KeyValidation.OK) {
                    input = ""
                    editing = false
                } else {
                    error = v
                }
            },
            icon = PhoneIcons.Save,
            modifier = Modifier.fillMaxWidth().testTag("ob_save_${key.name}"),
        )
    }
}

private fun LazyListScope.spotifyStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    val configured = SecretKey.SPOTIFY_CLIENT_ID in state.configuredKeys
    item(key = "app") {
        SettingsGroup(null) {
            ListRow(
                stringResource(R.string.phone_app_spotify),
                subtitle = state.environment.spotifyApp?.let { stringResource(R.string.phone_diag_installed_version, it.versionName ?: stringResource(R.string.phone_unknown)) }
                    ?: stringResource(R.string.phone_diag_not_installed),
                leading = { RowIcon(InnovaIcons.Spotify) },
                trailingContent = { StatusPill(spotifyStateLabel(state.spotifyConnection), if (state.spotifyConnection == SpotifyConnectionState.CONNECTED) AlertTone.SUCCESS else AlertTone.INFO) },
            )
        }
    }
    item(key = "skip_hint") { SkipHint() }
    item(key = "entry") { SpotifyAdvancedEntry(state, vm, configured) }
}

/** Optional Spotify client-id entry, collapsed unless a value is already configured. */
@Composable
private fun SpotifyAdvancedEntry(state: OnboardingUiState, vm: OnboardingViewModel, configured: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (!configured && !expanded) {
        GhostButton(
            stringResource(R.string.phone_ob_spotify_advanced),
            { expanded = true },
            icon = InnovaIcons.Key,
            modifier = Modifier.testTag("ob_spotify_advanced"),
        )
        return
    }
    Column {
        if (!configured) {
            GhostButton(stringResource(R.string.phone_ob_spotify_advanced_hide), { expanded = false }, modifier = Modifier.testTag("ob_spotify_advanced_hide"))
            Spacer(Modifier.height(InnovaTheme.spacing.s))
        }
        SpotifyEntryPanel(state, vm, configured)
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Panel(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.phone_key_show_steps), style = InnovaTheme.typography.label, color = InnovaTheme.colors.textSecondary)
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            NumberedSteps(stringArrayResource(R.array.phone_steps_spotify).toList())
        }
    }
}

@Composable
private fun SpotifyEntryPanel(state: OnboardingUiState, vm: OnboardingViewModel, configured: Boolean) {
    Panel(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.phone_key_spotify), style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary)
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        SecretEntry(SecretKey.SPOTIFY_CLIENT_ID, configured, state.savedKey == SecretKey.SPOTIFY_CLIENT_ID) { vm.saveSecret(SecretKey.SPOTIFY_CLIENT_ID, it) }
        if (configured) {
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            val test = state.spotifyTest
            PrimaryButton(
                stringResource(R.string.phone_ob_spotify_test),
                vm::connectSpotify,
                icon = InnovaIcons.Spotify,
                loading = test == ActionState.Running,
                enabled = state.environment.spotifyApp != null,
                modifier = Modifier.fillMaxWidth().testTag("spotify_test"),
            )
            when {
                state.spotifyConnection == SpotifyConnectionState.CONNECTED ->
                    ResultLine(stringResource(R.string.phone_spotify_connected_ok), AlertTone.SUCCESS)
                test is ActionState.Failed -> ResultLine(appErrorMessage(test.error), AlertTone.WARNING)
                state.environment.spotifyApp == null -> ResultLine(stringResource(R.string.phone_spotify_body_not_installed), AlertTone.INFO)
            }
        }
    }
}

@Composable
private fun SkipHint() {
    Text(
        stringResource(R.string.phone_ob_skip_hint),
        style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = InnovaTheme.colors.success,
        modifier = Modifier.testTag("ob_skip_hint"),
    )
}

@Composable
private fun ResultLine(text: String, tone: AlertTone) {
    Text(text, style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = tone.color(), modifier = Modifier.padding(top = InnovaTheme.spacing.s))
}

private fun LazyListScope.locationStep(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val env = state.environment
    item(key = "status") {
        Panel(Modifier.fillMaxWidth().testTag("location_status")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconCircle(InnovaIcons.Places, if (env.anyLocation) AlertTone.SUCCESS else AlertTone.WARNING, size = 48.dp)
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(
                            when {
                                env.fineLocation -> R.string.phone_ob_loc_precise
                                env.coarseLocation -> R.string.phone_ob_loc_approx
                                else -> R.string.phone_ob_loc_none
                            },
                        ),
                        style = InnovaTheme.typography.titleSmall,
                        color = InnovaTheme.colors.textPrimary,
                    )
                    Text(
                        stringResource(if (env.anyLocation) R.string.phone_ob_loc_ready_body else R.string.phone_ob_loc_none_body),
                        style = InnovaTheme.typography.bodySmall,
                        color = InnovaTheme.colors.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(InnovaTheme.spacing.l))
            if (env.anyLocation) {
                SecondaryButton(
                    stringResource(R.string.phone_ob_loc_test),
                    vm::checkLocation,
                    icon = InnovaIcons.NearMe,
                    loading = state.locationCheck == LocationCheck.Running,
                    modifier = Modifier.fillMaxWidth(),
                )
                when (val c = state.locationCheck) {
                    is LocationCheck.Found -> ResultLine(
                        stringResource(R.string.phone_ob_loc_found, String.format(java.util.Locale.US, "%.3f, %.3f", c.point.latitude, c.point.longitude)),
                        AlertTone.SUCCESS,
                    )
                    LocationCheck.Unavailable -> ResultLine(stringResource(R.string.phone_ob_loc_unavailable), AlertTone.WARNING)
                    else -> Unit
                }
                if (!env.fineLocation) {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    Text(stringResource(R.string.phone_ob_loc_precise_hint), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textTertiary)
                }
            } else if (!state.permissionsRequested) {
                PrimaryButton(
                    stringResource(R.string.phone_grant_permission),
                    {
                        platform.requestPermissions(
                            listOf(
                                com.innova.drive.ui.phone.platform.PhonePermission.FINE_LOCATION.manifestName,
                                com.innova.drive.ui.phone.platform.PhonePermission.COARSE_LOCATION.manifestName,
                            ),
                        )
                    },
                    icon = InnovaIcons.Places,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                SecondaryButton(stringResource(R.string.phone_open_app_settings), platform.openAppSettings, icon = InnovaIcons.Settings, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    item(key = "uses") {
        AlertCard(InnovaIcons.Info, stringResource(R.string.phone_ob_loc_uses_title), AlertTone.INFO, body = stringResource(R.string.phone_ob_loc_uses_body))
    }
}

private fun LazyListScope.fuelStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    val s = state.settings
    if (s == null) {
        item(key = "loading") { InlineLoading() }
        return
    }
    item(key = "type") {
        SettingsGroup(stringResource(R.string.phone_settings_fuel_type)) {
            Box(Modifier.padding(InnovaTheme.spacing.s)) {
                SegmentedTabs(
                    tabs = FuelType.entries.map { SegmentedTab(it, fuelTypeLabel(it)) },
                    selected = s.defaultFuelType,
                    onSelect = vm::setFuelType,
                )
            }
        }
    }
    item(key = "brands") {
        SettingsGroup(stringResource(R.string.phone_settings_brands), footer = stringResource(R.string.phone_settings_brands_sub)) {
            Box(Modifier.padding(InnovaTheme.spacing.s)) { BrandChips(s.preferredBrands, vm::toggleBrand) }
        }
    }
    item(key = "car") {
        SettingsGroup(stringResource(R.string.phone_ob_fuel_car), footer = stringResource(R.string.phone_ob_fuel_car_footer)) {
            StepperRow(
                stringResource(R.string.phone_settings_consumption),
                stringResource(R.string.phone_settings_consumption_sub),
                stringResource(R.string.phone_l_per_100, oneDecimal(s.consumptionLPer100Km)),
                onMinus = { vm.changeConsumption(-SettingsLimits.CONSUMPTION_STEP) },
                onPlus = { vm.changeConsumption(SettingsLimits.CONSUMPTION_STEP) },
                canMinus = s.consumptionLPer100Km > SettingsLimits.CONSUMPTION_MIN,
                canPlus = s.consumptionLPer100Km < SettingsLimits.CONSUMPTION_MAX,
            )
            GroupDivider()
            StepperRow(
                stringResource(R.string.phone_settings_tank),
                null,
                stringResource(R.string.phone_liters, s.tankCapacityLiters.toInt()),
                onMinus = { vm.changeTank(-SettingsLimits.TANK_STEP) },
                onPlus = { vm.changeTank(SettingsLimits.TANK_STEP) },
                canMinus = s.tankCapacityLiters > SettingsLimits.TANK_MIN,
                canPlus = s.tankCapacityLiters < SettingsLimits.TANK_MAX,
            )
        }
    }
}

private fun LazyListScope.weatherStep() {
    item(key = "meteo") {
        AlertCard(
            InnovaIcons.Weather,
            stringResource(R.string.phone_ob_weather_meteo_title),
            AlertTone.SUCCESS,
            body = stringResource(R.string.phone_ob_weather_meteo_body),
        )
    }
    item(key = "traffic") {
        AlertCard(
            InnovaIcons.Traffic,
            stringResource(R.string.phone_ob_traffic_keyless_title),
            AlertTone.SUCCESS,
            body = stringResource(R.string.phone_ob_traffic_keyless_body),
            modifier = Modifier.testTag("ob_traffic_keyless"),
        )
    }
    item(key = "skip_hint") { SkipHint() }
}

private fun LazyListScope.carTestStep(state: OnboardingUiState) {
    item(key = "live") {
        val connected = state.carConnected
        Panel(Modifier.fillMaxWidth().testTag("car_status"), elevated = connected) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                TintedIconCircle(PhoneIcons.CarConnection, if (connected) AlertTone.SUCCESS else AlertTone.INFO, size = 64.dp)
                Spacer(Modifier.height(InnovaTheme.spacing.m))
                Text(
                    stringResource(if (connected) R.string.phone_car_connected else R.string.phone_car_not_connected),
                    style = InnovaTheme.typography.title,
                    color = if (connected) InnovaTheme.colors.success else InnovaTheme.colors.textPrimary,
                )
                Spacer(Modifier.height(InnovaTheme.spacing.xs))
                StatusPill(stringResource(R.string.phone_status_live_indicator), if (connected) AlertTone.SUCCESS else AlertTone.INFO)
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                Text(
                    stringResource(if (connected) R.string.phone_ob_car_ok else R.string.phone_ob_car_waiting),
                    style = InnovaTheme.typography.bodySmall,
                    color = InnovaTheme.colors.textSecondary,
                )
            }
        }
    }
    item(key = "steps") {
        Panel(Modifier.fillMaxWidth()) {
            NumberedSteps(stringArrayResource(R.array.phone_steps_car_test).toList())
        }
    }
}

private fun summaryTitle(item: SummaryItem): Int = when (item) {
    SummaryItem.LANGUAGE -> R.string.phone_sum_language
    SummaryItem.ANDROID_AUTO -> R.string.phone_app_android_auto
    SummaryItem.AA_ALL_SCREENS -> R.string.phone_v3_sum_all_screens
    SummaryItem.GOOGLE_MAPS -> R.string.phone_app_google_maps
    SummaryItem.NOTIFICATIONS -> R.string.phone_perm_notifications
    SummaryItem.LOCATION -> R.string.phone_perm_location
    SummaryItem.SPOTIFY -> R.string.phone_spotify
    SummaryItem.FUEL -> R.string.phone_sum_fuel
    SummaryItem.WEATHER -> R.string.phone_sum_weather
    SummaryItem.TRAFFIC -> R.string.phone_sum_traffic_keyless
    SummaryItem.CAR_CONNECTION -> R.string.phone_sum_car
}

private fun summaryIcon(item: SummaryItem): ImageVector = when (item) {
    SummaryItem.LANGUAGE -> PhoneIcons.Language
    SummaryItem.ANDROID_AUTO -> InnovaIcons.Car
    SummaryItem.AA_ALL_SCREENS -> PhoneIcons.Apps
    SummaryItem.GOOGLE_MAPS -> PhoneIcons.Map
    SummaryItem.NOTIFICATIONS -> PhoneIcons.Notifications
    SummaryItem.LOCATION -> InnovaIcons.Places
    SummaryItem.SPOTIFY -> InnovaIcons.Spotify
    SummaryItem.FUEL -> InnovaIcons.Fuel
    SummaryItem.WEATHER -> InnovaIcons.Weather
    SummaryItem.TRAFFIC -> InnovaIcons.Traffic
    SummaryItem.CAR_CONNECTION -> PhoneIcons.CarConnection
}

private fun summaryHint(e: SummaryEntry): Int? = when {
    e.readiness == Readiness.READY -> null
    e.item == SummaryItem.ANDROID_AUTO || e.item == SummaryItem.GOOGLE_MAPS -> R.string.phone_sum_hint_install
    e.item == SummaryItem.LOCATION || e.item == SummaryItem.WEATHER -> R.string.phone_sum_hint_location
    e.item == SummaryItem.AA_ALL_SCREENS -> R.string.phone_v3_sum_hint_all_screens
    e.item == SummaryItem.NOTIFICATIONS -> R.string.phone_sum_hint_notifications
    e.item == SummaryItem.SPOTIFY -> R.string.phone_sum_hint_optional
    e.item == SummaryItem.TRAFFIC -> R.string.phone_sum_hint_maps
    e.item == SummaryItem.CAR_CONNECTION -> R.string.phone_sum_hint_car
    else -> null
}

private fun LazyListScope.summaryStep(state: OnboardingUiState) {
    val entries = state.summary
    val needs = entries.count { it.readiness == Readiness.ACTION_NEEDED }
    item(key = "headline") {
        AlertCard(
            if (needs == 0) InnovaIcons.Success else InnovaIcons.Warning,
            if (needs == 0) stringResource(R.string.phone_sum_all_ready) else stringResource(R.string.phone_sum_needs_action, needs),
            if (needs == 0) AlertTone.SUCCESS else AlertTone.WARNING,
            body = stringResource(R.string.phone_sum_body),
        )
    }
    item(key = "list") {
        SettingsGroup(null) {
            entries.forEachIndexed { i, e ->
                if (i > 0) GroupDivider()
                ListRow(
                    title = stringResource(summaryTitle(e.item)),
                    subtitle = summaryHint(e)?.let { stringResource(it) },
                    leading = { RowIcon(summaryIcon(e.item)) },
                    trailingContent = {
                        StatusPill(
                            stringResource(
                                when (e.readiness) {
                                    Readiness.READY -> R.string.phone_ready
                                    Readiness.OPTIONAL -> R.string.phone_optional
                                    Readiness.ACTION_NEEDED -> R.string.phone_action_needed
                                },
                            ),
                            when (e.readiness) {
                                Readiness.READY -> AlertTone.SUCCESS
                                Readiness.OPTIONAL -> AlertTone.INFO
                                Readiness.ACTION_NEEDED -> AlertTone.WARNING
                            },
                        )
                    },
                    modifier = Modifier.testTag("summary_${e.item.name}"),
                )
            }
        }
    }
}
