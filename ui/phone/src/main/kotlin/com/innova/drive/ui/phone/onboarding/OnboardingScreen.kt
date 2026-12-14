package com.innova.drive.ui.phone.onboarding

import com.innova.drive.ui.phone.components.BrandSplash
import com.innova.drive.core.design.components.LocalGlass
import com.innova.drive.ui.phone.components.TextActions
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.PhoneTheme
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.core.design.components.InnovaWordmark
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.compat.UnknownSourcesCard
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.HeroHeader
import com.innova.drive.ui.phone.components.HeroPanel
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.StepProgress
import com.innova.drive.ui.phone.components.enterMotion
import com.innova.drive.ui.phone.keys.KeyValidation
import com.innova.drive.ui.phone.keys.validationMessage
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.settings.SupportedLanguages
import com.innova.drive.ui.phone.video.MediaIntents

/** Side effects the wizard needs from the platform; the route wires real ones, tests pass no-ops. */
class OnboardingPlatformActions(
    val requestPermissions: (List<String>) -> Unit,
    val openAppSettings: () -> Unit,
    val openApp: (String) -> Unit,
    val openAndroidAutoSettings: () -> AaSettingsOutcome = { AaSettingsOutcome.FAILED },
    val openNotificationAccess: () -> Unit = {},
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
            openNotificationAccess = { MediaIntents.notificationAccessSettings(context, viewModel.listenerComponent) },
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

    Column(Modifier.fillMaxSize().background(if (LocalGlass.current) androidx.compose.ui.graphics.Color.Transparent else InnovaTheme.colors.background)) {
        Box(Modifier.fillMaxWidth().weight(1f).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxSize().testTag("onboarding_list"),
                contentPadding = PaddingValues(start = PhoneTheme.gutter, end = PhoneTheme.gutter, bottom = InnovaTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
            ) {
                if (step == OnboardingStep.WELCOME) {
                    item(key = "brand") { BrandSplash(stringResource(R.string.phone_brand_tagline)) }
                }
                item(key = "header") { StepHeader(step, total) }
                when (step) {
                    OnboardingStep.WELCOME -> welcomeStep(state, viewModel)
                    OnboardingStep.PERMISSIONS -> permissionsStep(state, viewModel, platform)
                    OnboardingStep.ANDROID_AUTO -> androidAutoStep(state, platform)
                    OnboardingStep.MEDIA -> mediaStep(state, viewModel, platform)
                    OnboardingStep.DONE -> doneStep(state)
                }
            }
        }
        Footer(state, onBack = viewModel::back, onNext = viewModel::next, onFinish = viewModel::finish)
    }
}

private fun stepTitle(step: OnboardingStep): Int = when (step) {
    OnboardingStep.WELCOME -> R.string.phone_ob_language_title
    OnboardingStep.PERMISSIONS -> R.string.phone_ob_perm_title
    OnboardingStep.ANDROID_AUTO -> R.string.phone_ob_aa_title
    OnboardingStep.MEDIA -> R.string.phone_ob_media_title
    OnboardingStep.DONE -> R.string.phone_ob_summary_title
}

private fun stepSubtitle(step: OnboardingStep): Int = when (step) {
    OnboardingStep.WELCOME -> R.string.phone_ob_language_sub
    OnboardingStep.PERMISSIONS -> R.string.phone_ob_perm_sub
    OnboardingStep.ANDROID_AUTO -> R.string.phone_ob_aa_sub
    OnboardingStep.MEDIA -> R.string.phone_ob_media_sub
    OnboardingStep.DONE -> R.string.phone_ob_summary_sub
}

/** Steps the user may leave without completing anything ("Şimdilik atla" instead of "Devam"). */
private fun skippable(state: OnboardingUiState): Boolean = when (state.step) {
    OnboardingStep.PERMISSIONS -> !(state.environment.anyLocation && (!state.environment.notificationsApply || state.environment.notificationsGranted))
    OnboardingStep.MEDIA -> state.mediaAccess != MediaSessionAccess.GRANTED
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
                style = PhoneTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                color = colors.textSecondary,
                modifier = Modifier.testTag("onboarding_step"),
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        StepProgress(step.ordinal, total)
        Spacer(Modifier.height(InnovaTheme.spacing.xl))
        Text(
            stringResource(stepTitle(step)),
            style = PhoneTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() }.testTag("onboarding_title"),
        )
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        Text(stringResource(stepSubtitle(step)), style = PhoneTheme.typography.body, color = colors.textSecondary)
        Spacer(Modifier.height(InnovaTheme.spacing.s))
    }
}

@Composable
private fun Footer(state: OnboardingUiState, onBack: () -> Unit, onNext: () -> Unit, onFinish: () -> Unit) {
    val colors = InnovaTheme.colors
    Column(Modifier.fillMaxWidth().background(if (LocalGlass.current) com.innova.drive.core.design.components.glassStyle.fillStrong else colors.background)) {
        com.innova.drive.ui.phone.components.PhoneHairline()
        Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxWidth().padding(horizontal = PhoneTheme.gutter, vertical = InnovaTheme.spacing.l),
                horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
            ) {
                if (!state.isFirst) {
                    QuietButton(stringResource(R.string.phone_back), onBack, icon = InnovaIcons.Back, modifier = Modifier.weight(1f).testTag("onboarding_back"))
                }
                when {
                    state.isLast -> PrimaryButton(stringResource(R.string.phone_ob_finish), onFinish, icon = InnovaIcons.Success, modifier = Modifier.weight(1.4f).testTag("onboarding_finish"))
                    // While the step's own action is still open, that action is the one filled button; skipping is secondary.
                    skippable(state) -> SecondaryButton(stringResource(R.string.phone_ob_skip), onNext, modifier = Modifier.weight(1.4f).testTag("onboarding_next"))
                    else -> PrimaryButton(stringResource(R.string.phone_next), onNext, modifier = Modifier.weight(1.4f).testTag("onboarding_next"))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ steps

private fun LazyListScope.welcomeStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    item(key = "lang") {
        val current = state.settings?.languageTag?.take(2) ?: "tr"
        SettingsGroup(null, Modifier.enterMotion(0)) {
            SupportedLanguages.forEachIndexed { i, (tag, label) ->
                if (i > 0) GroupDivider()
                PhoneRow(
                    stringResource(label),
                    icon = PhoneIcons.Language,
                    trailing = if (current == tag) {
                        { StatusPill(stringResource(R.string.phone_ob_selected), AlertTone.SUCCESS) }
                    } else {
                        null
                    },
                    onClick = { vm.setLanguage(tag) },
                    modifier = Modifier.testTag("lang_$tag"),
                )
            }
        }
    }
}

@Composable
private fun StatusLine(granted: Boolean, applies: Boolean = true) {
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

private fun LazyListScope.permissionsStep(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val env = state.environment
    item(key = "perms") {
        SettingsGroup(null, Modifier.enterMotion(0)) {
            PhoneRow(
                stringResource(R.string.phone_perm_location),
                subtitle = stringResource(R.string.phone_perm_location_why),
                icon = InnovaIcons.Places,
                trailing = { StatusLine(env.anyLocation) },
            )
            GroupDivider()
            PhoneRow(
                stringResource(R.string.phone_perm_notifications),
                subtitle = stringResource(R.string.phone_perm_notifications_why),
                icon = PhoneIcons.Notifications,
                trailing = { StatusLine(env.notificationsGranted, env.notificationsApply) },
            )
        }
    }
    item(key = "action") { PermissionAction(state, vm, platform) }
}

@Composable
private fun PermissionAction(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val missing = vm.permissionsToRequest()
    when {
        missing.isEmpty() -> Unit
        !state.permissionsRequested -> PrimaryButton(
            stringResource(R.string.phone_perm_grant),
            { platform.requestPermissions(missing.map { it.manifestName }) },
            icon = InnovaIcons.Success,
            modifier = Modifier.fillMaxWidth().testTag("grant_permissions"),
        )
        else -> SecondaryButton(
            stringResource(R.string.phone_open_app_settings),
            platform.openAppSettings,
            icon = InnovaIcons.Settings,
            modifier = Modifier.fillMaxWidth().testTag("open_app_settings"),
        )
    }
}

@Composable
private fun AppRow(icon: ImageVector, name: String, app: InstalledApp?, onInstall: () -> Unit) {
    PhoneRow(
        name,
        subtitle = app?.versionName,
        icon = icon,
        trailing = {
            if (app != null) {
                StatusPill(stringResource(R.string.phone_ready), AlertTone.SUCCESS)
            } else {
                GhostButton(stringResource(R.string.phone_install), onInstall)
            }
        },
    )
}

private fun LazyListScope.androidAutoStep(state: OnboardingUiState, platform: OnboardingPlatformActions) {
    val env = state.environment
    item(key = "car") {
        val connected = state.carConnected
        HeroPanel(Modifier.enterMotion(0).testTag("car_status"), accent = if (connected) InnovaTheme.colors.success else InnovaTheme.colors.primary) {
            HeroHeader(
                icon = InnovaIcons.Car,
                tone = if (connected) AlertTone.SUCCESS else AlertTone.INFO,
                eyebrow = stringResource(R.string.phone_aa_connection),
                title = stringResource(if (connected) R.string.phone_car_connected else R.string.phone_car_not_connected),
                trailing = {
                    StatusPill(
                        stringResource(if (connected) R.string.phone_status_live else R.string.phone_status_waiting),
                        if (connected) AlertTone.SUCCESS else AlertTone.INFO,
                    )
                },
            )
        }
    }
    item(key = "apps") {
        SettingsGroup(null) {
            AppRow(InnovaIcons.Car, stringResource(R.string.phone_app_android_auto), env.androidAuto) { platform.openApp(KnownPackages.ANDROID_AUTO) }
            GroupDivider()
            AppRow(PhoneIcons.Map, stringResource(R.string.phone_app_google_maps), env.googleMaps) { platform.openApp(KnownPackages.GOOGLE_MAPS) }
        }
    }
    if (!env.fromPlayStore) {
        item(key = "unknown_sources") { UnknownSourcesCard(env.androidAuto != null, platform.openAndroidAutoSettings) }
    }
}

private fun LazyListScope.mediaStep(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val granted = state.mediaAccess == MediaSessionAccess.GRANTED
    item(key = "media") {
        SettingsGroup(null, Modifier.enterMotion(0)) {
            AppRow(InnovaIcons.Spotify, stringResource(R.string.phone_app_spotify), state.environment.spotifyApp) { platform.openApp(KnownPackages.SPOTIFY) }
            GroupDivider()
            PhoneRow(
                stringResource(R.string.phone_ob_media_control),
                subtitle = stringResource(R.string.phone_ob_media_control_sub),
                icon = PhoneIcons.Notifications,
                trailing = { StatusLine(granted) },
                onClick = if (granted) null else platform.openNotificationAccess,
                modifier = Modifier.testTag("ob_media_access"),
            )
        }
    }
    if (!granted) {
        item(key = "access") {
            PrimaryButton(
                stringResource(R.string.phone_ext_open_settings),
                platform.openNotificationAccess,
                icon = PhoneIcons.Notifications,
                modifier = Modifier.fillMaxWidth().testTag("ob_open_media_access"),
            )
        }
    }
    item(key = "spotify_advanced") { SpotifyAdvancedEntry(state, vm, SecretKey.SPOTIFY_CLIENT_ID in state.configuredKeys) }
}

/** Optional Spotify client-id entry, collapsed unless a value is already configured. */
@Composable
private fun SpotifyAdvancedEntry(state: OnboardingUiState, vm: OnboardingViewModel, configured: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (!configured && !expanded) {
        TextActions {
            GhostButton(
                stringResource(R.string.phone_ob_spotify_advanced),
                { expanded = true },
                icon = InnovaIcons.Key,
                modifier = Modifier.testTag("ob_spotify_advanced"),
            )
        }
        return
    }
    Column {
        if (!configured) {
            TextActions { GhostButton(stringResource(R.string.phone_ob_spotify_advanced_hide), { expanded = false }, modifier = Modifier.testTag("ob_spotify_advanced_hide")) }
            Spacer(Modifier.height(InnovaTheme.spacing.s))
        }
        SpotifyEntryPanel(state, vm, configured)
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Panel(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.phone_key_show_steps), style = PhoneTheme.typography.label, color = InnovaTheme.colors.textSecondary)
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            NumberedSteps(stringArrayResource(R.array.phone_steps_spotify).toList())
        }
    }
}

@Composable
private fun SpotifyEntryPanel(state: OnboardingUiState, vm: OnboardingViewModel, configured: Boolean) {
    Panel(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.phone_key_spotify), style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        SecretEntry(SecretKey.SPOTIFY_CLIENT_ID, configured, state.savedKey == SecretKey.SPOTIFY_CLIENT_ID) { vm.saveSecret(SecretKey.SPOTIFY_CLIENT_ID, it) }
        if (configured) {
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            val test = state.spotifyTest
            SecondaryButton(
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

/** Masked secret entry. Typed text is never saved to instance state. */
@Composable
private fun SecretEntry(key: SecretKey, configured: Boolean, saved: Boolean, onSave: (String) -> KeyValidation) {
    var input by remember(key) { mutableStateOf("") }
    var error by remember(key) { mutableStateOf<KeyValidation?>(null) }
    var editing by rememberSaveable(key.name, configured) { mutableStateOf(!configured) }
    if (configured && !editing) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(stringResource(R.string.phone_key_configured), AlertTone.SUCCESS)
            Spacer(Modifier.weight(1f))
            GhostButton(stringResource(R.string.phone_key_change), { editing = true })
        }
        if (saved) Text(stringResource(R.string.phone_ob_key_saved), style = PhoneTheme.typography.caption, color = InnovaTheme.colors.success)
    } else {
        InnovaTextField(
            input,
            {
                input = it
                error = null
            },
            label = stringResource(R.string.phone_key_input_label, stringResource(R.string.phone_key_spotify)),
            placeholder = stringResource(R.string.phone_key_input_placeholder),
            masked = true,
            error = error?.let { validationMessage(it) },
            testTag = "ob_input_${key.name}",
        )
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        SecondaryButton(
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

@Composable
private fun ResultLine(text: String, tone: AlertTone) {
    Text(text, style = PhoneTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = tone.color(), modifier = Modifier.padding(top = InnovaTheme.spacing.s))
}

private fun summaryTitle(item: SummaryItem): Int = when (item) {
    SummaryItem.ANDROID_AUTO -> R.string.phone_app_android_auto
    SummaryItem.AA_ALL_SCREENS -> R.string.phone_v3_sum_all_screens
    SummaryItem.GOOGLE_MAPS -> R.string.phone_app_google_maps
    SummaryItem.LOCATION -> R.string.phone_perm_location
    SummaryItem.NOTIFICATIONS -> R.string.phone_perm_notifications
    SummaryItem.MEDIA_CONTROL -> R.string.phone_ob_media_control
    SummaryItem.CAR_CONNECTION -> R.string.phone_sum_car
}

private fun summaryIcon(item: SummaryItem): ImageVector = when (item) {
    SummaryItem.ANDROID_AUTO -> InnovaIcons.Car
    SummaryItem.AA_ALL_SCREENS -> PhoneIcons.Apps
    SummaryItem.GOOGLE_MAPS -> PhoneIcons.Map
    SummaryItem.LOCATION -> InnovaIcons.Places
    SummaryItem.NOTIFICATIONS -> PhoneIcons.Notifications
    SummaryItem.MEDIA_CONTROL -> InnovaIcons.Spotify
    SummaryItem.CAR_CONNECTION -> PhoneIcons.CarConnection
}

private fun LazyListScope.doneStep(state: OnboardingUiState) {
    val entries = state.summary
    val needs = entries.count { it.readiness == Readiness.ACTION_NEEDED }
    item(key = "headline") {
        HeroPanel(Modifier.enterMotion(0).testTag("summary_headline"), accent = if (needs == 0) InnovaTheme.colors.success else InnovaTheme.colors.warning) {
            HeroHeader(
                icon = if (needs == 0) InnovaIcons.Success else InnovaIcons.Warning,
                tone = if (needs == 0) AlertTone.SUCCESS else AlertTone.WARNING,
                eyebrow = stringResource(R.string.phone_ob_summary_eyebrow),
                title = if (needs == 0) stringResource(R.string.phone_sum_all_ready) else stringResource(R.string.phone_sum_needs_action, needs),
            )
        }
    }
    item(key = "list") {
        SettingsGroup(null) {
            entries.forEachIndexed { i, e ->
                if (i > 0) GroupDivider()
                PhoneRow(
                    stringResource(summaryTitle(e.item)),
                    icon = summaryIcon(e.item),
                    trailing = {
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
