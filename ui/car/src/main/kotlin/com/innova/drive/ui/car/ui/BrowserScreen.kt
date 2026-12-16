package com.innova.drive.ui.car.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import com.innova.drive.core.design.theme.InnovaCompactTier
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.MessageView
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.SafetyController
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.BrowserDefaults
import com.innova.drive.ui.car.state.BrowserScreenState

/**
 * Park-only in-car browser. The whole browser (chrome + WebView) sits behind [VideoGate], exactly like video: when
 * the gate closes the WebView leaves composition and is destroyed, so its audio/video stop at once. The page is
 * shown as the site delivers it (no injected scripts, no ad blocking). External app links open only in the phone
 * preview; on the car screen they are ignored with a short notice.
 */
@Composable
internal fun BrowserScreen(state: BrowserScreenState, safety: SafetyController) {
    VideoGate(safety, Modifier.fillMaxSize().testTag("browser_gate")) {
        BrowserContent(state)
    }
}

@Composable
private fun BrowserContent(state: BrowserScreenState) {
    val url by state.url.collectAsState()
    val title by state.title.collectAsState()
    val bookmarks by state.bookmarks.collectAsState()
    val webFullscreen by state.webFullscreen.collectAsState()
    val videoFullscreen by state.videoFullscreen.collectAsState()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canBack by remember { mutableStateOf(false) }
    var canForward by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showBookmarks by remember { mutableStateOf(false) }
    val bookmarked = bookmarks.any { it.url == url }
    val colors = InnovaTheme.colors
    // Page or page video full screen: the frame drops its chrome too (when it supports the request). This content only
    // exists behind the video gate, so the request ends the moment the car moves.
    RequestImmersive(webFullscreen || videoFullscreen)
    val chrome = !webFullscreen && !videoFullscreen

    Column(Modifier.fillMaxSize()) {
        if (chrome) {
            BrowserBar(
                address = if (typing) query else displayUrl(url),
                typing = typing,
                canBack = canBack,
                canForward = canForward,
                loading = loading,
                reloadEnabled = webView != null,
                bookmarked = bookmarked,
                bookmarksOpen = showBookmarks,
                onBack = { webView?.goBack() },
                onForward = { webView?.goForward() },
                onReload = { webView?.reload() },
                onHome = state::goHome,
                onAddress = {
                    query = ""
                    showBookmarks = false
                    typing = true
                },
                onClearAddress = { query = "" },
                onToggleBookmark = { state.toggleBookmark(url, title) },
                onBookmarks = {
                    typing = false
                    showBookmarks = !showBookmarks
                },
                onFullscreen = {
                    typing = false
                    showBookmarks = false
                    state.setWebFullscreen(true)
                },
            )
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The WebView stays composed under the keyboard / bookmark overlays and across full screen, so the page is
            // never reloaded by the chrome changing around it.
            CarWebView(
                state = state,
                onView = { webView = it },
                onHistory = { b, f ->
                    canBack = b
                    canForward = f
                },
                onLoading = { loading = it },
                modifier = Modifier.fillMaxSize(),
            )
            if (loading && chrome && !typing && !showBookmarks) {
                InlineLoading(
                    text = stringResource(R.string.car_browser_loading),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(InnovaTheme.spacing.s)
                        .clip(RoundedCornerShape(InnovaTheme.shapes.small))
                        .background(colors.surfaceElevated)
                        .padding(InnovaTheme.spacing.s),
                )
            }
            if (typing && chrome) {
                // Short page areas get the compact keys, so the whole keyboard fits under the slim bar.
                InnovaCompactTier(maxHeight < KeyboardRegularMinHeight) {
                    Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.BottomCenter) {
                        CarKeyboard(
                            onText = { query += it },
                            onBackspace = { query = query.dropLast(1) },
                            onSubmit = {
                                typing = false
                                state.openInput(query)
                            },
                            onHide = { typing = false },
                            submitLabel = stringResource(R.string.car_browser_go),
                        )
                    }
                }
            }
            if (showBookmarks && chrome) {
                Box(Modifier.fillMaxSize().background(colors.background).testTag("browser_bookmarks")) {
                    if (bookmarks.isEmpty()) {
                        EmptyView(stringResource(R.string.car_browser_no_bookmarks), icon = InnovaIcons.BookmarkBorder)
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(bookmarks, key = { it.url }) { b ->
                                ListRow(
                                    title = b.title,
                                    subtitle = displayUrl(b.url),
                                    leading = { RowIcon(InnovaIcons.Browser) },
                                    selected = b.url == url,
                                    onClick = {
                                        showBookmarks = false
                                        state.open(b.url)
                                    },
                                    trailingContent = {
                                        InnovaIconButton(
                                            InnovaIcons.Close,
                                            stringResource(R.string.car_browser_remove_bookmark),
                                            onClick = { state.removeBookmark(b.url) },
                                            tint = colors.textTertiary,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (webFullscreen && !videoFullscreen) {
                // The only control over a full-screen page: small, bottom-end (away from site headers and the host's
                // top-end box). Back leaves full screen too.
                FloatingControl(
                    InnovaIcons.FullscreenExit,
                    stringResource(R.string.car_browser_fullscreen_exit),
                    onClick = state::exitFullscreen,
                    visual = 44.dp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(InnovaTheme.spacing.xs).testTag("browser_fullscreen_exit"),
                )
            }
        }
    }
}

/** Below this page height the on-screen keyboard uses compact (56 dp) keys. */
private val KeyboardRegularMinHeight = 76.dp * 4 + 4.dp * 3 + 24.dp

/**
 * One slim row (compact-tier 56 dp targets): back, forward, reload, home, address, bookmark, bookmarks, full screen.
 * Forward, home and the bookmark toggle drop out on narrow areas (split screen, portrait) so the address keeps a
 * usable width.
 */
@Composable
private fun BrowserBar(
    address: String,
    typing: Boolean,
    canBack: Boolean,
    canForward: Boolean,
    loading: Boolean,
    reloadEnabled: Boolean,
    bookmarked: Boolean,
    bookmarksOpen: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onHome: () -> Unit,
    onAddress: () -> Unit,
    onClearAddress: () -> Unit,
    onToggleBookmark: () -> Unit,
    onBookmarks: () -> Unit,
    onFullscreen: () -> Unit,
) {
    InnovaCompactTier(true) {
        BoxWithConstraints(Modifier.fillMaxWidth().testTag("browser_bar")) {
            val wide = maxWidth >= BrowserBarWide
            val roomy = maxWidth >= BrowserBarRoomy
            Row(Modifier.fillMaxWidth().height(InnovaTheme.sizes.minTouch), verticalAlignment = Alignment.CenterVertically) {
                InnovaIconButton(InnovaIcons.Back, stringResource(R.string.car_browser_back), onClick = onBack, enabled = canBack)
                if (roomy) InnovaIconButton(InnovaIcons.Forward, stringResource(R.string.car_browser_forward), onClick = onForward, enabled = canForward)
                Box(contentAlignment = Alignment.Center) {
                    InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.car_browser_reload), onClick = onReload, enabled = reloadEnabled)
                    if (loading) {
                        CircularProgressIndicator(
                            Modifier.size(InnovaTheme.sizes.minTouch - 12.dp).testTag("browser_loading"),
                            color = InnovaTheme.colors.primary,
                            strokeWidth = 2.dp,
                            trackColor = InnovaTheme.colors.primary.copy(alpha = 0f),
                        )
                    }
                }
                if (wide) InnovaIconButton(InnovaIcons.Home, stringResource(R.string.car_browser_home), onClick = onHome)
                CarSearchField(
                    value = address,
                    hint = stringResource(R.string.car_browser_address_hint),
                    onClick = onAddress,
                    active = typing,
                    onClear = if (typing) onClearAddress else null,
                    modifier = Modifier.weight(1f).padding(horizontal = InnovaTheme.spacing.xs).testTag("browser_address"),
                )
                // Narrow bars (split screen, compact): the add-bookmark toggle gives its width to the address.
                if (roomy) {
                    InnovaIconButton(
                        if (bookmarked) InnovaIcons.Bookmark else InnovaIcons.BookmarkBorder,
                        stringResource(if (bookmarked) R.string.car_browser_remove_bookmark else R.string.car_browser_add_bookmark),
                        onClick = onToggleBookmark,
                        selected = bookmarked,
                    )
                }
                InnovaIconButton(
                    InnovaIcons.Star,
                    stringResource(R.string.car_browser_bookmarks),
                    onClick = onBookmarks,
                    selected = bookmarksOpen,
                    modifier = Modifier.testTag("browser_bookmarks_toggle"),
                )
                InnovaIconButton(
                    InnovaIcons.Fullscreen,
                    stringResource(R.string.car_browser_fullscreen),
                    onClick = onFullscreen,
                    modifier = Modifier.testTag("browser_fullscreen"),
                )
            }
        }
    }
}

/** Bar widths from which forward (roomy) and home (wide) are shown. */
private val BrowserBarRoomy = 560.dp
private val BrowserBarWide = 720.dp

/** "m.youtube.com/watch…" — scheme dropped for a calmer address field. */
internal fun displayUrl(url: String): String = url.removePrefix("https://").removePrefix("http://").removeSuffix("/")

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CarWebView(
    state: BrowserScreenState,
    onView: (WebView?) -> Unit,
    onHistory: (Boolean, Boolean) -> Unit,
    onLoading: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val onPhone = LocalDisplayTarget.current == DisplayTarget.PHONE
    val toast = LocalCarToast.current
    val blockedText = stringResource(R.string.car_browser_external_blocked)
    val failedText = stringResource(R.string.car_browser_external_failed)
    val errorText = stringResource(R.string.car_browser_error)
    val loadRequest by state.loadRequest.collectAsState()
    var handledRequest by remember { mutableIntStateOf(loadRequest) }
    var generation by remember { mutableIntStateOf(0) }
    var crashed by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<WebView?>(null) }
    val latestOnView by rememberUpdatedState(onView)
    val latestHistory by rememberUpdatedState(onHistory)
    val latestLoading by rememberUpdatedState(onLoading)

    LaunchedEffect(loadRequest, current) {
        val wv = current ?: return@LaunchedEffect
        if (loadRequest != handledRequest) {
            handledRequest = loadRequest
            wv.loadUrl(state.url.value)
        }
    }

    when {
        unavailable -> MessageView(InnovaIcons.Error, stringResource(R.string.car_browser_unavailable), modifier = modifier, tone = AlertTone.WARNING)
        crashed -> MessageView(
            InnovaIcons.Error,
            stringResource(R.string.car_browser_crashed),
            body = stringResource(R.string.car_browser_crashed_body),
            tone = AlertTone.WARNING,
            modifier = modifier.testTag("browser_crashed"),
            action = {
                SecondaryButton(stringResource(R.string.car_browser_reload), onClick = {
                    crashed = false
                    generation += 1
                }, icon = InnovaIcons.Refresh)
            },
        )
        else -> key(generation) {
            AndroidView(
                factory = { ctx ->
                    val container = FrameLayout(ctx)
                    val wv = runCatching { WebView(ctx) }.getOrNull()
                    if (wv == null) {
                        container.post { unavailable = true }
                        return@AndroidView container
                    }
                    configure(wv)
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val target = request.url?.toString() ?: return true
                            if (BrowserDefaults.isWebUrl(target)) return false
                            // App links (intent:, market:, tel:, …): phone preview may open them; the car screen never.
                            if (!onPhone) {
                                toast(blockedText)
                            } else if (!openExternal(context, target)) {
                                toast(failedText)
                            }
                            return true
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            latestLoading(true)
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            latestLoading(false)
                            state.onPageChanged(url, view.title)
                        }

                        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                            latestHistory(view.canGoBack(), view.canGoForward())
                            state.onPageChanged(url, view.title)
                        }

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) {
                                latestLoading(false)
                                toast(errorText)
                            }
                        }

                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            // The renderer crashed or was killed: this WebView is unusable. Drop it (onRelease destroys
                            // it) and offer a reload, instead of letting the app process die.
                            if (current === view) current = null
                            latestOnView(null)
                            crashed = true
                            return true
                        }
                    }
                    wv.webChromeClient = object : WebChromeClient() {
                        private var custom: android.view.View? = null
                        private var customCallback: CustomViewCallback? = null

                        override fun onReceivedTitle(view: WebView, title: String?) {
                            state.onPageChanged(view.url, title)
                        }

                        // Video "full screen" (YouTube and other players): the page hands over its video view, shown
                        // over the whole browser area. Without this the full-screen button did nothing and the
                        // video stayed a small box in the page.
                        override fun onShowCustomView(view: android.view.View, callback: CustomViewCallback) {
                            if (custom != null) {
                                callback.onCustomViewHidden()
                                return
                            }
                            custom = view
                            customCallback = callback
                            view.setBackgroundColor(android.graphics.Color.BLACK)
                            container.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                            wv.visibility = android.view.View.INVISIBLE
                            state.onFullscreenChanged(true) { onHideCustomView() }
                        }

                        override fun onHideCustomView() {
                            val v = custom ?: return
                            container.removeView(v)
                            custom = null
                            wv.visibility = android.view.View.VISIBLE
                            customCallback?.let { runCatching { it.onCustomViewHidden() } }
                            customCallback = null
                            state.onFullscreenChanged(false, null)
                        }
                    }
                    container.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    handledRequest = state.loadRequest.value
                    wv.loadUrl(state.url.value)
                    current = wv
                    latestOnView(wv)
                    container
                },
                onRelease = { container ->
                    val wv = container.getChildAt(0) as? WebView
                    if (wv != null) {
                        if (current === wv) current = null
                        latestOnView(null)
                        latestLoading(false)
                        // Stop sound and video immediately, then free the renderer.
                        runCatching {
                            wv.stopLoading()
                            wv.onPause()
                            wv.loadUrl("about:blank")
                            container.removeView(wv)
                            wv.destroy()
                        }
                    }
                },
                modifier = modifier.testTag("browser_webview"),
            )
        }
    }
}

/** Safe defaults: JavaScript on (sites need it), no file/content access, Safe Browsing on, no third-party cookies. */
@SuppressLint("SetJavaScriptEnabled")
private fun configure(wv: WebView) {
    wv.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        safeBrowsingEnabled = true
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mediaPlaybackRequiresUserGesture = true
        // Fit pages to the car screen: pages without a mobile viewport are zoomed out to the screen width instead of
        // being cut off at 980 px; pinch zoom stays possible (no on-screen zoom buttons).
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        // User agent: the WebView default (mobile Chrome based). Not changed unless a site is shown to break.
    }
    runCatching {
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, false)
    }
    wv.isFocusable = true
    wv.isFocusableInTouchMode = true
}

/** Opens an app link on the phone. `intent:` URIs are sanitised (browsable only, no explicit component). */
private fun openExternal(context: Context, url: String): Boolean {
    val intent = runCatching {
        if (url.startsWith("intent:", ignoreCase = true)) {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                component = null
                selector = null
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        }
    }.getOrNull() ?: return false
    if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
