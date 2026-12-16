package com.innova.drive.ui.car.ui

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.theme.InnovaCompactTier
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
 * m.youtube.com full screen ("kiosk"): no address bar, no URL text, only a slim column of close / search / back /
 * reload controls. Park-only exactly like the browser: the page sits behind [VideoGate], so the WebView leaves
 * composition (sound and video stop) in the same frame the gate closes, and the kiosk then closes itself. Same WebView
 * hardening as the browser ([CarWebView]).
 *
 * The car screen has no system keyboard, so YouTube's own search box cannot be typed into there. The kiosk therefore
 * has its own full-width search ([KioskSearchPanel]: on-screen keyboard + the user's recent searches), opened at once
 * when the kiosk starts on YouTube's home page (signed out, that page is only a "search to get started" prompt).
 */
@Composable
internal fun YouTubeKiosk(state: BrowserScreenState, safety: SafetyController, onClose: () -> Unit) {
    val lock by rememberVideoLock(safety.state)
    LaunchedEffect(lock) { if (lock != null) onClose() }
    val back = LocalKioskBack.current
    val recents by state.recentSearches.collectAsState()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canBack by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(state.url.value == state.home) }
    var typing by remember { mutableStateOf(recents.isEmpty()) }
    var query by remember { mutableStateOf("") }
    fun openSearch() {
        query = ""
        typing = state.recentSearches.value.isEmpty()
        searchOpen = true
    }
    // Back: the search panel first, then page history, then the frame closes the kiosk.
    DisposableEffect(back, searchOpen, canBack) {
        back.canGoBack = searchOpen || canBack
        back.goBack = { if (searchOpen) searchOpen = false else webView?.goBack() }
        onDispose {
            back.canGoBack = false
            back.goBack = {}
        }
    }
    val fullscreen by state.videoFullscreen.collectAsState()
    val colors = InnovaTheme.colors
    // Controls in their own slim column beside the page (they used to float over YouTube's own buttons); hidden while a
    // video is in full screen so the video gets the whole area, on black.
    Row(
        Modifier
            .fillMaxSize()
            .background(if (fullscreen) colors.videoCanvas else colors.background)
            .testTag("yt_kiosk"),
    ) {
        if (!fullscreen) {
            Column(Modifier.padding(InnovaTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                FloatingControl(InnovaIcons.Close, stringResource(R.string.car_kiosk_close), onClick = onClose, modifier = Modifier.testTag("yt_kiosk_close"))
                FloatingControl(
                    InnovaIcons.Search,
                    stringResource(R.string.car_kiosk_search),
                    onClick = { if (searchOpen) searchOpen = false else openSearch() },
                    modifier = Modifier.testTag("yt_kiosk_search"),
                )
                if (canBack && !searchOpen) FloatingControl(InnovaIcons.Back, stringResource(R.string.car_browser_back), onClick = { webView?.goBack() })
                if (!searchOpen) {
                    Box(contentAlignment = Alignment.Center) {
                        FloatingControl(InnovaIcons.Refresh, stringResource(R.string.car_browser_reload), onClick = { webView?.reload() }, enabled = webView != null)
                        if (loading) {
                            CircularProgressIndicator(Modifier.size(60.dp), color = colors.primary, strokeWidth = 2.dp, trackColor = colors.primary.copy(alpha = 0f))
                        }
                    }
                }
            }
        }
        VideoGate(safety, Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.fillMaxSize()) {
                // The page stays composed under the search panel (no reload when the panel closes).
                CarWebView(
                    state = state,
                    onView = { webView = it },
                    onHistory = { b, _ -> canBack = b },
                    onLoading = { loading = it },
                    modifier = Modifier.fillMaxSize(),
                )
                if (searchOpen && !fullscreen) {
                    KioskSearchPanel(
                        query = query,
                        typing = typing,
                        recents = recents,
                        onStartTyping = { typing = true },
                        onText = { query += it },
                        onBackspace = { query = query.dropLast(1) },
                        onClear = { query = "" },
                        onHideKeyboard = { typing = false },
                        onSubmit = { q ->
                            if (q.isNotBlank()) {
                                state.search(q)
                                searchOpen = false
                                typing = false
                            }
                        },
                        onRemoveRecent = state::removeRecentSearch,
                        onHome = {
                            searchOpen = false
                            if (state.url.value != state.home) state.goHome()
                        },
                    )
                }
            }
        }
    }
}

/**
 * Full-width YouTube search: one search field (+ "YouTube ana sayfası"), then either the on-screen keyboard or the
 * user's own recent searches. Nothing is suggested that the user did not type.
 */
@Composable
private fun KioskSearchPanel(
    query: String,
    typing: Boolean,
    recents: List<String>,
    onStartTyping: () -> Unit,
    onText: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onHideKeyboard: () -> Unit,
    onSubmit: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onHome: () -> Unit,
) {
    val colors = InnovaTheme.colors
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(start = InnovaTheme.spacing.s, end = InnovaTheme.spacing.m, top = LocalTopEndBox.current.height)
            .testTag("yt_kiosk_search_panel"),
    ) {
        // Short panels: compact (56 dp) keys and field so field + keyboard fit without scrolling.
        val compactKeys = maxHeight < KioskRegularMinHeight
        val homeAsText = maxWidth >= KioskHomeButtonMinWidth
        InnovaCompactTier(compactKeys) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CarSearchField(
                        value = query,
                        hint = stringResource(R.string.car_kiosk_search),
                        onClick = onStartTyping,
                        active = typing,
                        onClear = onClear,
                        modifier = Modifier.weight(1f).testTag("yt_kiosk_search_field"),
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    if (homeAsText) {
                        SecondaryButton(stringResource(R.string.car_kiosk_open_home), onClick = onHome, icon = InnovaIcons.YouTube, modifier = Modifier.testTag("yt_kiosk_home"))
                    } else {
                        InnovaIconButton(InnovaIcons.YouTube, stringResource(R.string.car_kiosk_open_home), onClick = onHome, modifier = Modifier.testTag("yt_kiosk_home"))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    when {
                        typing -> CarKeyboard(
                            onText = onText,
                            onBackspace = onBackspace,
                            onSubmit = { onSubmit(query) },
                            onHide = onHideKeyboard,
                            submitLabel = stringResource(R.string.car_kiosk_search_go),
                        )
                        recents.isEmpty() -> EmptyView(stringResource(R.string.car_kiosk_start_empty), icon = InnovaIcons.Search, modifier = Modifier.fillMaxSize())
                        else -> Column(Modifier.fillMaxSize()) {
                            Text(
                                stringResource(R.string.car_kiosk_recent_searches),
                                style = InnovaTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = InnovaTheme.spacing.xs),
                            )
                            LazyColumn(Modifier.fillMaxSize().testTag("yt_kiosk_recents")) {
                                items(recents, key = { it }) { q ->
                                    ListRow(
                                        title = q,
                                        leading = { RowIcon(InnovaIcons.Recent) },
                                        onClick = { onSubmit(q) },
                                        trailingContent = {
                                            InnovaIconButton(
                                                InnovaIcons.Close,
                                                stringResource(R.string.car_kiosk_remove_recent),
                                                onClick = { onRemoveRecent(q) },
                                                tint = colors.textTertiary,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Below this panel height the keyboard and field use the compact 56 dp tier. */
private val KioskRegularMinHeight = 76.dp + 8.dp + 76.dp * 4 + 4.dp * 3

/** Narrower panels show "YouTube ana sayfası" as an icon button. */
private val KioskHomeButtonMinWidth = 560.dp
