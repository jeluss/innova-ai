package com.innova.drive.ui.car.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import com.innova.drive.ui.car.state.VideoScale
import kotlin.math.roundToInt

/** 16:9, the aspect used until the stream reports its own size. */
internal const val DefaultVideoAspect = 16f / 9f

/**
 * Display aspect of a decoded video ([width]×[height] pixels, [pixelRatio] = pixel width / height); [DefaultVideoAspect]
 * when unknown (0×0 before the first frame) or nonsensical. Pure.
 */
internal fun videoAspect(width: Int, height: Int, pixelRatio: Float = 1f): Float {
    if (width <= 0 || height <= 0) return DefaultVideoAspect
    val par = if (pixelRatio.isFinite() && pixelRatio > 0f) pixelRatio else 1f
    val a = width * par / height
    // Guard against broken metadata (1×1000 streams): keep the picture within 1:3 … 4:1.
    return if (a.isFinite() && a in 0.33f..4f) a else DefaultVideoAspect
}

/**
 * Size of the picture of [aspect] in an area of [maxWidth]×[maxHeight] px: [VideoScale.FIT] = largest box inside the
 * area (touches two opposite edges), [VideoScale.FILL] = smallest box covering it (cropped by the caller). Pure.
 */
internal fun videoFrameSize(maxWidth: Int, maxHeight: Int, aspect: Float, scale: VideoScale): IntSize {
    if (maxWidth <= 0 || maxHeight <= 0) return IntSize(maxOf(maxWidth, 0), maxOf(maxHeight, 0))
    val a = if (aspect.isFinite() && aspect > 0f) aspect else DefaultVideoAspect
    val widthBound = maxWidth / a <= maxHeight
    val fitByWidth = when (scale) {
        VideoScale.FIT -> widthBound
        VideoScale.FILL -> !widthBound
    }
    return if (fitByWidth) {
        IntSize(maxWidth, (maxWidth / a).roundToInt().coerceAtLeast(1))
    } else {
        IntSize((maxHeight * a).roundToInt().coerceAtLeast(1), maxHeight)
    }
}

/**
 * Lays the picture out at [videoFrameSize] of the incoming (bounded) constraints and centres it; with
 * [VideoScale.FILL] the node reports the area size and the picture overflows it equally on both sides, so the parent
 * must clip (`clipToBounds`). Unbounded constraints fall back to the width (or height) and [aspect].
 */
internal fun Modifier.videoFrame(aspect: Float, scale: VideoScale): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val a = if (aspect.isFinite() && aspect > 0f) aspect else DefaultVideoAspect
        val (areaW, areaH) = when {
            maxW == Constraints.Infinity && maxH == Constraints.Infinity -> 0 to 0
            maxH == Constraints.Infinity -> maxW to (maxW / a).roundToInt()
            maxW == Constraints.Infinity -> (maxH * a).roundToInt() to maxH
            else -> maxW to maxH
        }
        val picture = videoFrameSize(areaW, areaH, a, scale)
        val p = measurable.measure(Constraints.fixed(picture.width, picture.height))
        val w = if (scale == VideoScale.FILL) areaW else picture.width
        val h = if (scale == VideoScale.FILL) areaH else picture.height
        layout(w, h) { p.place((w - picture.width) / 2, (h - picture.height) / 2) }
    },
)

/**
 * Screens that show video or a page full screen ask the car frame for a chrome-less presentation (no rail, status
 * row, media tabs or mini player) through [RequestImmersive]. The frame provides one instance via
 * [LocalImmersiveRequests] and treats `active` like its own immersive state. Without a provider (frame not wired, tests
 * of single screens) requests are ignored and the screen simply fills the area it was given.
 *
 * Requests are only ever made from inside a [VideoGate]: when the gate closes the requesting content leaves
 * composition, the request is released and the normal chrome returns in the same frame.
 */
@Stable
internal class ImmersiveRequests {
    private var count by mutableIntStateOf(0)

    /** At least one composed screen currently asks for full screen. */
    val active: Boolean get() = count > 0

    internal fun acquire() {
        count += 1
    }

    internal fun release() {
        count = (count - 1).coerceAtLeast(0)
    }
}

/** See [ImmersiveRequests]; null = not supported by the host frame. */
internal val LocalImmersiveRequests = staticCompositionLocalOf<ImmersiveRequests?> { null }

/** Holds a full-screen request while [active] and this call is composed. */
@Composable
internal fun RequestImmersive(active: Boolean) {
    val requests = LocalImmersiveRequests.current ?: return
    DisposableEffect(requests, active) {
        if (active) requests.acquire()
        onDispose { if (active) requests.release() }
    }
}
