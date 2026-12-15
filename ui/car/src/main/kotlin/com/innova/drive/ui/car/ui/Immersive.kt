package com.innova.drive.ui.car.ui

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.core.design.components.animatedStateColor
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.rememberInteractionVisuals
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.SafetyController
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.BrowserScreenState
import com.innova.drive.ui.car.state.videoLockReason

/**
 * Small floating control for full-screen pages: a [visual] disc (elevated surface, slightly translucent) inside a
 * `minTouch` (76 dp) hit box, so it stays unobtrusive without shrinking the touch target. Pressed / focused /
 * disabled states like every INNOVA control.
 */
@Composable
internal fun FloatingControl(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visual: Dp = 56.dp,
) {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed && enabled -> colors.surfacePressed
            visuals.focused -> colors.surfacePressed
            else -> colors.surfaceElevated.copy(alpha = 0.88f)
        },
        "floating",
    )
    Box(
        modifier
            .size(InnovaTheme.sizes.minTouch)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(visual)
                .clip(CircleShape)
                .background(fill, CircleShape)
                .focusRing(visuals.focused, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = colors.textPrimary, modifier = Modifier.size(InnovaTheme.sizes.icon))
        }
    }
}

/**
 * m.youtube.com full screen ("kiosk"): no address bar, no URL text, only small floating close / back / reload
 * controls. Park-only exactly like the browser: the page sits behind [VideoGate], so the WebView leaves composition
 * (sound and video stop) in the same frame the gate closes, and the kiosk then closes itself. Same WebView hardening
 * as the browser ([CarWebView]).
 */
@Composable
internal fun YouTubeKiosk(state: BrowserScreenState, safety: SafetyController, onClose: () -> Unit) {
    val lock by rememberVideoLock(safety.state)
    LaunchedEffect(lock) { if (lock != null) onClose() }
    val back = LocalKioskBack.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canBack by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    DisposableEffect(back) {
        back.goBack = { webView?.goBack() }
        onDispose {
            back.canGoBack = false
            back.goBack = {}
        }
    }
    val fullscreen by state.fullscreen.collectAsState()
    // Controls in their own slim column beside the page (they used to float over YouTube's own buttons); hidden while a
    // video is in full screen so the video gets the whole screen.
    Row(Modifier.fillMaxSize().background(InnovaTheme.colors.background).testTag("yt_kiosk")) {
        if (!fullscreen) {
            Column(Modifier.padding(InnovaTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                FloatingControl(InnovaIcons.Close, stringResource(R.string.car_kiosk_close), onClick = onClose, modifier = Modifier.testTag("yt_kiosk_close"))
                if (canBack) FloatingControl(InnovaIcons.Back, stringResource(R.string.car_browser_back), onClick = { webView?.goBack() })
                Box(contentAlignment = Alignment.Center) {
                    FloatingControl(InnovaIcons.Refresh, stringResource(R.string.car_browser_reload), onClick = { webView?.reload() }, enabled = webView != null)
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(60.dp), color = InnovaTheme.colors.primary, strokeWidth = 2.dp, trackColor = InnovaTheme.colors.primary.copy(alpha = 0f))
                    }
                }
            }
        }
        VideoGate(safety, Modifier.weight(1f).fillMaxHeight()) {
            CarWebView(
                state = state,
                onView = { webView = it },
                onHistory = { b, _ ->
                    canBack = b
                    back.canGoBack = b
                },
                onLoading = { loading = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
