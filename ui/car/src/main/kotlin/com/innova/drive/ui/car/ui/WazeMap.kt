package com.innova.drive.ui.car.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.innova.drive.ui.car.state.WazeEmbed

/** Page state of the embedded Waze Live Map. */
enum class WazeMapLoad { LOADING, READY, FAILED }

/**
 * Waze Live Map WebView (official embed, no key), shared by the car Trafik section and the phone traffic screen.
 *
 * Hardening: no file / content access, Safe Browsing, no pop-up windows, no geolocation / camera / microphone
 * permission, no file chooser, no third-party cookies, media only after a user gesture. Only `https://embed.waze.com`
 * documents are ever shown at top level: every other navigation ("Waze'de aç", app links, redirects) is refused and
 * nothing is opened instead. With [allowTextInput] false (car screen) the view never takes input focus, so no
 * keyboard can appear and the page cannot be typed into; touch pan / pinch still work.
 *
 * Loading a new [url] reloads the page in place; to start over after [WazeMapLoad.FAILED] the caller re-keys this
 * composable. The WebView is destroyed when it leaves composition.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun WazeMapWebView(
    url: String,
    allowTextInput: Boolean,
    onLoad: (WazeMapLoad) -> Unit,
    modifier: Modifier = Modifier,
    /** Change to reload [url] even if it did not change (re-centre after the user panned away). */
    reloadToken: Int = 0,
) {
    val page = "$url#$reloadToken"
    val latestOnLoad by rememberUpdatedState(onLoad)
    AndroidView(
        factory = { ctx ->
            val container = FrameLayout(ctx)
            val wv = runCatching { WebView(ctx) }.getOrNull()
            if (wv == null) {
                // No WebView provider (disabled / updating): same short error as a failed load.
                container.post { latestOnLoad(WazeMapLoad.FAILED) }
                return@AndroidView container
            }
            configureWazeWebView(wv, allowTextInput)
            wv.webViewClient = object : WebViewClient() {
                private var failed = false

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val target = request.url?.toString()
                    // true = refused. Nothing leaves the embed and nothing is opened elsewhere.
                    if (!request.isForMainFrame) return !WazeEmbed.isAllowedSubFrame(target)
                    if (WazeEmbed.isAllowedPage(target)) return false
                    // The embed itself redirecting elsewhere means there is no map to show: say so instead of spinning.
                    if (request.isRedirect) {
                        failed = true
                        latestOnLoad(WazeMapLoad.FAILED)
                    }
                    return true
                }

                override fun onPageStarted(view: WebView, pageUrl: String?, favicon: Bitmap?) {
                    if (!WazeEmbed.isAllowedPage(pageUrl)) {
                        // Defence in depth: a top-level document that is not the embed is never displayed.
                        view.stopLoading()
                        failed = true
                        latestOnLoad(WazeMapLoad.FAILED)
                        return
                    }
                    failed = false
                    latestOnLoad(WazeMapLoad.LOADING)
                }

                override fun onPageFinished(view: WebView, pageUrl: String?) {
                    if (!failed && WazeEmbed.isAllowedPage(pageUrl)) latestOnLoad(WazeMapLoad.READY)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        failed = true
                        latestOnLoad(WazeMapLoad.FAILED)
                    }
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                    if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                        failed = true
                        latestOnLoad(WazeMapLoad.FAILED)
                    }
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    // The renderer died: this WebView is unusable. Report a failure; the retry re-creates it.
                    failed = true
                    latestOnLoad(WazeMapLoad.FAILED)
                    return true
                }
            }
            wv.webChromeClient = object : WebChromeClient() {
                override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                    callback?.invoke(origin, false, false)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.deny()
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?,
                ): Boolean = false

                override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean = false
            }
            // Pan / pinch belong to the map, not to a scrolling parent (phone list).
            wv.setOnTouchListener { v, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
            container.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            wv.tag = page
            latestOnLoad(WazeMapLoad.LOADING)
            wv.loadUrl(url)
            container
        },
        update = { container ->
            val wv = container.getChildAt(0) as? WebView ?: return@AndroidView
            if (wv.tag != page && WazeEmbed.isAllowedPage(url)) {
                wv.tag = page
                wv.loadUrl(url)
            }
        },
        onRelease = { container ->
            val wv = container.getChildAt(0) as? WebView ?: return@AndroidView
            runCatching {
                wv.stopLoading()
                wv.onPause()
                container.removeView(wv)
                wv.destroy()
            }
        },
        modifier = modifier.testTag("waze_map_webview"),
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWazeWebView(wv: WebView, allowTextInput: Boolean) {
    wv.settings.apply {
        javaScriptEnabled = true // the Live Map is a JavaScript app
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        safeBrowsingEnabled = true
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mediaPlaybackRequiresUserGesture = true
        setGeolocationEnabled(false)
        builtInZoomControls = false
        displayZoomControls = false
    }
    runCatching {
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, false)
    }
    wv.isFocusable = allowTextInput
    wv.isFocusableInTouchMode = allowTextInput
    if (!allowTextInput) {
        // No text selection / context menu on the car screen either.
        wv.isLongClickable = false
        wv.setOnLongClickListener { true }
    }
}
