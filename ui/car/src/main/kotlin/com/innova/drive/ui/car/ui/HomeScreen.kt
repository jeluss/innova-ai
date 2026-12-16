package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.WordFitText

import com.innova.drive.core.design.components.glassPanel
import com.innova.drive.core.design.components.LocalGlass
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.background
import com.innova.drive.ui.car.playback.rememberSessionProgressReader
import com.innova.drive.ui.car.playback.rememberProgressReader
import com.innova.drive.ui.car.playback.rememberPlaybackMeta
import com.innova.drive.core.design.components.PriorityColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SpeedLimitSign
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.components.ThinProgressBar
import com.innova.drive.core.design.components.VerticalHairline
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.HomeMediaSource
import com.innova.drive.ui.car.playback.homeMediaSource
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.car.state.BestFuel
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.ExternalMediaState
import com.innova.drive.ui.car.state.MediaTab
import com.innova.drive.ui.car.state.SpeedSign
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Home (v4): one screen that never scrolls, nothing boxed. The media hero dominates the left; a 1 dp hairline
 * separates it from the glance column (speed limit when known, temperature, best fuel price as light tabular
 * numerals); one dock of inline icon + label shortcuts sits under a hairline.
 * Nothing is boxed or ellipsized: the dock shows as many shortcuts as fit and the rest live behind "Tümü"; the glance
 * column drops its least important lines when short ([PriorityColumn]); on the compact tier the speed limit moves to
 * the status row. Temperature is not repeated in the status bar on this screen.
 */
@Composable
internal fun HomeScreen(holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    val lock by rememberVideoLock(holders.safety)
    val videoAllowed = lock == null
    if (nav.allAppsOpen) {
        AllAppsScreen(allShortcuts(nav, videoAllowed))
        return
    }
    // Position-free: the ticking position only redraws the hero's progress line.
    val playbackState by playback.rememberPlaybackMeta()
    val externalAccess by holders.externalMedia.access.collectAsState()
    val externalPlayback by holders.externalMedia.playback.collectAsState()
    // The user may have granted notification access on the phone since the last visit.
    LaunchedEffect(Unit) { holders.externalMedia.refreshAccess() }
    val mediaSource = homeMediaSource(playbackState, externalPlayback)
    val weather by holders.weather.weather.collectAsState()
    val bestFuel by holders.home.bestFuel.collectAsState()
    val compact = InnovaTheme.sizes.compact
    // Compact tier: the frame shows the speed limit in the status row (and collects it there).
    val sign = if (compact) null else rememberSpeedSign(holders)
    val shortcuts = dockShortcuts(nav, videoAllowed)
    val glass = LocalGlass.current
    // v5: cards sit closer together; each is a glass panel with its own inner padding.
    val gap = if (glass) (if (compact) 8.dp else 16.dp) else GroupGap
    val cardPad = if (compact) 6.dp else 12.dp

    // Reduced to "guiding or not": the session itself (position every second) is read only by the guidance pane.
    val guiding by remember(holders) {
        holders.navigation.active.map { it != null }.distinctUntilChanged()
    }.collectAsState(initial = holders.navigation.active.value != null)

    BoxWithConstraints(Modifier.fillMaxSize().padding(ScreenPadding).testTag("home_root")) {
        RecompositionProbe("home")
        if (guiding) {
            HomeGuidanceLayout(
                state = holders.navigation,
                weather = weather,
                fuel = bestFuel,
                onRetryFuel = holders.home::refresh,
                nav = nav,
                shortcuts = shortcuts,
                media = { m ->
                    HomeMedia(
                        source = mediaSource,
                        own = playbackState,
                        playback = playback,
                        external = holders.externalMedia,
                        externalAccess = externalAccess,
                        nav = nav,
                        modifier = m,
                    )
                },
            )
            return@BoxWithConstraints
        }
        val heroWeight = when {
            maxWidth < 640.dp -> 0.56f
            maxWidth < 1000.dp -> 0.6f
            maxWidth >= 1500.dp -> 0.55f
            else -> 0.64f
        }
        if (glass && homeHeaderFits(maxWidth, maxHeight, InnovaTheme.sizes.minTouch)) {
            val favorites by holders.weather.favorites.collectAsState()
            // The header shows the speed limit itself on every tier that uses this layout.
            val headerSign = sign ?: rememberSpeedSign(holders)
            HomeHeaderLayout(
                weather = weather,
                fuel = bestFuel,
                onRetryFuel = holders.home::refresh,
                sign = headerSign,
                favorites = favorites,
                nav = nav,
                media = { m ->
                    HomeMedia(
                        source = mediaSource,
                        own = playbackState,
                        playback = playback,
                        external = holders.externalMedia,
                        externalAccess = externalAccess,
                        nav = nav,
                        modifier = m,
                    )
                },
            )
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                HomeMedia(
                    source = mediaSource,
                    own = playbackState,
                    playback = playback,
                    external = holders.externalMedia,
                    externalAccess = externalAccess,
                    nav = nav,
                    modifier = Modifier.weight(heroWeight).fillMaxHeight().glassPanel().then(if (glass) Modifier.padding(cardPad) else Modifier),
                )
                if (!glass) VerticalHairline(Modifier.padding(vertical = InnovaTheme.spacing.s))
                GlanceColumn(
                    weather = weather,
                    fuel = bestFuel,
                    sign = sign,
                    onWeather = { nav.open(CarSection.WEATHER) },
                    onFuel = { nav.open(CarSection.FUEL) },
                    onRetryWeather = holders.weather::refresh,
                    onRetryFuel = holders.home::refresh,
                    modifier = Modifier.weight(1f - heroWeight).fillMaxHeight().glassPanel().then(if (glass) Modifier.padding(cardPad) else Modifier),
                )
            }
            ShortcutDock(shortcuts, onAll = { nav.allAppsOpen = true })
        }
    }
}

@Composable
private fun rememberSpeedSign(holders: CarStateHolders): SpeedSign? {
    val signs = remember(holders) { holders.speedLimit.signs() }
    val sign by signs.collectAsState(initial = null)
    return sign
}

// ---------------- Media hero ----------------

/** Everything the hero shows, taken from one session (ours or another app's). Nothing is filled in. */
@Immutable
private data class HeroModel(
    val title: String,
    val subtitle: String?,
    /** App that owns another app's session ("Spotify"); null for our own session. */
    val sourceApp: String? = null,
    /** Artwork URI (our session) or encoded bytes (other apps); null = icon. */
    val artwork: Any?,
    val fallbackIcon: ImageVector,
    val isLive: Boolean,
    val isPlaying: Boolean,
    val loading: Boolean,
    val canPrevious: Boolean,
    val canNext: Boolean,
    val error: StreamError?,
)

/**
 * Home media hero: INNOVA's own session while it plays, otherwise what another app (Spotify, …) reports through the
 * system media session, otherwise the idle state. Controls always go to the session that is shown.
 */
@Composable
private fun HomeMedia(
    source: HomeMediaSource,
    own: PlaybackUiState,
    playback: CarPlayback,
    external: ExternalMediaState,
    externalAccess: MediaSessionAccess?,
    nav: CarNavState,
    modifier: Modifier = Modifier,
) {
    val lowData = LocalLowDataMode.current
    val ownProgress = playback.rememberProgressReader()
    when (source) {
        HomeMediaSource.Idle -> IdleHero(
            unavailable = own.unavailable,
            accessHint = externalAccess == MediaSessionAccess.NOT_GRANTED,
            onOpenRadio = { nav.openMedia(MediaTab.RADIO) },
            modifier = modifier,
        )
        is HomeMediaSource.Own -> {
            val s = source.state
            MediaHero(
                model = HeroModel(
                    title = s.title.orEmpty(),
                    subtitle = s.subtitle,
                    artwork = if (lowData) null else s.artworkUri,
                    fallbackIcon = if (s.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                    isLive = s.isLive,
                    isPlaying = s.isPlaying,
                    loading = s.isBuffering,
                    canPrevious = s.canSkipPrevious,
                    canNext = s.canSkipNext,
                    error = s.error,
                ),
                progress = if (!s.isLive && s.durationMs > 0) ownProgress else null,
                onPlayPause = playback::togglePlayPause,
                onPrevious = playback::previous,
                onNext = playback::next,
                onOpen = { nav.openNowPlaying() },
                modifier = modifier,
            )
        }
        is HomeMediaSource.External -> {
            val p = source.playback
            val key = p.artworkKey
            // Decoded once per artwork key (downsampled, cached by the state holder), not per visit or recomposition.
            val image by produceState(if (lowData || key == null) null else external.cachedArtwork(key), key, lowData) {
                value = if (lowData || key == null) null else external.artworkBitmap(key)
            }
            val progress = rememberSessionProgressReader(p)
            MediaHero(
                model = HeroModel(
                    title = p.title ?: stringResource(R.string.car_ext_untitled),
                    subtitle = p.artist,
                    sourceApp = p.appName,
                    artwork = image,
                    fallbackIcon = InnovaIcons.Media,
                    isLive = false,
                    isPlaying = p.isPlaying,
                    loading = false,
                    canPrevious = p.canSkipPrevious,
                    canNext = p.canSkipNext,
                    error = null,
                ),
                progress = progress,
                onPlayPause = external::playPause,
                onPrevious = external::previous,
                onNext = external::next,
                onOpen = { nav.openMedia(MediaTab.SPOTIFY) },
                modifier = modifier.testTag("home_hero_external"),
            )
        }
    }
}

/** Nothing playing: "Çalan bir şey yok" + "Radyoyu aç"; a quiet pointer to notification access when it is missing. */
@Composable
private fun IdleHero(unavailable: Boolean, accessHint: Boolean, onOpenRadio: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // The hint only where it fits under the button, measured (short dashboards keep the plain idle state).
        val compact = InnovaTheme.sizes.compact
        val pad = if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m
        val gap = if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.l
        val well = if (compact) 32.dp else 40.dp
        val hint = stringResource(R.string.car_home_ext_access_hint)
        val hintStyle = InnovaTheme.typography.bodySmall
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val iconSmall = InnovaTheme.sizes.iconSmall
        val textWidth = maxWidth - pad * 2 - iconSmall - InnovaTheme.spacing.s
        val title = stringResource(R.string.car_np_nothing)
        val titleStyle = InnovaTheme.typography.title
        val iconGap = if (compact) InnovaTheme.spacing.m else InnovaTheme.spacing.l
        val titleWidth = maxWidth - pad * 2 - well - iconGap
        val roomForHint = accessHint && textWidth > 0.dp && titleWidth > 0.dp && with(density) {
            val layout = measurer.measure(hint, hintStyle, maxLines = 2, constraints = Constraints(maxWidth = textWidth.roundToPx()))
            // The title row is as tall as the icon or the (possibly wrapped) title, whichever is taller.
            val titleRow = maxOf(well, measurer.measure(title, titleStyle, maxLines = 2, constraints = Constraints(maxWidth = titleWidth.roundToPx())).size.height.toDp())
            val needed = pad * 2 + titleRow + gap * 2 + InnovaTheme.sizes.minTouch + layout.size.height.toDp()
            !layout.hasVisualOverflow && needed <= maxHeight
        }
        Column(
            Modifier.fillMaxWidth().padding(pad).testTag("home_hero"),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(InnovaIcons.Media, null, tint = colors.textSecondary, modifier = Modifier.size(well))
                Spacer(Modifier.width(iconGap))
                Text(
                    title,
                    style = titleStyle,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PrimaryButton(stringResource(R.string.car_home_open_radio), onOpenRadio, icon = InnovaIcons.Radio)
            if (unavailable) {
                Text(stringResource(R.string.car_media_service_unavailable), style = InnovaTheme.typography.bodySmall, color = colors.warning, maxLines = 2)
            } else if (roomForHint) {
                // Other apps' music (Spotify, …) needs notification access, which can only be granted on the phone.
                Row(Modifier.testTag("home_ext_access_hint"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(InnovaIcons.Phone, null, tint = colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    Text(hint, style = hintStyle, color = colors.textSecondary, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun MediaHero(
    model: HeroModel,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    /** 0..1, read in the draw pass only; null = no progress line (live / unknown duration). */
    progress: (() -> Float)? = null,
) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val compact = InnovaTheme.sizes.compact
    BoxWithConstraints(modifier) {
        RecompositionProbe("hero")
        // v4: the hero is not a box. Content sits on the canvas; the whole area still opens Now Playing (neutral pressed
        // tone, focus ring), and the progress line runs along its bottom edge.
        val pad = when {
            compact || maxHeight < 200.dp -> InnovaTheme.spacing.s
            maxHeight < 240.dp -> InnovaTheme.spacing.m
            else -> InnovaTheme.spacing.l
        }
        val innerW = maxWidth - pad * 2
        val innerH = maxHeight - pad * 2
        val big = innerH >= 260.dp
        val transportH = if (big) InnovaTheme.sizes.primaryControl else InnovaTheme.sizes.minTouch
        // Large heroes: square artwork beside the text (at least 280 dp left for title and controls). The surface
        // hugs its content and is centred, so a tall slot does not become an empty box.
        val sideArt = minOf(innerH, innerW * 0.5f, innerW - InnovaTheme.spacing.xl - 280.dp)
        val sideBySide = sideArt >= 200.dp
        val art: @Composable (Dp) -> Unit = { size ->
            Box {
                Artwork(
                    model = model.artwork,
                    contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                    fallbackIcon = model.fallbackIcon,
                    modifier = Modifier.size(size),
                    cornerRadius = InnovaTheme.shapes.small,
                )
            }
        }
        val transport: @Composable (Modifier) -> Unit = { m ->
            TransportControls(
                isPlaying = model.isPlaying,
                onPlayPause = onPlayPause,
                onPrevious = onPrevious,
                onNext = onNext,
                canPrevious = model.canPrevious,
                canNext = model.canNext,
                loading = model.loading,
                compact = !big,
                spacing = if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m,
                modifier = m,
            )
        }
        val surface = Modifier
            .innovaClickable(shape = shape, interactionSource = source, onClick = onOpen)
            .testTag("home_hero")
        if (sideBySide) {
            Box(surface.align(Alignment.Center).fillMaxWidth().height(sideArt + pad * 2)) {
                Row(Modifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
                    art(sideArt)
                    Spacer(Modifier.width(InnovaTheme.spacing.xl))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xl)) {
                        HeroText(model, large = big, modifier = Modifier.heightIn(max = sideArt - transportH - InnovaTheme.spacing.xl))
                        transport(Modifier)
                    }
                }
                HeroProgress(progress)
            }
        } else {
            // Artwork + text over the transport row, centred. Compact tier: 64–72 dp art and 56 dp controls; the text
            // never pushes the transport out (lines are dropped instead).
            val artGap = if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m
            val artMax = if (compact) minOf(72.dp, innerW * 0.36f) else minOf(120.dp, innerW * 0.3f)
            val artSize = (innerH - transportH - artGap).coerceIn(48.dp, artMax.coerceAtLeast(48.dp))
            val textMax = (innerH - transportH - artGap).coerceAtLeast(artSize)
            Box(surface.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(pad), verticalArrangement = Arrangement.spacedBy(artGap, Alignment.CenterVertically)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        art(artSize)
                        Spacer(Modifier.width(if (compact) InnovaTheme.spacing.m else InnovaTheme.spacing.l))
                        HeroText(model, large = false, modifier = Modifier.weight(1f).heightIn(max = textMax))
                    }
                    transport(Modifier.fillMaxWidth())
                }
                HeroProgress(progress)
            }
        }
    }
}

/** Thin progress line along the hero's bottom edge (not for live streams); redraws on ticks, never recomposes. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.HeroProgress(progress: (() -> Float)?) {
    if (progress != null) {
        ThinProgressBar(
            progress,
            Modifier.align(Alignment.BottomCenter).padding(horizontal = InnovaTheme.spacing.s).testTag("home_hero_progress"),
        )
    }
}

/** Title (two lines), then artist, error and source app while they fit; lines are dropped, not clipped. */
@Composable
private fun HeroText(state: HeroModel, large: Boolean, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    PriorityColumn(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (state.isLive) LiveBadge(Modifier.priority(4).padding(bottom = InnovaTheme.spacing.xs))
        Text(
            state.title,
            style = if (large) type.headline else type.titleSmall,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.priority(0),
        )
        state.subtitle?.let {
            Text(it, style = type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.priority(2))
        }
        state.sourceApp?.let {
            Text(it, style = type.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.priority(3).testTag("home_hero_app"))
        }
        state.error?.let { err ->
            Text(streamErrorMessage(err), style = type.bodySmall, color = colors.warning, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.priority(1))
        }
    }
}

// ---------------- Glance ----------------

/**
 * Weather over fuel. Short columns keep the temperature first, then the fuel price; secondary lines (condition when
 * stacked, road risk, "En uygun Benzin", station, stale captions) are dropped by priority instead of being clipped.
 */
@Composable
private fun GlanceColumn(
    weather: UiState<WeatherReport>,
    fuel: UiState<BestFuel>,
    sign: SpeedSign?,
    onWeather: () -> Unit,
    onFuel: () -> Unit,
    onRetryWeather: () -> Unit,
    onRetryFuel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.testTag("home_glance")) {
        // Narrow glance column (CN7 under Android Auto's own rail): the condition goes under the temperature.
        val stacked = maxWidth < (if (sign != null) 280.dp else 220.dp)
        val shortRisk = maxWidth < 360.dp
        val gap = if (InnovaTheme.sizes.compact) InnovaTheme.spacing.s else InnovaTheme.spacing.l
        PriorityColumn(Modifier.fillMaxSize(), spacing = gap, verticalAlignment = Alignment.CenterVertically) {
            WeatherGlance(weather, sign, stacked = stacked, shortRisk = shortRisk, onClick = onWeather, onRetry = onRetryWeather, modifier = Modifier.priority(0))
            FuelGlance(fuel, onClick = onFuel, onRetry = onRetryFuel, modifier = Modifier.priority(1))
        }
    }
}

@Composable
private fun GlanceItem(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    Box(
        modifier
            .fillMaxWidth()
            // A full touch target even when only one short line (the price) is left.
            .defaultMinSize(minHeight = InnovaTheme.sizes.minTouch)
            .innovaClickable(shape = shape, onClick = onClick)
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xs),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

/** Temperature + condition (+ road risk when at least moderate), with the speed-limit roundel when one is known. */
@Composable
private fun WeatherGlance(
    state: UiState<WeatherReport>,
    sign: SpeedSign?,
    stacked: Boolean,
    shortRisk: Boolean,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Speed limit: only composed when a limit is known; never speed cameras.
        if (sign != null) {
            Box(Modifier.padding(start = InnovaTheme.spacing.s).testTag("speed_limit")) { SpeedLimitSign(sign.kmh, size = 68.dp) }
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        }
        when (state) {
            UiState.Loading -> GlanceSkeleton(Modifier.weight(1f))
            is UiState.Failed -> GlanceError(appErrorMessage(state.error), onRetry, Modifier.weight(1f))
            is UiState.Ready -> GlanceItem(onClick, Modifier.weight(1f).testTag("home_weather")) {
                val report = state.data
                val risk = topRisk(report.risk, short = shortRisk)
                val temp: @Composable (Modifier) -> Unit = { m ->
                    Text(
                        stringResource(R.string.car_temp, report.current.temperatureC.roundToInt()),
                        style = type.display,
                        color = colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = m,
                    )
                }
                val condition: @Composable (Modifier) -> Unit = { m ->
                    WordFitText(conditionLabel(report.current.condition), style = type.body, color = colors.textSecondary, maxLines = 2, modifier = m, minScale = 0.6f)
                }
                val riskLine: @Composable (Modifier) -> Unit = { m ->
                    if (risk != null) WordFitText(risk.first, style = type.bodySmall, color = risk.second.color(), maxLines = 2, modifier = m, minScale = 0.6f)
                }
                PriorityColumn {
                    if (stacked) {
                        // A road risk matters more to the driver than the sky: it stays longer than the condition.
                        temp(Modifier.priority(0))
                        condition(Modifier.priority(3))
                        riskLine(Modifier.priority(2))
                    } else {
                        Row(Modifier.priority(0), verticalAlignment = Alignment.CenterVertically) {
                            temp(Modifier)
                            Spacer(Modifier.width(InnovaTheme.spacing.m))
                            PriorityColumn(Modifier.weight(1f)) {
                                condition(Modifier.priority(0))
                                riskLine(Modifier.priority(1))
                            }
                        }
                    }
                    if (state.staleError != null && state.provenance != null) {
                        StaleDataCaption(state.provenance!!.fetchedAt, zone = LocalCarZone.current, offline = false, modifier = Modifier.priority(5))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FuelGlance(state: UiState<BestFuel>, onClick: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier, smallPrice: Boolean = false) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    when (state) {
        UiState.Loading -> GlanceSkeleton(modifier.fillMaxWidth())
        is UiState.Failed -> GlanceError(appErrorMessage(state.error), onRetry, modifier.fillMaxWidth())
        is UiState.Ready -> GlanceItem(onClick, modifier.testTag("home_fuel")) {
            val best = state.data
            val station = best.station
            val price = best.price
            PriorityColumn {
                Text(
                    stringResource(R.string.car_home_best_fuel, fuelTypeLabel(best.fuelType)),
                    style = type.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    modifier = Modifier.priority(2),
                )
                when {
                    station == null -> Text(stringResource(R.string.car_fuel_no_stations), style = type.body, color = colors.textSecondary, maxLines = 2, modifier = Modifier.priority(0))
                    price == null -> Text(stringResource(R.string.car_fuel_no_price), style = type.body, color = colors.textSecondary, maxLines = 2, modifier = Modifier.priority(0))
                    // Price and its kind pill / time; the pill moves under the price when the column is narrow.
                    else -> FlowRow(
                        Modifier.priority(0),
                        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
                        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xxs),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Number large and light, the unit smaller and dimmer (one text: "43,48 ₺").
                        Text(
                            priceAnnotated(price.pricePerLiter),
                            style = if (smallPrice) type.title else type.numericLarge.copy(fontSize = type.headline.fontSize * 1.25f, lineHeight = type.headline.lineHeight * 1.2f),
                            color = colors.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        // Station prices carry their time; averages say what they are (never passed off as this station's).
                        if (price.kind == PriceKind.STATION) {
                            Text(updatedText(price.updatedAt), style = type.caption, color = colors.textTertiary, maxLines = 1, softWrap = false)
                        } else {
                            InfoPill(priceKindLabel(price.kind), Modifier.testTag("home_fuel_kind"))
                        }
                    }
                }
                if (station != null) {
                    Text(
                        stringResource(R.string.car_home_station_line, station.name, distanceText(station.distanceMeters).replace(' ', '\u00A0')),
                        style = type.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.priority(3),
                    )
                }
                if (state.staleError != null && state.provenance != null) {
                    StaleDataCaption(state.provenance!!.fetchedAt, zone = LocalCarZone.current, modifier = Modifier.priority(4))
                }
            }
        }
    }
}

/** Quiet placeholder while a glance value loads (no spinner, no "Yükleniyor" text). */
@Composable
private fun GlanceSkeleton(modifier: Modifier = Modifier) {
    val block = InnovaTheme.colors.surface
    val label = stringResource(com.innova.drive.core.design.R.string.innova_loading)
    Column(
        modifier.padding(horizontal = InnovaTheme.spacing.s).semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
    ) {
        Box(Modifier.width(140.dp).height(40.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block))
        Box(Modifier.width(96.dp).height(18.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block))
    }
}

/** One quiet error line with a retry button (glance items, small blocks). */
@Composable
internal fun GlanceError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Row(modifier.padding(start = InnovaTheme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Icon(InnovaIcons.Warning, null, tint = colors.warning, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(message, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        InnovaIconButton(
            icon = InnovaIcons.Refresh,
            contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_retry),
            onClick = onRetry,
            tint = colors.textSecondary,
        )
    }
}

/** Highest road risk as (label, tone), or null when nothing is at least moderate. */
@Composable
internal fun topRisk(risk: RoadRiskEstimate, short: Boolean = false): Pair<String, AlertTone>? {
    val candidates = listOf(
        Triple(risk.icing, R.string.car_weather_risk_icing, R.string.car_risk_name_icing),
        Triple(risk.fog, R.string.car_weather_risk_fog, R.string.car_risk_name_fog),
        Triple(risk.heavyPrecipitation, R.string.car_weather_risk_precip, R.string.car_risk_name_precip),
        Triple(risk.wind, R.string.car_weather_risk_wind, R.string.car_risk_name_wind),
    )
    val (level, res, shortRes) = candidates.maxByOrNull { it.first.ordinal } ?: return null
    if (level < RoadRiskLevel.MODERATE) return null
    val tone = if (level == RoadRiskLevel.HIGH) AlertTone.DANGER else AlertTone.WARNING
    // Short form: hazard name only; the colour carries the level.
    return (if (short) stringResource(shortRes) else stringResource(res, riskLabel(level))) to tone
}
