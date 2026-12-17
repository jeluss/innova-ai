package com.innova.drive.ui.phone.onboarding

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.LocalGlass
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.MASK
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.spotifyStateLabel
import com.innova.drive.ui.phone.components.BrandMark
import com.innova.drive.ui.phone.components.ConfirmDeleteDialog
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.RowTextInset
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StepProgress
import com.innova.drive.ui.phone.components.TextActions
import com.innova.drive.ui.phone.components.enterMotion
import com.innova.drive.ui.phone.keys.KeySheet
import com.innova.drive.ui.phone.keys.KeyStatus
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.settings.SettingsChoiceRow
import com.innova.drive.ui.phone.settings.SettingsRow
import com.innova.drive.ui.phone.settings.SupportedLanguages
import com.innova.drive.ui.phone.video.MediaIntents

/** Side effects the wizard needs from the platform; the route wires real ones, tests pass no-ops. */
class OnboardingPlatformActions(
    val requestPermissions: (List<String>) -> Unit,
    val openAppSettings: () -> Unit,
    val openApp: (String) -> Unit,
    val openAndroidAutoSettings: () -> AaSettingsOutcome = { AaSettingsOutcome.FAILED },
    val openNotificationAccess: () -> Unit = {},
    /** RECORD_AUDIO state (voice search on the car screen). */
    val microphoneGranted: () -> Boolean = { false },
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
            microphoneGranted = {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            },
        ),
    )
}

/**
 * First-run wizard. Each step: thin progress + "Adım n / N", one title, one short line, the step's rows and its
 * one action; Geri on the left and İleri / Atla / Başla on the right of the bottom bar, always in the same place.
 */
@Composable
fun OnboardingFlow(viewModel: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, platform) { viewModel.attachMicrophoneCheck(platform.microphoneGranted) }
    BackHandler(enabled = !state.isFirst) { viewModel.back() }
    val step = state.step
    val listState = rememberLazyListState()
    LaunchedEffect(step) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize().background(if (LocalGlass.current) Color.Transparent else InnovaTheme.colors.background)) {
        Box(Modifier.fillMaxWidth().weight(1f).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxSize().testTag("onboarding_list"),
                contentPadding = PaddingValues(start = PhoneTheme.gutter, end = PhoneTheme.gutter, bottom = InnovaTheme.spacing.xl),
            ) {
                item(key = "header_$step") { StepHeader(state) }
                when (step) {
                    OnboardingStep.WELCOME -> welcomeStep(state, viewModel)
                    OnboardingStep.PERMISSIONS -> permissionsStep(state, viewModel, platform)
                    OnboardingStep.ANDROID_AUTO -> androidAutoStep(state, platform)
                    OnboardingStep.MEDIA -> mediaStep(state, viewModel, platform)
                    OnboardingStep.DONE -> doneStep(state, viewModel)
                }
            }
        }
        BottomBar(state, onBack = viewModel::back, onNext = viewModel::next, onFinish = viewModel::finish)
    }
}

private fun stepTitle(step: OnboardingStep): Int = when (step) {
    OnboardingStep.WELCOME -> R.string.phone_ob_language_title
    OnboardingStep.PERMISSIONS -> R.string.phone_ob_perm_title
    OnboardingStep.ANDROID_AUTO -> R.string.phone_ob_aa_title
    OnboardingStep.MEDIA -> R.string.phone_ob_media_title
    OnboardingStep.DONE -> R.string.phone_ob_summary_title
}

@Composable
private fun stepLine(state: OnboardingUiState): String = when (state.step) {
    OnboardingStep.WELCOME -> stringResource(R.string.phone_ob_language_sub)
    OnboardingStep.PERMISSIONS -> stringResource(R.string.phone_ob_perm_line)
    OnboardingStep.ANDROID_AUTO -> stringResource(R.string.phone_ob_aa_sub)
    OnboardingStep.MEDIA -> stringResource(R.string.phone_ob_media_line)
    OnboardingStep.DONE -> {
        val needs = state.summary.count { it.readiness == Readiness.ACTION_NEEDED }
        if (needs == 0) stringResource(R.string.phone_sum_all_ready) else stringResource(R.string.phone_sum_needs_action, needs)
    }
}

@Composable
private fun StepHeader(state: OnboardingUiState) {
    val colors = InnovaTheme.colors
    val total = OnboardingStep.entries.size
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = InnovaTheme.spacing.l, bottom = InnovaTheme.spacing.xl)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepProgress(state.step.ordinal, total, Modifier.weight(1f))
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Text(
                stringResource(R.string.phone_onboarding_step_of, state.step.ordinal + 1, total),
                style = PhoneTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                color = colors.textSecondary,
                modifier = Modifier.testTag("onboarding_step"),
            )
        }
        Spacer(Modifier.height(if (state.step == OnboardingStep.WELCOME) 40.dp else 48.dp))
        if (state.step == OnboardingStep.WELCOME) {
            BrandMark(Modifier.size(44.dp).testTag("brand_mark"))
            Spacer(Modifier.height(InnovaTheme.spacing.xl))
        }
        Text(
            stringResource(stepTitle(state.step)),
            style = PhoneTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() }.testTag("onboarding_title"),
        )
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        Text(
            stepLine(state),
            style = PhoneTheme.typography.body,
            color = colors.textSecondary,
            modifier = Modifier.testTag("onboarding_line"),
        )
    }
}

/** Geri left; İleri (done), Atla (the step's own action is still open) or Başla (last) right — fixed positions. */
@Composable
private fun BottomBar(state: OnboardingUiState, onBack: () -> Unit, onNext: () -> Unit, onFinish: () -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .widthIn(max = PhoneContentMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = PhoneTheme.gutter, vertical = InnovaTheme.spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!state.isFirst) {
                QuietButton(stringResource(R.string.phone_back), onBack, icon = InnovaIcons.Back, modifier = Modifier.testTag("onboarding_back"))
            }
            Spacer(Modifier.weight(1f))
            val actionModifier = Modifier.widthIn(min = 140.dp)
            when {
                state.isLast -> PrimaryButton(stringResource(R.string.phone_ob_finish), onFinish, modifier = actionModifier.testTag("onboarding_finish"))
                // While the step's own action is still open, that action is the one filled button on screen.
                state.stepPending -> SecondaryButton(stringResource(R.string.phone_ob_skip_step), onNext, modifier = actionModifier.testTag("onboarding_next"))
                else -> PrimaryButton(stringResource(R.string.phone_ob_next), onNext, modifier = actionModifier.testTag("onboarding_next"))
            }
        }
    }
}

// ------------------------------------------------------------------ shared rows

/** A live status value: "İzin verildi" / "Bağlı" / "Yüklü" in success, the negative in tertiary. */
@Composable
private fun StatusRow(title: String, icon: ImageVector, ok: Boolean, okText: String, notText: String, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    SettingsRow(
        title,
        icon = icon,
        value = if (ok) okText else notText,
        valueColor = if (ok) colors.success else colors.textTertiary,
        // Title and state are read as one item ("Konum, İzin verildi").
        modifier = modifier.semantics(mergeDescendants = true) {},
    )
}

@Composable
private fun PermissionRow(title: String, icon: ImageVector, granted: Boolean, tag: String) = StatusRow(
    title,
    icon,
    granted,
    stringResource(R.string.phone_ob_granted),
    stringResource(R.string.phone_ob_denied),
    Modifier.testTag(tag),
)

/** Installed → "Yüklü"; missing → accent "Yükle" and the row opens the store. */
@Composable
private fun AppRow(title: String, icon: ImageVector, app: InstalledApp?, tag: String, onInstall: () -> Unit) {
    SettingsRow(
        title,
        icon = icon,
        value = stringResource(if (app != null) R.string.phone_ob_installed else R.string.phone_install),
        valueColor = if (app != null) InnovaTheme.colors.success else InnovaTheme.colors.primary,
        showChevron = false,
        onClick = if (app != null) null else onInstall,
        modifier = Modifier.testTag(tag),
    )
}

private fun LazyListScope.gap() = item { Spacer(Modifier.height(InnovaTheme.spacing.l)) }

// ------------------------------------------------------------------ steps

private fun LazyListScope.welcomeStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    item(key = "lang") {
        val current = state.settings?.languageTag?.take(2) ?: "tr"
        SettingsGroup(null, Modifier.enterMotion(0)) {
            SupportedLanguages.forEachIndexed { i, (tag, label) ->
                if (i > 0) GroupDivider(0.dp)
                SettingsChoiceRow(
                    stringResource(label),
                    selected = current == tag,
                    onClick = { vm.setLanguage(tag) },
                    modifier = Modifier.testTag("lang_$tag"),
                )
            }
        }
    }
}

private fun LazyListScope.permissionsStep(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val env = state.environment
    item(key = "perms") {
        SettingsGroup(null, Modifier.enterMotion(0)) {
            PermissionRow(stringResource(R.string.phone_perm_location), InnovaIcons.Places, env.anyLocation, "perm_location")
            if (env.notificationsApply) {
                GroupDivider()
                PermissionRow(stringResource(R.string.phone_perm_notifications), PhoneIcons.Notifications, env.notificationsGranted, "perm_notifications")
            }
            GroupDivider()
            PermissionRow(stringResource(R.string.phone_ob_mic), InnovaIcons.Mic, env.microphone, "perm_microphone")
        }
    }
    if (!state.permissionsComplete) {
        gap()
        item(key = "action") {
            if (!state.permissionsRequested) {
                PrimaryButton(
                    stringResource(R.string.phone_perm_grant),
                    { platform.requestPermissions(vm.permissionNamesToRequest()) },
                    modifier = Modifier.fillMaxWidth().testTag("grant_permissions"),
                )
            } else {
                // The system dialog is shown once; after a denial only the app's settings page can change it.
                SecondaryButton(
                    stringResource(R.string.phone_open_app_settings),
                    platform.openAppSettings,
                    icon = InnovaIcons.OpenExternal,
                    modifier = Modifier.fillMaxWidth().testTag("open_app_settings"),
                )
            }
        }
    }
}

private fun LazyListScope.androidAutoStep(state: OnboardingUiState, platform: OnboardingPlatformActions) {
    val env = state.environment
    item(key = "aa") {
        SettingsGroup(null, Modifier.enterMotion(0)) {
            StatusRow(
                stringResource(R.string.phone_ob_car),
                InnovaIcons.Car,
                state.carConnected,
                stringResource(R.string.phone_ob_connected),
                stringResource(R.string.phone_ob_not_connected),
                Modifier.testTag("car_status"),
            )
            GroupDivider()
            AppRow(stringResource(R.string.phone_app_android_auto), PhoneIcons.CarConnection, env.androidAuto, "app_android_auto") { platform.openApp(KnownPackages.ANDROID_AUTO) }
            GroupDivider()
            AppRow(stringResource(R.string.phone_app_google_maps), PhoneIcons.Map, env.googleMaps, "app_google_maps") { platform.openApp(KnownPackages.GOOGLE_MAPS) }
        }
    }
    // Play Store installs never need Android Auto's "Unknown sources" switch.
    if (!env.fromPlayStore) {
        item(key = "unknown_sources") { UnknownSourcesGroup(env.androidAuto != null, platform.openAndroidAutoSettings) }
    }
}

/** Android Auto → developer settings → "Bilinmeyen kaynaklar": one row that opens AA, the steps on demand. */
@Composable
private fun UnknownSourcesGroup(aaInstalled: Boolean, onOpen: () -> AaSettingsOutcome) {
    val colors = InnovaTheme.colors
    var outcome by rememberSaveable { mutableStateOf<AaSettingsOutcome?>(null) }
    var showSteps by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("unknown_sources")) {
        SettingsGroup(stringResource(R.string.phone_ob_unknown_sources)) {
            SettingsRow(
                stringResource(if (aaInstalled) R.string.phone_v3_aa_open_settings else R.string.phone_v3_aa_install),
                icon = InnovaIcons.OpenExternal,
                onClick = { outcome = onOpen() },
                modifier = Modifier.testTag("open_aa_settings"),
            )
            val hint = when (outcome) {
                AaSettingsOutcome.APP_INFO -> R.string.phone_v3_aa_outcome_app_info to colors.textSecondary
                AaSettingsOutcome.FAILED -> R.string.phone_v3_aa_outcome_failed to colors.warning
                else -> null
            }
            if (hint != null) {
                Text(
                    stringResource(hint.first),
                    style = PhoneTheme.typography.caption,
                    color = hint.second,
                    modifier = Modifier.padding(start = RowTextInset, bottom = InnovaTheme.spacing.m).testTag("aa_outcome"),
                )
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        TextActions {
            GhostButton(
                stringResource(if (showSteps) R.string.phone_ob_how_hide else R.string.phone_ob_how),
                { showSteps = !showSteps },
                modifier = Modifier.testTag("aa_steps_toggle"),
            )
        }
        if (showSteps) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            NumberedSteps(stringArrayResource(R.array.phone_v3_steps_unknown_sources).toList(), Modifier.testTag("aa_steps"))
        }
    }
}

private fun LazyListScope.mediaStep(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val granted = state.mediaAccess == MediaSessionAccess.GRANTED
    item(key = "control") {
        SettingsGroup(null, Modifier.enterMotion(0)) {
            PermissionRow(stringResource(R.string.phone_ob_media_control), PhoneIcons.Notifications, granted, "ob_media_access")
        }
    }
    if (!granted) {
        gap()
        item(key = "access") {
            PrimaryButton(
                stringResource(R.string.phone_ext_open_settings),
                platform.openNotificationAccess,
                modifier = Modifier.fillMaxWidth().testTag("ob_open_media_access"),
            )
        }
    }
    item(key = "spotify") { SpotifyGroup(state, vm, platform) }
}

/** Spotify app, client id (the Ayarlar key sheet) and — once a client id is stored — the live connection. */
@Composable
private fun SpotifyGroup(state: OnboardingUiState, vm: OnboardingViewModel, platform: OnboardingPlatformActions) {
    val colors = InnovaTheme.colors
    val key = SecretKey.SPOTIFY_CLIENT_ID
    val configured = key in state.configuredKeys
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = InnovaTheme.spacing.s)) {
        SettingsGroup(stringResource(R.string.phone_ob_spotify_group)) {
            AppRow(stringResource(R.string.phone_app_spotify), InnovaIcons.Spotify, state.environment.spotifyApp, "app_spotify") { platform.openApp(KnownPackages.SPOTIFY) }
            GroupDivider()
            SettingsRow(
                stringResource(R.string.phone_key_spotify),
                icon = InnovaIcons.Key,
                trailing = {
                    Text(
                        when {
                            !configured -> stringResource(R.string.phone_key_missing)
                            state.spotifyTail != null -> "$MASK ${state.spotifyTail}"
                            else -> MASK
                        },
                        style = PhoneTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (configured) colors.textSecondary else colors.textTertiary,
                        maxLines = 1,
                        modifier = Modifier.testTag("ob_client_id_value"),
                    )
                },
                onClick = { sheetOpen = true },
                modifier = Modifier.testTag("ob_spotify_client_id"),
            )
            if (configured) {
                GroupDivider()
                SpotifyConnectionRow(state, vm)
            }
        }
    }
    if (sheetOpen) {
        KeySheet(
            key = key,
            status = KeyStatus(configured, state.spotifyTail),
            saving = false,
            onSave = { vm.saveSecret(key, it) },
            onClear = {
                sheetOpen = false
                confirmClear = true
            },
            onDismiss = { sheetOpen = false },
        )
    }
    if (confirmClear) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_key_clear_title, stringResource(R.string.phone_key_spotify)),
            body = stringResource(R.string.phone_key_clear_body),
            confirmText = stringResource(R.string.phone_delete),
            onConfirm = {
                vm.clearSecret(key)
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun SpotifyConnectionRow(state: OnboardingUiState, vm: OnboardingViewModel) {
    val colors = InnovaTheme.colors
    val test = state.spotifyTest
    val connected = state.spotifyConnection == SpotifyConnectionState.CONNECTED
    val busy = test == ActionState.Running || state.spotifyConnection == SpotifyConnectionState.CONNECTING
    val appMissing = state.environment.spotifyApp == null
    SettingsRow(
        stringResource(R.string.phone_set_spotify_connection),
        value = spotifyStateLabel(state.spotifyConnection),
        valueColor = if (connected) colors.success else null,
        icon = InnovaIcons.Spotify,
        trailing = if (busy) {
            { CircularProgressIndicator(Modifier.size(18.dp), color = colors.primary, strokeWidth = 2.dp, trackColor = Color.Transparent) }
        } else {
            null
        },
        enabled = !busy && !appMissing,
        onClick = if (connected) null else vm::connectSpotify,
        modifier = Modifier.testTag("spotify_test"),
    )
    if (test is ActionState.Failed) {
        Text(
            appErrorMessage(test.error),
            style = PhoneTheme.typography.caption,
            color = colors.warning,
            modifier = Modifier.padding(start = RowTextInset, bottom = InnovaTheme.spacing.s).testTag("spotify_error"),
        )
    }
}

private fun summaryTitle(item: SummaryItem): Int = when (item) {
    SummaryItem.ANDROID_AUTO -> R.string.phone_app_android_auto
    SummaryItem.AA_ALL_SCREENS -> R.string.phone_ob_unknown_sources
    SummaryItem.GOOGLE_MAPS -> R.string.phone_app_google_maps
    SummaryItem.LOCATION -> R.string.phone_perm_location
    SummaryItem.NOTIFICATIONS -> R.string.phone_perm_notifications
    SummaryItem.MICROPHONE -> R.string.phone_ob_mic
    SummaryItem.MEDIA_CONTROL -> R.string.phone_ob_media_control
    SummaryItem.CAR_CONNECTION -> R.string.phone_ob_car
}

private fun summaryIcon(item: SummaryItem): ImageVector = when (item) {
    SummaryItem.ANDROID_AUTO -> PhoneIcons.CarConnection
    SummaryItem.AA_ALL_SCREENS -> PhoneIcons.Apps
    SummaryItem.GOOGLE_MAPS -> PhoneIcons.Map
    SummaryItem.LOCATION -> InnovaIcons.Places
    SummaryItem.NOTIFICATIONS -> PhoneIcons.Notifications
    SummaryItem.MICROPHONE -> InnovaIcons.Mic
    SummaryItem.MEDIA_CONTROL -> InnovaIcons.Spotify
    SummaryItem.CAR_CONNECTION -> InnovaIcons.Car
}

/** The state each summary row reports — what is true now, not a category name. */
private fun summaryValue(e: SummaryEntry): Int {
    val ready = e.readiness == Readiness.READY
    return when (e.item) {
        SummaryItem.ANDROID_AUTO, SummaryItem.GOOGLE_MAPS -> if (ready) R.string.phone_ob_installed else R.string.phone_ob_not_installed
        // The phone cannot read Android Auto's developer switch.
        SummaryItem.AA_ALL_SCREENS -> R.string.phone_ob_check
        SummaryItem.LOCATION, SummaryItem.NOTIFICATIONS, SummaryItem.MICROPHONE, SummaryItem.MEDIA_CONTROL ->
            if (ready) R.string.phone_ob_granted else R.string.phone_ob_denied
        SummaryItem.CAR_CONNECTION -> if (ready) R.string.phone_ob_connected else R.string.phone_ob_not_connected
    }
}

private fun LazyListScope.doneStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    item(key = "summary") {
        val colors = InnovaTheme.colors
        SettingsGroup(null, Modifier.enterMotion(0).testTag("summary_list")) {
            state.summary.forEachIndexed { i, e ->
                if (i > 0) GroupDivider()
                SettingsRow(
                    stringResource(summaryTitle(e.item)),
                    icon = summaryIcon(e.item),
                    value = stringResource(summaryValue(e)),
                    valueColor = when (e.readiness) {
                        Readiness.READY -> colors.success
                        Readiness.ACTION_NEEDED -> colors.warning
                        Readiness.OPTIONAL -> colors.textTertiary
                    },
                    // Not ready → back to the step that fixes it.
                    onClick = if (e.readiness == Readiness.READY) null else ({ vm.goTo(e.item.step().ordinal) }),
                    modifier = Modifier.testTag("summary_${e.item.name}"),
                )
            }
        }
    }
}
