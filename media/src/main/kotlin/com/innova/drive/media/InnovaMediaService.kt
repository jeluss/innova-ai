package com.innova.drive.media

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Tier 1 of ARCHITECTURE §1: the single Media3 [MediaLibraryService]. Appears in the Android Auto
 * media launcher, works next to Google Maps (Coolwalk) and with steering-wheel keys.
 * One ExoPlayer; Media3 handles audio focus, so navigation prompts duck and calls pause.
 */
@UnstableApi
@AndroidEntryPoint
class InnovaMediaService : MediaLibraryService() {

    @Inject lateinit var radioRepository: RadioRepository
    @Inject lateinit var localMediaRepository: LocalMediaRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var okHttpClient: OkHttpClient

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaLibrarySession? = null
    private var exoPlayer: ExoPlayer? = null
    private lateinit var tree: MediaLibraryTree
    private lateinit var history: PlaybackHistoryStore
    private var lastRecordedMediaId: String? = null
    private var player: Player? = null
    @Volatile private var favoriteButtons: List<CommandButton> = emptyList()

    override fun onCreate() {
        super.onCreate()
        history = PlaybackHistoryStore.create(this)
        tree = MediaLibraryTree(
            context = this,
            radio = radioRepository,
            local = localMediaRepository,
            history = history,
            artworkEnabled = { !currentSettings().lowDataMode },
        )

        // Live streams must not be cut by the app-wide call timeout nor written to the HTTP cache.
        val streamClient = okHttpClient.newBuilder()
            .cache(null)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(STREAM_READ_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
        val httpFactory = OkHttpDataSource.Factory(streamClient)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer = exo
        exo.addListener(PlaybackSideEffects(exo))

        val player = ResilientPlayer.wrap(this, exo, isLive = tree::isLive)
        this.player = player
        val bitmapLoader = CacheBitmapLoader(
            DataSourceBitmapLoader(
                DataSourceBitmapLoader.DEFAULT_EXECUTOR_SERVICE.get(),
                DefaultDataSource.Factory(this, OkHttpDataSource.Factory(okHttpClient)),
                null,
                ARTWORK_MAX_PX,
            ),
        )

        val playlistClient = okHttpClient.newBuilder()
            .callTimeout(PLAYLIST_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
        val callback = InnovaLibraryCallback(
            context = this,
            tree = tree,
            scope = scope,
            streamResolver = StreamUrlResolver { url -> fetchPlaylist(playlistClient, url) },
            resumeAllowed = { currentSettings().resumePlaybackOnConnect },
            favorites = FavoriteToggler(tree, radioRepository),
            mediaButtons = { favoriteButtons },
            onFavoriteChanged = { refreshFavoriteButtons() },
        )
        val builder = MediaLibrarySession.Builder(this, player, callback)
            .setBitmapLoader(bitmapLoader)
            .setLibraryErrorReplicationMode(MediaLibrarySession.LIBRARY_ERROR_REPLICATION_MODE_NON_FATAL)
        launchIntent()?.let(builder::setSessionActivity)
        session = builder.build()

        restoreLastPlayed(player)
        observeFavorites()
    }

    /** Keeps the heart button and the "Favoriler" tab in sync with the favourites list (phone or car changes). */
    private fun observeFavorites() {
        scope.launch {
            radioRepository.favorites
                .catch { /* repository failure: keep the current buttons */ }
                .collect { list ->
                    refreshFavoriteButtons()
                    session?.notifyChildrenChanged(MediaId.RADIO_FAVORITES, list.size.coerceAtLeast(1), null)
                }
        }
    }

    private fun refreshFavoriteButtons() {
        scope.launch {
            val station = MediaId.parse(player?.currentMediaItem?.mediaId) as? MediaId.Station
            val favorite = station != null && runCatching { tree.isFavorite(station.stationId) }.getOrDefault(false)
            val buttons = FavoriteAction.buttons(this@InnovaMediaService, isStation = station != null, isFavorite = favorite)
            if (buttons == favoriteButtons) return@launch
            favoriteButtons = buttons
            session?.setMediaButtonPreferences(buttons)
        }
    }

    /** Small playlist file (`.pls` / `.m3u`) behind a station link; null on any failure. */
    private suspend fun fetchPlaylist(client: OkHttpClient, url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val type = body.contentType()?.toString()?.lowercase().orEmpty()
                if (type.startsWith("audio/") && !type.contains("mpegurl") && !type.contains("scpls")) return@use null
                val source = body.source()
                source.request(StreamUrlResolver.MAX_PLAYLIST_BYTES + 1)
                if (source.buffer.size > StreamUrlResolver.MAX_PLAYLIST_BYTES) null else source.buffer.readUtf8()
            }
        }.getOrNull()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        exoPlayer?.let { persistPosition(it) }
        session?.run {
            player.release()
            release()
        }
        session = null
        exoPlayer = null
        player = null
        scope.cancel()
        super.onDestroy()
    }

    /** Prepares (never auto-plays) the last item when the user enabled "resume on connect". */
    private fun restoreLastPlayed(player: Player) {
        scope.launch {
            if (!currentSettings().resumePlaybackOnConnect) return@launch
            if (player.mediaItemCount > 0) return@launch
            val items = tree.resumptionItems() ?: return@launch
            if (player.mediaItemCount > 0) return@launch // a controller was faster
            player.setMediaItems(items.mediaItems, items.startIndex, items.startPositionMs)
            player.playWhenReady = false
            player.prepare()
        }
    }

    private suspend fun currentSettings(): AppSettings =
        runCatching { withTimeoutOrNull(SETTINGS_TIMEOUT_MS) { settingsRepository.settings.first() } }.getOrNull()
            ?: AppSettings()

    private fun launchIntent(): PendingIntent? {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun persistPosition(exo: Player) {
        val item = exo.currentMediaItem ?: return
        if (tree.isLive(item)) return
        val position = exo.currentPosition.coerceAtLeast(0L)
        history.updatePosition(item.mediaId, position)
        val uri = (MediaId.parse(item.mediaId) as? MediaId.LocalItem)?.uri ?: return
        scope.launch(Dispatchers.IO) { runCatching { localMediaRepository.savePosition(uri, position) } }
    }

    /** History, "Son dinlenenler" and Radio Browser click reporting once playback really starts. */
    private inner class PlaybackSideEffects(private val exo: Player) : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) recordCurrent() else persistPosition(exo)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (exo.isPlaying) recordCurrent()
            refreshFavoriteButtons()
        }

        private fun recordCurrent() {
            val item = exo.currentMediaItem ?: return
            if (item.mediaId == lastRecordedMediaId) return
            lastRecordedMediaId = item.mediaId
            tree.historyEntryFor(item, positionMs = 0L)?.let(history::record)
            val stationId = (MediaId.parse(item.mediaId) as? MediaId.Station)?.stationId ?: return
            val station = tree.stationFor(item.mediaId)
            scope.launch(Dispatchers.IO) {
                if (station != null) runCatching { radioRepository.markPlayed(station) }
                runCatching { radioRepository.reportClick(stationId) } // best effort (Radio Browser etiquette)
            }
        }
    }

    private companion object {
        const val STREAM_READ_TIMEOUT_S = 20L
        const val SETTINGS_TIMEOUT_MS = 2_000L
        const val ARTWORK_MAX_PX = 512
        const val PLAYLIST_TIMEOUT_S = 8L
    }
}
