package com.innova.drive.media

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope

/**
 * Media3 library callback: browse tree, search, id → playable resolution, playback resumption and the favourite
 * custom action. All heavy work runs in [scope] (service lifetime) via coroutines.
 */
@UnstableApi
internal class InnovaLibraryCallback(
    private val context: Context,
    private val tree: MediaLibraryTree,
    private val scope: CoroutineScope,
    /** Plays the first entry of `.pls` / plain `.m3u` station links. */
    private val streamResolver: StreamUrlResolver? = null,
    /** "Bağlanınca çalmaya devam et": without it, media-button / system resumption does nothing. */
    private val resumeAllowed: suspend () -> Boolean = { true },
    private val favorites: FavoriteToggler? = null,
    /** Current favourite button(s) for the playing item (see [FavoriteAction]). */
    private val mediaButtons: () -> List<CommandButton> = { emptyList() },
    /** Called after the favourite state changed (refresh buttons + the Favoriler tab). */
    private val onFavoriteChanged: (favorite: Boolean) -> Unit = {},
) : MediaLibrarySession.Callback {

    /** Root-children limit per browser (root hint, typically 4 on Android Auto). */
    private val rootLimits = ConcurrentHashMap<String, Int>()

    private fun MediaSession.ControllerInfo.key() = "$packageName#$uid"

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(FavoriteAction.command)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .setMediaButtonPreferences(mediaButtons())
            .build()
    }

    override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        rootLimits.remove(controller.key())
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        params?.extras?.let { hints ->
            val limit = hints.getInt(MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT, 0)
            if (limit > 0) rootLimits[browser.key()] = limit
            ArtworkUris.onArtSizeHint(hints.getInt(MediaConstants.EXTRAS_KEY_MEDIA_ART_SIZE_PIXELS, 0))
        }
        val rootParams = LibraryParams.Builder()
            .setOffline(params?.isOffline ?: false)
            .setRecent(false)
            .setExtras(tree.rootExtras())
            .build()
        if (params?.isRecent == true) {
            // System "recent media" request (e.g. AA resumption card): expose the history node as root.
            return scope.listenableFuture {
                when (val r = tree.item(MediaId.HISTORY)) {
                    is TreeResult.Ok -> LibraryResult.ofItem(r.value, LibraryParams.Builder().setRecent(true).setExtras(tree.rootExtras()).build())
                    is TreeResult.Failed -> LibraryResult.ofError(r.error)
                }
            }
        }
        return Futures.immediateFuture(LibraryResult.ofItem(tree.rootItem(), rootParams))
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.listenableFuture {
        when (val r = tree.item(mediaId)) {
            is TreeResult.Ok -> LibraryResult.ofItem(r.value, null)
            is TreeResult.Failed -> LibraryResult.ofError(r.error)
        }
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.listenableFuture {
        val limit = rootLimits[browser.key()] ?: MediaLibraryTree.DEFAULT_ROOT_LIMIT
        when (val r = tree.children(parentId, page, pageSize, rootLimit = limit)) {
            is TreeResult.Ok -> LibraryResult.ofItemList(r.value, params)
            is TreeResult.Failed -> LibraryResult.ofError(r.error)
        }
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.listenableFuture {
        when (val r = tree.search(query)) {
            is TreeResult.Ok -> {
                // At least one row ("no results" explanation) so the host always has something to show.
                session.notifySearchResultChanged(browser, query, maxOf(r.value, 1), params)
                LibraryResult.ofVoid(params)
            }
            is TreeResult.Failed -> LibraryResult.ofError(r.error)
        }
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.listenableFuture {
        when (val r = tree.searchResults(query, page, pageSize)) {
            is TreeResult.Ok -> LibraryResult.ofItemList(r.value, params)
            is TreeResult.Failed -> LibraryResult.ofError(r.error)
        }
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = scope.listenableFuture {
        val trustedCaller = controller.packageName == context.packageName
        val resolved = mediaItems.mapNotNull { requested -> resolveOne(requested, trustedCaller) }
        if (resolved.isEmpty() && mediaItems.isNotEmpty()) failWith(mediaSession, controller, mediaItems)
        resolved.toMutableList()
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.listenableFuture {
        val trustedCaller = controller.packageName == context.packageName
        val resolved = mediaItems.mapNotNull { resolveOne(it, trustedCaller) }
        if (resolved.isEmpty()) failWith(mediaSession, controller, mediaItems)
        val index = if (resolved.size == mediaItems.size) startIndex.coerceIn(0, resolved.size - 1) else 0
        val expanded = tree.expandForPlayback(resolved, index, startPositionMs)
        resolvePlaylistLink(expanded)
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.listenableFuture {
        // Media buttons (steering wheel / Bluetooth "play" after the app was killed) and system resumption.
        // Some head units send PLAY by themselves on connect, so this honours the user's resume setting.
        if (!resumeAllowed()) throw UnsupportedOperationException(context.getString(R.string.media_error_resume_disabled))
        val items = tree.resumptionItems()
            ?: throw UnsupportedOperationException(context.getString(R.string.media_error_nothing_to_resume))
        resolvePlaylistLink(items)
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction != FavoriteAction.ACTION || favorites == null) {
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
        val mediaId = session.player.currentMediaItem?.mediaId
        return scope.listenableFuture {
            when (val favorite = favorites.toggle(mediaId)) {
                null -> SessionResult(SessionError(SessionError.ERROR_NOT_SUPPORTED, context.getString(R.string.media_favorite_unavailable)))
                else -> {
                    onFavoriteChanged(favorite)
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
            }
        }
    }

    /** Replaces a `.pls` / `.m3u` link of the item that will start playing with its stream URL. */
    private suspend fun resolvePlaylistLink(items: MediaSession.MediaItemsWithStartPosition): MediaSession.MediaItemsWithStartPosition {
        val resolver = streamResolver ?: return items
        val index = items.startIndex.coerceIn(0, (items.mediaItems.size - 1).coerceAtLeast(0))
        val start = items.mediaItems.getOrNull(index) ?: return items
        if (!tree.isLive(start)) return items
        val resolved = resolver.resolve(start)
        if (resolved === start) return items
        val list = items.mediaItems.toMutableList().also { it[index] = resolved }
        return MediaSession.MediaItemsWithStartPosition(list, items.startIndex, items.startPositionMs)
    }

    /** Tells the controller why nothing plays (AA shows the message on the media card), then fails the request. */
    private fun failWith(session: MediaSession, controller: MediaSession.ControllerInfo, requested: List<MediaItem>): Nothing {
        val first = requested.firstOrNull()
        val query = first?.requestMetadata?.searchQuery
        val message = when {
            MediaId.parse(first?.mediaId) is MediaId.Info -> context.getString(R.string.media_info_not_playable)
            !query.isNullOrBlank() -> context.getString(R.string.media_error_voice_no_match, query.trim())
            else -> context.getString(R.string.media_error_not_found)
        }
        runCatching { session.sendError(controller, SessionError(SessionError.ERROR_BAD_VALUE, message)) }
        throw UnsupportedOperationException(message)
    }

    private suspend fun resolveOne(requested: MediaItem, trustedCaller: Boolean): MediaItem? {
        // Voice search ("Hey Google, play …") arrives as an item with only a search query (+ voice extras).
        val query = requested.requestMetadata.searchQuery
        if (requested.mediaId.isEmpty() || requested.mediaId == MediaItem.DEFAULT_MEDIA_ID) {
            if (query != null) return tree.resolveSearchPlay(query, requested.requestMetadata.extras)
        }
        tree.resolve(requested, trustedCaller)?.let { return it }
        // Our own UI may hand over fully specified items (e.g. a URI it already resolved).
        return requested.takeIf { trustedCaller && it.localConfiguration != null }
    }
}
