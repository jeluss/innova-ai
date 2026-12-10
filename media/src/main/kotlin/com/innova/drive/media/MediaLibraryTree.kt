package com.innova.drive.media

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Result of a browse-tree request: either items or a user-presentable [SessionError]. */
sealed interface TreeResult<out T> {
    data class Ok<T>(val value: T) : TreeResult<T>
    data class Failed(val error: SessionError) : TreeResult<Nothing>
}

/**
 * Builds the Media3 browse tree (ARCHITECTURE §6) from the [RadioRepository] and
 * [LocalMediaRepository] contracts, and resolves media ids back into playable [MediaItem]s
 * (Android Auto and legacy controllers send only the id).
 *
 * Everything shown comes from the repositories or the user's own playback history; nothing is
 * invented. Independent from the session so it can be unit-tested.
 */
class MediaLibraryTree(
    private val context: Context,
    private val radio: RadioRepository,
    private val local: LocalMediaRepository,
    private val history: PlaybackHistoryStore,
    /** False in low-data mode: no artwork URLs are handed out (ARCHITECTURE §3). */
    private val artworkEnabled: suspend () -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis,
    /** Remote artwork URL → local URI Android Auto can load (see [ArtworkProvider]). */
    private val artworkUri: (String?) -> Uri? = { ArtworkUris.contentUriFor(context, it) },
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val stations = ConcurrentHashMap<String, RadioStation>()
    /** Station id → id of the list it was last browsed in (used to build a skip-able queue). */
    private val stationContainer = ConcurrentHashMap<String, String>()
    private val containerStations = ConcurrentHashMap<String, List<String>>()
    private val localItems = ConcurrentHashMap<String, LocalMediaItem>()
    private val folderItems = ConcurrentHashMap<String, List<String>>()
    @Volatile private var lastSearch: Pair<String, List<RadioStation>>? = null

    // ------------------------------------------------------------------ browse

    fun rootItem(): MediaItem = browsable(
        id = MediaId.ROOT,
        title = context.getString(R.string.media_root_title),
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    )

    /** Root extras: default content style for AA (grid for stations, list for folders). */
    fun rootExtras(): Bundle = Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        // Shows the search button in Android Auto's browse view (legacy key, read by AA).
        putBoolean(EXTRA_SEARCH_SUPPORTED, true)
    }

    /** The root tabs in priority order (a host with a lower root limit gets the first ones + "Diğer"). */
    private fun tabs(): List<MediaItem> = listOf(favoritesNode(), radioNode(), historyNode(), localNode())

    /**
     * Root children for a host that allows [limit] root children (hint `EXTRAS_KEY_ROOT_CHILDREN_LIMIT`, normally 4).
     * All tabs are browsable, as AA requires (`ROOT_CHILDREN_SUPPORTED_FLAGS` = browsable).
     */
    fun rootChildren(limit: Int): List<MediaItem> {
        val all = tabs()
        val max = if (limit <= 0) DEFAULT_ROOT_LIMIT else limit
        if (all.size <= max) return all
        return all.take(max - 1) + moreNode()
    }

    suspend fun item(rawId: String): TreeResult<MediaItem> {
        val id = MediaId.parse(rawId) ?: return notFound()
        val art = artworkEnabled()
        val item = when (id) {
            MediaId.Root -> rootItem()
            MediaId.Radio -> radioNode()
            MediaId.RadioFavorites -> favoritesNode()
            MediaId.RadioRecents -> radioRecentsNode()
            is MediaId.RadioCategoryNode -> categoryNode(id.category)
            MediaId.Local -> localNode()
            MediaId.History -> historyNode()
            MediaId.More -> moreNode()
            is MediaId.Info -> null
            is MediaId.LocalFolder -> localFolderNode(id.folderUri, name = Uri.parse(id.folderUri).lastPathSegment ?: id.folderUri, count = null)
            is MediaId.Station -> findStation(id.stationId)?.let { stationItem(it, art) }
                ?: history.find(id.raw)?.let { historyItem(it, art) }
            is MediaId.LocalItem -> localItems[id.uri]?.let(::localItem) ?: history.find(id.raw)?.let { historyItem(it, art) }
        }
        return item?.let { TreeResult.Ok(it) } ?: notFound()
    }

    suspend fun children(
        parentId: String,
        page: Int = 0,
        pageSize: Int = Int.MAX_VALUE,
        rootLimit: Int = DEFAULT_ROOT_LIMIT,
    ): TreeResult<List<MediaItem>> {
        val id = MediaId.parse(parentId) ?: return notFound()
        val all: TreeResult<List<MediaItem>> = when (id) {
            MediaId.Root -> TreeResult.Ok(rootChildren(rootLimit))
            MediaId.More -> {
                val max = if (rootLimit <= 0) DEFAULT_ROOT_LIMIT else rootLimit
                val all = tabs()
                TreeResult.Ok(if (all.size > max) all.drop(max - 1) else all)
            }
            MediaId.Radio -> TreeResult.Ok(
                listOf(radioRecentsNode().withGroup(context.getString(R.string.media_group_shortcuts))) +
                    RadioCategory.entries.map { categoryNode(it).withGroup(context.getString(R.string.media_group_genres)) },
            )
            MediaId.RadioFavorites -> TreeResult.Ok(
                stationItems(id.raw, radio.favorites.firstOrEmpty())
                    .ifEmpty { listOf(info("favorites", R.string.media_empty_favorites_title, R.string.media_empty_favorites_text)) },
            )
            MediaId.RadioRecents -> TreeResult.Ok(
                stationItems(id.raw, radio.recents.firstOrEmpty())
                    .ifEmpty { listOf(info("recents", R.string.media_empty_recents_title, R.string.media_empty_recents_text)) },
            )
            is MediaId.RadioCategoryNode -> when (val r = radio.stations(id.category)) {
                is DataResult.Success -> TreeResult.Ok(categoryItems(id.raw, r.data))
                is DataResult.Error -> r.cached?.let { TreeResult.Ok(categoryItems(id.raw, it)) } ?: TreeResult.Failed(r.error.toSessionError())
            }
            MediaId.Local -> TreeResult.Ok(
                local.folders.firstOrEmpty().map { localFolderNode(it.uri, it.name, it.itemCount) }
                    .ifEmpty { listOf(info("local", R.string.media_empty_local_title, R.string.media_empty_local_text)) },
            )
            is MediaId.LocalFolder -> when (val r = local.items(id.folderUri, LocalMediaKind.AUDIO)) {
                is DataResult.Success -> TreeResult.Ok(folderItems(id.folderUri, r.data))
                is DataResult.Error -> r.cached?.let { TreeResult.Ok(folderItems(id.folderUri, it)) } ?: TreeResult.Failed(r.error.toSessionError())
            }
            MediaId.History -> {
                val art = artworkEnabled()
                val entries = history.entries()
                TreeResult.Ok(
                    entries.map { historyItem(it, art, group = dayGroup(it.playedAtMillis)) }
                        .ifEmpty { listOf(info("history", R.string.media_empty_history_title, R.string.media_empty_history_text)) },
                )
            }
            is MediaId.Station, is MediaId.LocalItem, is MediaId.Info -> return notFound()
        }
        return when (all) {
            is TreeResult.Failed -> all
            is TreeResult.Ok -> TreeResult.Ok(all.value.page(page, pageSize))
        }
    }

    private suspend fun categoryItems(containerId: String, list: List<RadioStation>): List<MediaItem> =
        stationItems(containerId, list).ifEmpty { listOf(info("category", R.string.media_empty_category_title, R.string.media_empty_category_text)) }

    private fun folderItems(folderUri: String, items: List<LocalMediaItem>): List<MediaItem> =
        localItemsOf(folderUri, items).ifEmpty { listOf(info("folder", R.string.media_empty_folder_title, R.string.media_empty_folder_text)) }

    /** "Bugün" / "Dün" / "Daha önce" for history rows (contiguous because history is newest first). */
    private fun dayGroup(playedAtMillis: Long): String {
        val z = zone()
        val today = Instant.ofEpochMilli(clock()).atZone(z).toLocalDate()
        val day = Instant.ofEpochMilli(playedAtMillis).atZone(z).toLocalDate()
        return context.getString(
            when {
                !day.isBefore(today) -> R.string.media_group_today
                day == today.minusDays(1) -> R.string.media_group_yesterday
                else -> R.string.media_group_earlier
            },
        )
    }

    // ------------------------------------------------------------------ search

    /** Runs a radio search; results are cached for [searchResults]. Returns the number of hits. */
    suspend fun search(query: String): TreeResult<Int> {
        val q = query.trim()
        if (q.isEmpty()) {
            lastSearch = q to emptyList()
            return TreeResult.Ok(0)
        }
        return when (val r = radio.search(q)) {
            is DataResult.Success -> {
                lastSearch = q to r.data
                TreeResult.Ok(r.data.size)
            }
            is DataResult.Error -> {
                val cached = r.cached
                if (cached != null) {
                    lastSearch = q to cached
                    TreeResult.Ok(cached.size)
                } else {
                    TreeResult.Failed(r.error.toSessionError())
                }
            }
        }
    }

    suspend fun searchResults(query: String, page: Int = 0, pageSize: Int = Int.MAX_VALUE): TreeResult<List<MediaItem>> {
        val q = query.trim()
        val cached = lastSearch?.takeIf { it.first == q }
        if (cached == null) {
            val r = search(q)
            if (r is TreeResult.Failed) return r
        }
        val found = lastSearch?.takeIf { it.first == q }?.second.orEmpty()
        // Matching favourites first (works offline too), then the directory results without duplicates.
        val favs = radio.favorites.firstOrEmpty().filter { VoiceQuery.bestMatch(q, listOf(it)) != null }
        val rest = found.filter { f -> favs.none { it.id == f.id } }
        val container = SEARCH_CONTAINER_PREFIX + q
        remember(container, favs + rest)
        val art = artworkEnabled()
        val items = favs.map { stationItem(it, art).withGroup(context.getString(R.string.media_group_favorites)) } +
            rest.map { stationItem(it, art).withGroup(context.getString(R.string.media_group_stations)) }
        val result = items.ifEmpty {
            if (q.isEmpty()) emptyList() else listOf(info("search", context.getString(R.string.media_empty_search_title, q), context.getString(R.string.media_empty_search_text)))
        }
        return TreeResult.Ok(result.page(page, pageSize))
    }

    // ------------------------------------------------------------------ resolution

    /**
     * Turns a requested item (often only a media id) into a playable item with a URI.
     * Returns null when the id is unknown or not playable.
     *
     * A `local:item:<uri>` that we have not browsed is accepted only from our own app ([trustedCaller]) or
     * when the URI lies inside a folder the user granted; otherwise any app bound to the (exported) session
     * could make it fetch arbitrary URLs or open content URIs we hold grants for.
     */
    suspend fun resolve(request: MediaItem, trustedCaller: Boolean = false): MediaItem? {
        val art = artworkEnabled()
        return when (val id = MediaId.parse(request.mediaId)) {
            is MediaId.Station -> findStation(id.stationId)?.let { stationItem(it, art) }
                ?: history.find(id.raw)?.let { historyItem(it, art) }
            is MediaId.LocalItem -> localItems[id.uri]?.let(::localItem)
                ?: history.find(id.raw)?.let { historyItem(it, art) }
                ?: localItemFromRequest(id, request).takeIf { trustedCaller || isGrantedLocalUri(id.uri) }
            else -> null
        }
    }

    /**
     * Voice / search play ("Hey Google, X radyosunu aç"). Empty query = "play something": the last played item,
     * else the first favourite station. Otherwise, in this order:
     * 1. a favourite / recently played station whose name matches (offline, no network),
     * 2. a genre from the structured voice extras or a query that is exactly a genre word ("haber", "caz"),
     * 3. Radio Browser search for the raw query, then for the query without filler words ("radyosunu aç").
     * Never a made-up item; null when nothing matches.
     */
    suspend fun resolveSearchPlay(query: String, extras: Bundle? = null): MediaItem? {
        val art = artworkEnabled()
        val q = query.trim()
        if (q.isEmpty() && VoiceQuery.categoryFromExtras(extras) == null) {
            history.last()?.let { return historyItem(it, art) }
            return radio.favorites.firstOrEmpty().firstOrNull()?.let {
                remember(MediaId.RADIO_FAVORITES, radio.favorites.firstOrEmpty())
                stationItem(it, art)
            }
        }
        val favorites = radio.favorites.firstOrEmpty()
        VoiceQuery.bestMatch(q, favorites)?.let {
            remember(MediaId.RADIO_FAVORITES, favorites)
            return stationItem(it, art)
        }
        val recents = radio.recents.firstOrEmpty()
        VoiceQuery.bestMatch(q, recents)?.let {
            remember(MediaId.RADIO_RECENTS, recents)
            return stationItem(it, art)
        }
        (VoiceQuery.categoryFromExtras(extras) ?: VoiceQuery.categoryFor(q))?.let { category ->
            val list = radio.stations(category).dataOrNullCompat().orEmpty()
            val playable = list.filter { it.lastCheckOk }.ifEmpty { list }
            if (playable.isNotEmpty()) {
                remember(MediaId.RadioCategoryNode(category).raw, playable)
                return stationItem(playable.first(), art)
            }
        }
        val cleaned = VoiceQuery.clean(q)
        val queries = listOf(q, cleaned).filter { it.isNotBlank() }.distinctBy { VoiceQuery.fold(it) }
        for (candidate in queries) {
            val list = radio.search(candidate, limit = SEARCH_PLAY_LIMIT).dataOrNullCompat().orEmpty()
            if (list.isEmpty()) continue
            val playable = list.filter { it.lastCheckOk }.ifEmpty { list }
            // A station whose name matches the spoken name beats the directory's popularity order.
            val best = VoiceQuery.bestMatch(candidate, playable) ?: playable.first()
            val ordered = listOf(best) + playable.filter { it.id != best.id }
            remember(SEARCH_CONTAINER_PREFIX + q, ordered)
            return stationItem(best, art)
        }
        return null
    }

    // ------------------------------------------------------------------ favourites (custom action)

    /** Station for a playing media id, rebuilt from history after process death if needed. */
    suspend fun stationForFavorite(mediaId: String?): RadioStation? {
        val id = MediaId.parse(mediaId) as? MediaId.Station ?: return null
        findStation(id.stationId)?.let { return it }
        val e = history.find(id.raw) ?: return null
        // Real data the user played (name, stream URL, logo); unknown directory fields stay null.
        return RadioStation(
            id = id.stationId, name = e.title, streamUrl = e.playbackUri, homepage = null, faviconUrl = e.artworkUri,
            countryCode = null, language = null, tags = emptyList(), codec = null, bitrateKbps = null,
            lastCheckOk = true, mimeTypeHint = e.mimeType,
        ).also { stations[it.id] = it }
    }

    suspend fun isFavorite(stationId: String): Boolean = radio.favorites.firstOrEmpty().any { it.id == stationId }

    /**
     * When exactly one playable item is set, expands it into its surrounding list so steering-wheel
     * next/previous switch stations or tracks. Local items resume from their saved position.
     */
    suspend fun expandForPlayback(items: List<MediaItem>, startIndex: Int, startPositionMs: Long): MediaSession.MediaItemsWithStartPosition {
        if (items.size != 1) return MediaSession.MediaItemsWithStartPosition(items, startIndex, startPositionMs)
        val single = items.first()
        val art = artworkEnabled()
        when (val id = MediaId.parse(single.mediaId)) {
            is MediaId.Station -> {
                val container = stationContainer[id.stationId]
                val ids = container?.let { containerStations[it] }.orEmpty()
                val queue = ids.mapNotNull { stations[it] }.map { stationItem(it, art) }
                val index = queue.indexOfFirst { it.mediaId == single.mediaId }
                if (index >= 0 && queue.size > 1) {
                    return MediaSession.MediaItemsWithStartPosition(queue, index, C.TIME_UNSET)
                }
            }
            is MediaId.LocalItem -> {
                val position = if (startPositionMs == C.TIME_UNSET) savedPosition(id.uri) else startPositionMs
                val folder = localItems[id.uri]?.folderUri ?: history.find(id.raw)?.folderUri
                val uris = folder?.let { folderItems[it] }.orEmpty()
                val queue = uris.mapNotNull { localItems[it] }.map(::localItem)
                val index = queue.indexOfFirst { it.mediaId == single.mediaId }
                if (index >= 0 && queue.size > 1) {
                    return MediaSession.MediaItemsWithStartPosition(queue, index, position)
                }
                return MediaSession.MediaItemsWithStartPosition(items, 0, position)
            }
            else -> Unit
        }
        return MediaSession.MediaItemsWithStartPosition(items, startIndex, startPositionMs)
    }

    /** Last played item for playback resumption, or null. */
    suspend fun resumptionItems(): MediaSession.MediaItemsWithStartPosition? {
        val last = history.last() ?: return null
        val item = historyItem(last, artworkEnabled())
        val position = if (last.isLive) C.TIME_UNSET else last.positionMs.coerceAtLeast(0L)
        return MediaSession.MediaItemsWithStartPosition(listOf(item), 0, position)
    }

    fun stationFor(mediaId: String): RadioStation? = (MediaId.parse(mediaId) as? MediaId.Station)?.let { stations[it.stationId] }

    fun isLive(item: MediaItem?): Boolean = item != null && MediaId.parse(item.mediaId) is MediaId.Station

    /** History entry for a playable item currently in the player. */
    fun historyEntryFor(item: MediaItem, positionMs: Long = 0L): HistoryEntry? {
        val id = MediaId.parse(item.mediaId) ?: return null
        if (!id.isPlayable) return null
        val uri = item.localConfiguration?.uri?.toString() ?: history.find(item.mediaId)?.playbackUri ?: return null
        val md = item.mediaMetadata
        return HistoryEntry(
            mediaId = item.mediaId,
            title = md.title?.toString() ?: md.displayTitle?.toString() ?: "",
            subtitle = md.artist?.toString() ?: md.subtitle?.toString(),
            artworkUri = (id as? MediaId.Station)?.let { stations[it.stationId]?.faviconUrl }
                ?: history.find(item.mediaId)?.artworkUri
                ?: md.artworkUri?.toString()?.takeIf { it.startsWith("http") },
            playbackUri = uri,
            isLive = id is MediaId.Station,
            folderUri = (id as? MediaId.LocalItem)?.let { localItems[it.uri]?.folderUri ?: history.find(item.mediaId)?.folderUri },
            mimeType = item.localConfiguration?.mimeType,
            positionMs = positionMs,
            playedAtMillis = clock(),
        )
    }

    // ------------------------------------------------------------------ builders

    private fun radioNode() = browsable(
        MediaId.RADIO, context.getString(R.string.media_node_radio), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
        browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        icon = R.drawable.ic_media_tab_radio,
    )

    private fun favoritesNode() = browsable(
        MediaId.RADIO_FAVORITES, context.getString(R.string.media_node_radio_favorites), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM, browsableStyle = null,
        icon = R.drawable.ic_media_tab_favorites,
    )

    private fun moreNode() = browsable(
        MediaId.MORE, context.getString(R.string.media_node_more), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        icon = R.drawable.ic_media_tab_more,
    )

    /** Explanatory row that is neither browsable nor playable (empty states). */
    private fun info(key: String, @StringRes title: Int, @StringRes text: Int): MediaItem =
        info(key, context.getString(title), context.getString(text))

    private fun info(key: String, title: String, text: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(text)
            .setArtist(text)
            .setIsBrowsable(false)
            .setIsPlayable(false)
            .setArtworkUri(iconUri(R.drawable.ic_media_info))
            .setExtras(
                Bundle().apply {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                },
            )
            .build()
        return MediaItem.Builder().setMediaId(MediaId.Info(key).raw).setMediaMetadata(metadata).build()
    }

    private fun iconUri(@DrawableRes res: Int): Uri? = runCatching { ArtworkUris.resourceUri(context, res) }.getOrNull()

    /** Adds the group title hint; items with equal titles must be contiguous (AA groups runs). */
    private fun MediaItem.withGroup(title: String): MediaItem {
        val extras = Bundle(mediaMetadata.extras ?: Bundle()).apply {
            putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, title)
        }
        return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }

    private fun radioRecentsNode() = browsable(
        MediaId.RADIO_RECENTS, context.getString(R.string.media_node_radio_recents), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM, browsableStyle = null,
    )

    private fun categoryNode(category: RadioCategory) = browsable(
        MediaId.RadioCategoryNode(category).raw, context.getString(category.titleRes()), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM, browsableStyle = null,
    )

    private fun localNode() = browsable(
        MediaId.LOCAL, context.getString(R.string.media_node_local), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        icon = R.drawable.ic_media_tab_local,
    )

    private fun historyNode() = browsable(
        MediaId.HISTORY, context.getString(R.string.media_node_history), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, browsableStyle = null,
        icon = R.drawable.ic_media_tab_history,
    )

    private fun localFolderNode(uri: String, name: String, count: Int?) = browsable(
        MediaId.LocalFolder(uri).raw, name, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, browsableStyle = null,
        subtitle = count?.let { context.resources.getQuantityString(R.plurals.media_folder_item_count, it, it) },
    )

    private fun browsable(
        id: String,
        title: String,
        mediaType: Int,
        playableStyle: Int?,
        browsableStyle: Int?,
        subtitle: String? = null,
        @DrawableRes icon: Int? = null,
    ): MediaItem {
        val extras = Bundle().apply {
            playableStyle?.let { putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, it) }
            browsableStyle?.let { putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, it) }
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .setExtras(extras)
            .apply { icon?.let(::iconUri)?.let(::setArtworkUri) }
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata).build()
    }

    private suspend fun stationItems(containerId: String, list: List<RadioStation>): List<MediaItem> {
        remember(containerId, list)
        val art = artworkEnabled()
        return list.map { stationItem(it, art) }
    }

    private fun remember(containerId: String, list: List<RadioStation>) {
        list.forEach {
            stations[it.id] = it
            stationContainer[it.id] = containerId
        }
        containerStations[containerId] = list.map { it.id }
    }

    private fun stationItem(s: RadioStation, art: Boolean): MediaItem {
        val subtitle = stationSubtitle(s)
        val metadata = MediaMetadata.Builder()
            .setTitle(s.name)
            .setDisplayTitle(s.name)
            .setArtist(subtitle)
            .setSubtitle(subtitle)
            .setStation(s.name)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .apply { if (art) artworkUri(s.faviconUrl)?.let(::setArtworkUri) }
            .build()
        return MediaItem.Builder()
            .setMediaId(MediaId.Station(s.id).raw)
            .setUri(s.streamUrl)
            // HLS streams whose URL lacks .m3u8 need an explicit MIME type for ExoPlayer.
            .apply { s.mimeTypeHint?.let(::setMimeType) }
            .setMediaMetadata(metadata)
            .build()
    }

    private fun stationSubtitle(s: RadioStation): String {
        val parts = buildList {
            s.tags.filter { it.isNotBlank() }.take(2).takeIf { it.isNotEmpty() }?.let { add(it.joinToString(", ")) }
            s.bitrateKbps?.takeIf { it > 0 }?.let { add(context.getString(R.string.media_subtitle_bitrate, it)) }
        }
        return if (parts.isEmpty()) context.getString(R.string.media_subtitle_radio) else parts.joinToString(" • ")
    }

    private fun localItemsOf(folderUri: String, items: List<LocalMediaItem>): List<MediaItem> {
        val audio = items.filter { it.kind == LocalMediaKind.AUDIO }
        audio.forEach { localItems[it.uri] = it }
        folderItems[folderUri] = audio.map { it.uri }
        return audio.map(::localItem)
    }

    private fun localItem(item: LocalMediaItem): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setAlbumTitle(item.album)
            .setDurationMs(item.durationMs)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        return MediaItem.Builder()
            .setMediaId(MediaId.LocalItem(item.uri).raw)
            .setUri(item.uri)
            .setMimeType(item.mimeType)
            .setMediaMetadata(metadata)
            .build()
    }

    private suspend fun isGrantedLocalUri(uri: String): Boolean =
        uri.startsWith("content://") && runCatching { local.folderOf(uri) }.getOrNull() != null

    private fun localItemFromRequest(id: MediaId.LocalItem, request: MediaItem): MediaItem {
        val uri = Uri.parse(id.uri)
        val title = request.mediaMetadata.title ?: uri.lastPathSegment?.substringAfterLast('/') ?: id.uri
        val metadata = request.mediaMetadata.buildUpon()
            .setTitle(title)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        return MediaItem.Builder().setMediaId(id.raw).setUri(uri).setMediaMetadata(metadata).build()
    }

    private fun historyItem(e: HistoryEntry, art: Boolean, group: String? = null): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(e.title)
            .setArtist(e.subtitle)
            .setSubtitle(e.subtitle)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(if (e.isLive) MediaMetadata.MEDIA_TYPE_RADIO_STATION else MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply { if (art) artworkUri(e.artworkUri)?.let(::setArtworkUri) }
            .apply { if (group != null) setExtras(Bundle().apply { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group) }) }
            .build()
        return MediaItem.Builder()
            .setMediaId(e.mediaId)
            .setUri(e.playbackUri)
            .setMimeType(e.mimeType)
            .setMediaMetadata(metadata)
            .build()
    }

    private suspend fun findStation(stationId: String): RadioStation? =
        stations[stationId]
            ?: radio.favorites.firstOrEmpty().firstOrNull { it.id == stationId }?.also { stations[it.id] = it }
            ?: radio.recents.firstOrEmpty().firstOrNull { it.id == stationId }?.also { stations[it.id] = it }

    private suspend fun savedPosition(uri: String): Long =
        runCatching { local.lastPosition(uri) }.getOrDefault(0L).coerceAtLeast(0L)

    private fun notFound(): TreeResult.Failed =
        TreeResult.Failed(SessionError(SessionError.ERROR_BAD_VALUE, context.getString(R.string.media_error_not_found)))

    private fun AppError.toSessionError(): SessionError {
        val (code, @StringRes res) = when (this) {
            AppError.NoNetwork -> SessionError.ERROR_IO to R.string.media_error_no_network
            AppError.Timeout -> SessionError.ERROR_IO to R.string.media_error_timeout
            is AppError.Http -> SessionError.ERROR_IO to R.string.media_error_server
            is AppError.RateLimited -> SessionError.ERROR_IO to R.string.media_error_rate_limited
            is AppError.PermissionDenied -> SessionError.ERROR_PERMISSION_DENIED to R.string.media_error_permission
            AppError.NoData -> SessionError.ERROR_BAD_VALUE to R.string.media_error_no_data
            else -> SessionError.ERROR_UNKNOWN to R.string.media_error_unknown
        }
        return SessionError(code, context.getString(res))
    }

    private suspend fun <T> Flow<List<T>>.firstOrEmpty(): List<T> =
        runCatching { withTimeoutOrNull(FLOW_TIMEOUT_MS) { first() } }.getOrNull().orEmpty()

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE || page < 0) return this
        val from = page.toLong() * pageSize
        if (from >= size) return emptyList()
        return subList(from.toInt(), minOf(size, from.toInt() + pageSize))
    }

    private fun <T> DataResult<T>.dataOrNullCompat(): T? = when (this) {
        is DataResult.Success -> data
        is DataResult.Error -> cached
    }

    companion object {
        private const val SEARCH_CONTAINER_PREFIX = "search:"
        private const val SEARCH_PLAY_LIMIT = 10
        private const val FLOW_TIMEOUT_MS = 3_000L
        /** Android Auto shows at most four root tabs (root hint, default when absent). */
        const val DEFAULT_ROOT_LIMIT = 4
        /** Legacy `MediaBrowserCompat` root extra that enables the search button in Android Auto. */
        const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"

        @StringRes
        fun RadioCategory.titleRes(): Int = when (this) {
            RadioCategory.POPULAR_TR -> R.string.radio_category_popular_tr
            RadioCategory.POP -> R.string.radio_category_pop
            RadioCategory.ROCK -> R.string.radio_category_rock
            RadioCategory.NEWS -> R.string.radio_category_news
            RadioCategory.TURKISH -> R.string.radio_category_turkish
            RadioCategory.FOREIGN -> R.string.radio_category_foreign
            RadioCategory.CLASSICAL -> R.string.radio_category_classical
            RadioCategory.JAZZ -> R.string.radio_category_jazz
        }
    }
}
