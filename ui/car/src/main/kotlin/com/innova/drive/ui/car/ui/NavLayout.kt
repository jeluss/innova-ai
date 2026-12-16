package com.innova.drive.ui.car.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.PlayPauseButton
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.navigation.GuidanceColors
import com.innova.drive.core.navigation.MapInsets
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.HomeMediaSource
import com.innova.drive.ui.car.playback.homeMediaSource
import com.innova.drive.ui.car.playback.rememberPlaybackMeta
import com.innova.drive.ui.car.state.ExternalMediaState

/**
 * Where the floating cards of the map-first navigation screen go on a content area of [width]×[height] (Android Auto
 * split view grammar: the map is the screen, panels float over it).
 *
 * - wide (landscape, ≥ 600 dp): a start column (maneuver card / route or search panel) and, in the bottom-end corner,
 *   the media card; the ETA strip sits bottom-start. The camera keeps the car in the free area right of the column.
 * - narrow (split windows, portrait, < 600 dp): maneuver card across the top, ETA strip across the bottom and the
 *   media card above it at the end when there is height for it.
 *
 * The host's top-end box ([topEnd], Android Auto's "Menü" pill) never gets a card: the start column stops before it or,
 * when the window is too narrow, starts below it. Pure, unit tested.
 */
@Immutable
internal data class NavOverlay(
    val wide: Boolean,
    val margin: Dp,
    /** Width of the start column (maneuver card, preview / search panel). */
    val cardWidth: Dp,
    /** Top of the start column. */
    val cardTop: Dp,
    /** Width of the panels of the pick / preview phases (wide) — the same column, a little wider. */
    val panelWidth: Dp,
    val etaWidth: Dp,
    /** Media card size; width 0 = no media card at this size (playback stays on wheel keys and the Media tab). */
    val mediaWidth: Dp,
    val mediaHeight: Dp,
    /** The media card sits above the ETA strip (narrow windows, and wide ones too short of width for one bottom row). */
    val mediaAboveEta: Boolean = !wide,
) {
    val hasMedia: Boolean get() = mediaWidth > 0.dp

    /** Pick / preview: the media card fits in the corner next to the start panel on a content area [width] wide. */
    fun mediaBesidePanel(width: Dp): Boolean = wide && hasMedia && panelWidth + mediaWidth + margin * 3 <= width

    /**
     * Free map area for the camera while guiding ([cardHeight] = maneuver card + speed, [etaHeight] = ETA strip).
     * Fractions of the content area.
     */
    fun guidanceInsets(width: Dp, height: Dp, cardHeight: Dp, etaHeight: Dp): MapInsets {
        val w = width.value.coerceAtLeast(1f)
        val h = height.value.coerceAtLeast(1f)
        return if (wide) {
            val bottom = etaHeight + margin * 2 + (if (hasMedia && mediaAboveEta) mediaHeight + margin else 0.dp)
            MapInsets(left = ((cardWidth + margin * 2).value / w), top = margin.value / h, right = 0f, bottom = (bottom.value / h).coerceAtMost(0.45f))
        } else {
            val bottom = etaHeight + margin * 2 + (if (hasMedia) mediaHeight + margin else 0.dp)
            MapInsets(left = 0f, top = ((cardTop + cardHeight).value / h).coerceAtMost(0.4f), right = 0f, bottom = (bottom.value / h).coerceAtMost(0.45f))
        }
    }

    /** Free map area for framing a route next to the preview panel (wide) or above it (narrow, [panelHeight]). */
    fun previewInsets(width: Dp, height: Dp, panelHeight: Dp): MapInsets {
        val w = width.value.coerceAtLeast(1f)
        val h = height.value.coerceAtLeast(1f)
        return if (wide) {
            val bottom = if (hasMedia) (mediaHeight + margin * 2).value / h else 0.08f
            MapInsets(left = (panelWidth + margin * 3).value / w, top = 0.10f, right = 0.06f, bottom = bottom.coerceAtLeast(0.08f))
        } else {
            MapInsets(left = 0.08f, top = 0.08f, right = 0.08f, bottom = ((panelHeight + margin * 2).value / h).coerceAtMost(0.7f))
        }
    }
}

internal val MinCardWidth = 240.dp
/** Arrival + remaining + three 56–76 dp actions. */
internal val MinEtaWidth = 340.dp
/** Preferred ETA strip width on wide frames (arrival + delay + remaining beside the actions without shrinking). */
internal val EtaComfortWidth = 400.dp

/** Width of the folded corner media card: artwork + play / pause. */
internal val FoldedMediaWidth = 132.dp

internal fun navOverlay(width: Dp, height: Dp, topEnd: DpSize, compact: Boolean, mediaHeight: Dp, hasMedia: Boolean, mediaFolded: Boolean = false): NavOverlay {
    val margin = if (compact) 8.dp else 12.dp
    val landscape = height.value <= 0f || width.value / height.value >= 1.25f
    val wide = width >= 600.dp && landscape
    val reserveW = topEnd.width.coerceAtLeast(0.dp)
    val reserveH = topEnd.height.coerceAtLeast(0.dp)
    if (wide) {
        // Room left of the host's top-end box (with a gap on both sides).
        val besideReserve = if (reserveW > 0.dp) width - reserveW - margin * 3 else width
        val card = (width * 0.36f).coerceIn(300.dp, 420.dp).coerceAtMost(besideReserve)
        val cardFits = card >= MinCardWidth
        val cardWidth = if (cardFits) card else (width * 0.36f).coerceIn(MinCardWidth, 420.dp)
        val cardTop = if (cardFits || reserveH <= 0.dp) margin else reserveH + margin
        val panel = (width * 0.40f).coerceIn(300.dp, 460.dp).let { if (cardFits) it.coerceAtMost(besideReserve.coerceAtLeast(cardWidth)) else it }
        val media = when {
            !hasMedia -> 0.dp
            mediaFolded -> FoldedMediaWidth
            else -> (width * 0.30f).coerceIn(300.dp, 380.dp)
        }
        // Room for the arrival clock + traffic delay beside three actions when the row has it.
        val etaWanted = maxOf(cardWidth, EtaComfortWidth)
        val oneRow = width - margin * 2 - (if (media > 0.dp) media + margin else 0.dp)
        // ETA + media on one bottom row when both fit; otherwise the media card moves up above the ETA strip.
        val stacked = media > 0.dp && oneRow < MinEtaWidth
        val eta = etaWanted.coerceAtMost(if (stacked) width - margin * 2 else oneRow)
        return NavOverlay(true, margin, cardWidth, cardTop, panel, eta, media, mediaHeight, mediaAboveEta = stacked)
    }
    val full = width - margin * 2
    val beside = if (reserveW > 0.dp) width - reserveW - margin * 3 else full
    val (cardWidth, cardTop) = when {
        reserveW <= 0.dp || reserveH <= 0.dp -> full to margin
        beside >= 260.dp -> beside to margin
        else -> full to (reserveH + margin)
    }
    // Media card above the ETA strip only where it leaves a usable map band.
    val media = when {
        !hasMedia || height < 400.dp -> 0.dp
        mediaFolded -> FoldedMediaWidth
        else -> full.coerceAtMost(340.dp)
    }
    return NavOverlay(false, margin, cardWidth, cardTop, full, full, media, mediaHeight)
}

/** Background of the floating navigation cards: solid graphite (legible over any map), hairline edge, 16 dp corners. */
internal fun Modifier.mapCard(): Modifier = this
    .clip(MapCardShape)
    .background(GuidanceColors.panel, MapCardShape)
    .border(1.dp, GuidanceColors.panelStroke, MapCardShape)

internal val MapCardShape = RoundedCornerShape(16.dp)

/** Hit size of the corner media card's buttons: the 56 dp car minimum, so the card stays a slim corner card. */
@Suppress("FunctionOnlyReturningConstant")
@Composable
internal fun mediaCardTouch(): Dp = 56.dp

/**
 * The navigation screen's corner media card: artwork, title / artist, play-pause and next for whatever plays (our
 * radio / music or another app's session such as Spotify). Tapping the card (not a button) opens the media screen.
 * Nothing is drawn when nothing plays.
 */
@Composable
internal fun NavMediaCard(
    playback: CarPlayback,
    external: ExternalMediaState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    /** Folded: artwork + play / pause only (Android Auto's own dock already has the full controls). */
    folded: Boolean = false,
    /** Fold / unfold toggle; null = no toggle (pick and preview phases). */
    onFold: ((Boolean) -> Unit)? = null,
) {
    val own by playback.rememberPlaybackMeta()
    val ext by external.playback.collectAsState()
    when (val source = homeMediaSource(own, ext)) {
        HomeMediaSource.Idle -> Unit
        is HomeMediaSource.Own -> {
            val s = source.state
            val lowData = LocalLowDataMode.current
            MediaCardShell(
                title = s.title.orEmpty(),
                subtitle = s.subtitle,
                art = { size ->
                    Artwork(model = if (lowData) null else s.artworkUri, contentDescription = null, fallbackIcon = if (s.isLive) InnovaIcons.Radio else InnovaIcons.Media, modifier = Modifier.size(size), cornerRadius = InnovaTheme.shapes.small)
                },
                isPlaying = s.isPlaying,
                loading = s.isBuffering,
                canNext = s.canSkipNext,
                onPlayPause = playback::togglePlayPause,
                onNext = playback::next,
                onOpen = onOpen,
                folded = folded,
                onFold = onFold,
                modifier = modifier.testTag("navi_media_own"),
            )
        }
        is HomeMediaSource.External -> {
            val p = source.playback
            var art by remember(p.artworkKey) { mutableStateOf<ImageBitmap?>(p.artworkKey?.let(external::cachedArtwork)) }
            val lowData = LocalLowDataMode.current
            LaunchedEffect(p.artworkKey, lowData) {
                val key = p.artworkKey
                art = if (lowData || key == null) null else external.artworkBitmap(key)
            }
            MediaCardShell(
                title = p.title.orEmpty(),
                subtitle = listOfNotNull(p.artist, p.appName).joinToString(" · ").ifEmpty { null },
                art = { size ->
                    val a = art
                    if (a != null) {
                        Image(a, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(InnovaTheme.shapes.small)))
                    } else {
                        Artwork(model = null, contentDescription = null, fallbackIcon = InnovaIcons.Media, modifier = Modifier.size(size), cornerRadius = InnovaTheme.shapes.small)
                    }
                },
                isPlaying = p.isPlaying,
                loading = false,
                canNext = p.canSkipNext,
                onPlayPause = external::playPause,
                onNext = external::next,
                onOpen = onOpen,
                folded = folded,
                onFold = onFold,
                modifier = modifier.testTag("navi_media_external"),
            )
        }
    }
}

@Composable
private fun MediaCardShell(
    title: String,
    subtitle: String?,
    art: @Composable (Dp) -> Unit,
    isPlaying: Boolean,
    loading: Boolean,
    canNext: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
    folded: Boolean,
    onFold: ((Boolean) -> Unit)?,
    modifier: Modifier,
) {
    val touch = mediaCardTouch()
    if (folded) {
        // Folded: the artwork (tap = unfold) and play / pause; nothing else competes with the map.
        val unfold = stringResource(R.string.car_navi_media_unfold)
        Box(modifier) {
            Row(Modifier.mapCard().height(touch + 8.dp).testTag("navi_media_folded"), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(touch + 8.dp)
                        .innovaClickable(onClickLabel = unfold, shape = MapCardShape, onClick = { if (onFold != null) onFold(false) else onOpen() })
                        .testTag("navi_media_unfold"),
                    contentAlignment = Alignment.Center,
                ) { art(touch - 12.dp) }
                PlayPauseButton(isPlaying, onPlayPause, loading = loading, size = touch)
                Spacer(Modifier.width(4.dp))
            }
        }
        return
    }
    val openLabel = stringResource(R.string.car_navi_open_media)
    BoxWithConstraints(modifier) {
        // Next only where the title keeps a readable width beside three buttons.
        val showNext = onFold == null || maxWidth >= 340.dp
        Row(Modifier.mapCard().height(touch + 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Artwork + titles are one target: open the media screen.
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .innovaClickable(onClickLabel = openLabel, shape = MapCardShape, onClick = onOpen)
                    .padding(start = 8.dp, end = 4.dp)
                    .testTag("navi_media_open"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                art(touch - 12.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = GuidanceColors.signText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    subtitle?.let { Text(it, style = InnovaTheme.typography.caption, color = GuidanceColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            PlayPauseButton(isPlaying, onPlayPause, loading = loading, size = touch)
            if (showNext) {
                Spacer(Modifier.width(4.dp))
                InnovaIconButton(
                    InnovaIcons.Next,
                    stringResource(R.string.car_navi_media_next),
                    onClick = onNext,
                    enabled = canNext,
                    size = touch,
                    tint = GuidanceColors.signText,
                )
            }
            if (onFold != null) {
                InnovaIconButton(
                    InnovaIcons.Chevron,
                    stringResource(R.string.car_navi_media_fold),
                    onClick = { onFold(true) },
                    size = touch,
                    iconSize = 22.dp,
                    tint = GuidanceColors.textSecondary,
                    modifier = Modifier.rotate(90f).testTag("navi_media_fold"),
                )
            } else {
                Spacer(Modifier.width(4.dp))
            }
        }
    }
}
