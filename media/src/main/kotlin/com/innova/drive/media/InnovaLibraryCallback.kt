package com.innova.drive.media

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope

/**
 * Media3 library callback: browse tree, search, id → playable resolution and playback resumption.
 * All heavy work runs in [scope] (service lifetime) via coroutines.
 */
@UnstableApi
internal class InnovaLibraryCallback(
    private val context: Context,
    private val tree: MediaLibraryTree,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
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
        when (val r = tree.children(parentId, page, pageSize)) {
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
                session.notifySearchResultChanged(browser, query, r.value, params)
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
        if (resolved.isEmpty() && mediaItems.isNotEmpty()) {
            throw UnsupportedOperationException(context.getString(R.string.media_error_not_found))
        }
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
        if (resolved.isEmpty()) {
            throw UnsupportedOperationException(context.getString(R.string.media_error_not_found))
        }
        val index = if (resolved.size == mediaItems.size) startIndex.coerceIn(0, resolved.size - 1) else 0
        tree.expandForPlayback(resolved, index, startPositionMs)
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.listenableFuture {
        tree.resumptionItems()
            ?: throw UnsupportedOperationException(context.getString(R.string.media_error_nothing_to_resume))
    }

    private suspend fun resolveOne(requested: MediaItem, trustedCaller: Boolean): MediaItem? {
        // Voice search ("Hey Google, play …") arrives as an item with only a search query.
        val query = requested.requestMetadata.searchQuery
        if (requested.mediaId.isEmpty() || requested.mediaId == MediaItem.DEFAULT_MEDIA_ID) {
            if (query != null) return tree.resolveSearchPlay(query)
        }
        tree.resolve(requested, trustedCaller)?.let { return it }
        // Our own UI may hand over fully specified items (e.g. a URI it already resolved).
        return requested.takeIf { trustedCaller && it.localConfiguration != null }
    }
}
