package com.innova.drive.ui.car.state

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.innova.drive.ui.car.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A browser bookmark (title as the user / page gave it, absolute http(s) URL). */
data class Bookmark(val title: String, val url: String)

/** Local bookmark storage for the park-only browser. */
interface BookmarkStore {
    val bookmarks: Flow<List<Bookmark>>
    suspend fun add(bookmark: Bookmark)
    suspend fun remove(url: String)
}

object BrowserDefaults {
    const val YOUTUBE_HOME = "https://m.youtube.com/"
    const val GOOGLE_HOME = "https://www.google.com/"

    /** tabii (TRT) answered HTTP 200 with an HTML page when checked on 2026-12-10; not tested inside a WebView. */
    const val TABII_HOME = "https://www.tabii.com/"

    /** Seeded once on first use; the user can remove them. Titles are brand names (not translated). */
    val bookmarks: List<Bookmark> = listOf(
        Bookmark("Google", GOOGLE_HOME),
        Bookmark("YouTube", YOUTUBE_HOME),
        Bookmark("tabii (TRT)", TABII_HOME),
    )

    /** Google search URL for free text typed into the address field. */
    fun searchUrl(query: String): String = "https://www.google.com/search?q=" + Uri.encode(query)

    /**
     * Address-field input → URL. "example.com" / "https://x" → https URL, anything with spaces or without a dot →
     * Google search. Only http/https are ever produced (no file:, content:, javascript:).
     */
    fun resolveInput(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        val lower = t.lowercase()
        if (lower.startsWith("https://") || lower.startsWith("http://")) return t
        if (!t.contains(' ') && t.contains('.') && !t.contains(':')) return "https://$t"
        return searchUrl(t)
    }

    /** Whether the WebView itself may load [url] (everything else is an external app scheme). */
    fun isWebUrl(url: String): Boolean {
        val l = url.lowercase()
        return l.startsWith("https://") || l.startsWith("http://") || l == "about:blank"
    }
}

/** In-memory store (tests, previews). */
class InMemoryBookmarkStore(initial: List<Bookmark> = BrowserDefaults.bookmarks) : BookmarkStore {
    private val state = MutableStateFlow(initial)
    override val bookmarks: Flow<List<Bookmark>> = state
    override suspend fun add(bookmark: Bookmark) {
        state.value = state.value.filterNot { it.url == bookmark.url } + bookmark
    }
    override suspend fun remove(url: String) {
        state.value = state.value.filterNot { it.url == url }
    }
}

/**
 * SharedPreferences-backed bookmarks (one private file, no network). Defaults are seeded once; removing them sticks.
 * Encoding: one bookmark per line, `title<TAB>url`; tabs/newlines in titles are replaced by spaces.
 */
class SharedPrefsBookmarkStore(context: Context) : BookmarkStore {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val defaults: List<Bookmark> = context.applicationContext.resources.let { r ->
        listOf(
            Bookmark(r.getString(R.string.car_bookmark_google), BrowserDefaults.GOOGLE_HOME),
            Bookmark(r.getString(R.string.car_bookmark_youtube), BrowserDefaults.YOUTUBE_HOME),
            Bookmark(r.getString(R.string.car_bookmark_tabii), BrowserDefaults.TABII_HOME),
        )
    }

    private val state = MutableStateFlow(read())
    override val bookmarks: Flow<List<Bookmark>> = state

    private fun read(): List<Bookmark> {
        if (!prefs.getBoolean(KEY_SEEDED, false)) {
            write(defaults)
            return defaults
        }
        return decode(prefs.getString(KEY_LIST, null))
    }

    private fun write(list: List<Bookmark>) {
        prefs.edit().putBoolean(KEY_SEEDED, true).putString(KEY_LIST, encode(list)).apply()
    }

    override suspend fun add(bookmark: Bookmark) {
        val list = state.value.filterNot { it.url == bookmark.url } + bookmark
        state.value = list
        write(list)
    }

    override suspend fun remove(url: String) {
        val list = state.value.filterNot { it.url == url }
        state.value = list
        write(list)
    }

    companion object {
        private const val FILE = "innova_car_browser"
        private const val KEY_SEEDED = "seeded"
        private const val KEY_LIST = "bookmarks"

        fun encode(list: List<Bookmark>): String =
            list.joinToString("\n") { b -> b.title.replace('\t', ' ').replace('\n', ' ') + "\t" + b.url.replace("\t", "").replace("\n", "") }

        fun decode(raw: String?): List<Bookmark> = raw.orEmpty().lines().mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) return@mapNotNull null
            val url = line.substring(i + 1)
            if (!BrowserDefaults.isWebUrl(url)) null else Bookmark(line.substring(0, i), url)
        }
    }
}

/**
 * Browser session state that survives the WebView leaving composition (gate closed, section change): the URL to
 * (re)open. The WebView itself is created/destroyed by the UI behind the video gate. [home] is the start page and
 * the target of the home button: Google for the Tarayıcı section, m.youtube.com for the YouTube kiosk.
 */
class BrowserScreenState(
    private val scope: CoroutineScope,
    private val store: BookmarkStore,
    val home: String = BrowserDefaults.GOOGLE_HOME,
) {
    val bookmarks: StateFlow<List<Bookmark>> = store.bookmarks.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _url = MutableStateFlow(home)
    /** URL the WebView should show; updated as the user navigates. */
    val url: StateFlow<String> = _url.asStateFlow()

    private val _loadRequest = MutableStateFlow(0)
    /** Incremented when [open] asks the WebView to load [url] (as opposed to the page navigating by itself). */
    val loadRequest: StateFlow<Int> = _loadRequest.asStateFlow()

    private val _title = MutableStateFlow<String?>(null)
    val title: StateFlow<String?> = _title.asStateFlow()

    private val _fullscreen = MutableStateFlow(false)
    /** A page video is in full screen (WebChromeClient custom view); Back leaves it first. */
    val fullscreen: StateFlow<Boolean> = _fullscreen.asStateFlow()
    private var exitFullscreenAction: (() -> Unit)? = null

    fun onFullscreenChanged(on: Boolean, exit: (() -> Unit)?) {
        _fullscreen.value = on
        exitFullscreenAction = if (on) exit else null
    }

    fun exitFullscreen() {
        exitFullscreenAction?.invoke()
        exitFullscreenAction = null
        _fullscreen.value = false
    }

    fun open(url: String) {
        if (!BrowserDefaults.isWebUrl(url)) return
        _url.value = url
        _loadRequest.value += 1
    }

    fun goHome() = open(home)

    fun openInput(input: String) {
        BrowserDefaults.resolveInput(input)?.let(::open)
    }

    /** Called by the WebView client when the page changed by itself. */
    fun onPageChanged(url: String?, title: String?) {
        if (url != null && BrowserDefaults.isWebUrl(url) && url != "about:blank") _url.value = url
        _title.value = title
    }

    fun toggleBookmark(url: String, title: String?) {
        scope.launch {
            if (bookmarks.value.any { it.url == url }) {
                store.remove(url)
            } else {
                val host = runCatching { Uri.parse(url).host }.getOrNull()
                store.add(Bookmark(title?.takeIf { it.isNotBlank() } ?: host ?: url, url))
            }
        }
    }

    fun removeBookmark(url: String) {
        scope.launch { store.remove(url) }
    }
}
