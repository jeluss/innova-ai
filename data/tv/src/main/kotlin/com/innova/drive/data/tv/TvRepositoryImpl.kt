package com.innova.drive.data.tv

import androidx.room.withTransaction
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.network.toAppError
import com.innova.drive.data.tv.community.TurkishFreeChannels
import com.innova.drive.data.tv.community.TvSourceSettings
import com.innova.drive.data.tv.db.ChannelEntity
import com.innova.drive.data.tv.db.ChannelWithFavorite
import com.innova.drive.data.tv.db.EpgProgramEntity
import com.innova.drive.data.tv.db.FavoriteChannelEntity
import com.innova.drive.data.tv.db.PlaylistEntity
import com.innova.drive.data.tv.db.TvDatabase
import com.innova.drive.data.tv.epg.XmltvParser
import com.innova.drive.data.tv.m3u.HlsPlaylistDetectedException
import com.innova.drive.data.tv.m3u.M3uEntry
import com.innova.drive.data.tv.m3u.M3uHeader
import com.innova.drive.data.tv.m3u.M3uParser
import com.innova.drive.data.tv.source.SourceException
import com.innova.drive.data.tv.source.SourceFetcher
import com.innova.drive.data.tv.source.SourceTooLargeException
import java.io.InputStreamReader
import java.io.Reader
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Singleton
class TvRepositoryImpl @Inject constructor(
    private val db: TvDatabase,
    private val fetcher: SourceFetcher,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val time: TimeSource,
    private val sourceSettings: TvSourceSettings,
) : TvRepository {

    private val dao = db.dao()
    private val parser = M3uParser()
    private val json = Json { ignoreUnknownKeys = true }
    private val headersSerializer = MapSerializer(String.serializer(), String.serializer())
    private val writeMutex = Mutex()
    private val defaultsMutex = Mutex()

    @Volatile private var lastPruneAt = 0L
    @Volatile private var lastDefaultAttemptAt = 0L
    @Volatile private var lastDefaultError: AppError? = null

    override val defaultSourceEnabled: Flow<Boolean> get() = sourceSettings.communityEnabled

    override suspend fun ensureDefaultSources(): AppError? = withContext(io) {
        defaultsMutex.withLock { ensureCommunityLocked(force = false) }
    }

    override suspend fun setDefaultSourceEnabled(enabled: Boolean): AppError? = withContext(io) {
        defaultsMutex.withLock {
            sourceSettings.setCommunityEnabled(enabled)
            if (enabled) {
                ensureCommunityLocked(force = true)
            } else {
                dao.playlistsByUri(BuiltInSources.TR_FREE_URI).forEach { deletePlaylistRows(it.id) }
                lastDefaultError = null
                null
            }
        }
    }

    /**
     * Adds the community list when missing and refreshes it once it is older than [DEFAULT_REFRESH_MS]. Failed
     * downloads are retried at most every [DEFAULT_RETRY_MS] (unless [force]); cached channels stay meanwhile.
     */
    private suspend fun ensureCommunityLocked(force: Boolean): AppError? {
        if (!sourceSettings.communityEnabled.value) return null
        val now = time.nowMillis()
        val existing = dao.playlistsByUri(BuiltInSources.TR_FREE_URI).firstOrNull()
        if (existing != null && now - existing.updatedAt in 0 until DEFAULT_REFRESH_MS) return null
        if (!force && lastDefaultAttemptAt != 0L && now - lastDefaultAttemptAt in 0 until DEFAULT_RETRY_MS) return lastDefaultError
        lastDefaultAttemptAt = now
        val result = if (existing == null) {
            importPlaylist(sourceSettings.communityName(), BuiltInSources.TR_FREE_URI)
        } else {
            refreshPlaylist(existing.id)
        }
        lastDefaultError = (result as? DataResult.Error)?.error
        return lastDefaultError
    }

    /** Size limits; only lowered by tests. */
    internal var maxPlaylistBytes: Long = MAX_PLAYLIST_BYTES
    internal var maxEpgBytes: Long = MAX_EPG_BYTES

    /** Source of the built-in community list; only replaced by tests (MockWebServer). */
    internal var communitySourceUrl: String = TurkishFreeChannels.SOURCE_URL

    override val playlists: Flow<List<Playlist>> = dao.observePlaylists().map { list -> list.map { it.toModel() } }

    override fun channels(group: ChannelGroup?, query: String?): Flow<List<TvChannel>> {
        val folded = query?.let(TurkishText::fold)?.takeIf { it.isNotEmpty() }?.let(TurkishText::escapeLike)
        return dao.observeChannels(group?.name, folded).map { list -> list.map { it.toModel() } }
    }

    override val favorites: Flow<List<TvChannel>> = dao.observeFavorites().map { list -> list.map { it.toModel() } }

    override suspend fun importPlaylist(name: String, uri: String, epgUrl: String?): DataResult<Playlist> = withContext(io) {
        val trimmedUri = uri.trim()
        if (trimmedUri.isEmpty()) return@withContext DataResult.Error(AppError.Parse("empty_uri"))
        writeMutex.withLock {
            val now = time.nowMillis()
            val id = dao.insertPlaylist(
                PlaylistEntity(
                    name = name.trim().ifEmpty { defaultName(trimmedUri) },
                    sourceUri = trimmedUri,
                    epgUrl = epgUrl?.trim()?.ifEmpty { null },
                    channelCount = 0,
                    updatedAt = now,
                    generation = 0,
                ),
            )
            val result = load(id, trimmedUri, epgUrl?.trim()?.ifEmpty { null }, null)
            if (result is DataResult.Error) dao.deletePlaylist(id)
            result
        }
    }

    override suspend fun refreshPlaylist(id: Long): DataResult<Playlist> = withContext(io) {
        writeMutex.withLock {
            val existing = dao.playlist(id) ?: return@withLock DataResult.Error(AppError.NoData)
            when (val r = load(id, existing.sourceUri, null, existing.epgUrl)) {
                is DataResult.Success -> r
                is DataResult.Error -> DataResult.Error(
                    r.error,
                    cached = existing.toModel(),
                    cachedProvenance = DataProvenance(existing.name, Instant.ofEpochMilli(existing.updatedAt), fromCache = true),
                )
            }
        }
    }

    override suspend fun deletePlaylist(id: Long) = withContext(io) {
        // Deleting the built-in community list hides it (it is not re-added automatically).
        if (dao.playlist(id)?.sourceUri == BuiltInSources.TR_FREE_URI) sourceSettings.setCommunityEnabled(false)
        deletePlaylistRows(id)
    }

    private suspend fun deletePlaylistRows(id: Long) {
        writeMutex.withLock {
            db.withTransaction {
                dao.deletePlaylist(id) // cascades to channels + EPG
                dao.removeFavoritesWithPrefix("$id:")
            }
        }
    }

    override suspend fun setFavorite(channelId: String, favorite: Boolean) = withContext(io) {
        if (favorite) dao.addFavorite(FavoriteChannelEntity(channelId, time.nowMillis())) else dao.removeFavorite(channelId)
    }

    override suspend fun nowNext(channel: TvChannel): Pair<EpgProgram?, EpgProgram?> = withContext(io) {
        val now = time.nowMillis()
        pruneIfDue(now)
        val entity = dao.channel(channel.id)
        val epgId = entity?.resolvedEpgId ?: entity?.epgId ?: channel.epgId ?: return@withContext null to null
        val upcoming = dao.upcoming(channel.playlistId, epgId, now)
        val first = upcoming.getOrNull(0) ?: return@withContext null to null
        if (first.start <= now) first.toModel() to upcoming.getOrNull(1)?.toModel() else null to first.toModel()
    }

    override suspend fun refreshEpg(playlistId: Long): DataResult<Int> = withContext(io) {
        writeMutex.withLock { loadEpg(playlistId) }
    }

    // ------------------------------------------------------------------ playlist import

    private suspend fun load(id: Long, uri: String, explicitEpg: String?, previousEpg: String?): DataResult<Playlist> {
        val now = time.nowMillis()
        val generation = now
        var header: M3uHeader? = null
        var sortIndex = 0
        try {
            if (uri == BuiltInSources.TR_FREE_URI) {
                sortIndex = importCommunity(id, generation)
            } else if (BuiltInSources.isBuiltIn(uri)) {
                val text = BuiltInSources.m3uFor(uri) ?: return DataResult.Error(AppError.NoData)
                sortIndex = importEntries(id, text.reader(), null, generation) { header = it }
            } else {
                fetcher.open(uri, maxPlaylistBytes).use { src ->
                    val reader = InputStreamReader(src.stream, Charsets.UTF_8)
                    sortIndex = try {
                        importEntries(id, reader, src.baseUrl, generation) { header = it }
                    } catch (e: HlsPlaylistDetectedException) {
                        // The URL is a single HLS stream; store it as a one-channel playlist.
                        if (!uri.startsWith("http", ignoreCase = true)) throw e
                        val name = dao.playlist(id)?.name ?: defaultName(uri)
                        dao.upsertChannels(listOf(entryToEntity(id, M3uEntry(name, uri, null, null, null, null, emptyMap(), emptyMap()), 0, generation)))
                        1
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceException) {
            return DataResult.Error(e.error)
        } catch (e: SourceTooLargeException) {
            return DataResult.Error(AppError.Unsupported("source_too_large"))
        } catch (e: HlsPlaylistDetectedException) {
            return DataResult.Error(AppError.Parse("hls_stream_not_playlist"))
        } catch (e: java.io.IOException) {
            return DataResult.Error(e.toAppError())
        } catch (e: RuntimeException) {
            return DataResult.Error(AppError.Parse(e.javaClass.simpleName))
        }
        if (sortIndex == 0) return DataResult.Error(AppError.Parse("no_channels"))

        val epg = explicitEpg ?: header?.epgUrls?.firstOrNull() ?: previousEpg
        db.withTransaction {
            dao.deleteStaleChannels(id, generation)
            dao.finishImport(id, dao.channelCount(id), now, generation, epg)
        }
        val saved = dao.playlist(id) ?: return DataResult.Error(AppError.NoData)
        return DataResult.Success(saved.toModel(), DataProvenance(sourceName(uri), Instant.ofEpochMilli(now)))
    }

    /** Streams entries into the DB in batches; returns the number of parsed entries. */
    private suspend fun importEntries(id: Long, reader: Reader, baseUrl: String?, generation: Long, onHeader: (M3uHeader) -> Unit): Int {
        var index = 0
        parser.entries(reader, baseUrl, onHeader = onHeader).chunked(BATCH).forEach { chunk ->
            coroutineContext.ensureActive()
            val rows = chunk.mapIndexed { i, e -> entryToEntity(id, e, index + i, generation) }
            dao.upsertChannels(rows)
            index += chunk.size
        }
        return index
    }

    /**
     * Downloads the public iptv-org Turkey list and stores only allowlisted free-to-air channels
     * ([TurkishFreeChannels]). The list's EPG header is ignored (no verified keyless Turkish XMLTV).
     */
    private suspend fun importCommunity(id: Long, generation: Long): Int =
        fetcher.open(communitySourceUrl, maxPlaylistBytes).use { src ->
            val reader = InputStreamReader(src.stream, Charsets.UTF_8)
            val accepted = TurkishFreeChannels.filter(parser.entries(reader, src.baseUrl))
            coroutineContext.ensureActive()
            val rows = accepted.mapIndexed { i, a ->
                entryToEntity(
                    id,
                    M3uEntry(a.name, a.url, a.tvgId, null, a.logo, a.groupTitle, emptyMap(), emptyMap()),
                    i,
                    generation,
                    group = a.category.group,
                )
            }
            if (rows.isNotEmpty()) dao.upsertChannels(rows)
            rows.size
        }

    private fun entryToEntity(playlistId: Long, e: M3uEntry, sortIndex: Int, generation: Long, group: ChannelGroup = ChannelGroupMapper.map(e.groupTitle)): ChannelEntity {
        return ChannelEntity(
            id = channelId(playlistId, e.url, e.name),
            playlistId = playlistId,
            name = e.name,
            streamUrl = e.url,
            logoUrl = e.tvgLogo,
            groupName = group.name,
            groupTitle = e.groupTitle,
            epgId = e.tvgId,
            tvgName = e.tvgName,
            resolvedEpgId = null,
            headersJson = e.httpHeaders.takeIf { it.isNotEmpty() }?.let { json.encodeToString(headersSerializer, it) },
            searchKey = TurkishText.fold(listOfNotNull(e.name, e.tvgName, e.groupTitle).joinToString(" ")),
            sortIndex = sortIndex,
            generation = generation,
        )
    }

    // ------------------------------------------------------------------ EPG

    private suspend fun loadEpg(playlistId: Long): DataResult<Int> {
        val playlist = dao.playlist(playlistId) ?: return DataResult.Error(AppError.NoData)
        val url = playlist.epgUrl ?: return DataResult.Error(AppError.NoData)
        val now = time.nowMillis()
        val generation = now
        val windowStart = now - RETENTION_MS
        val windowEnd = now + EPG_HORIZON_MS

        val channels = dao.channelsOf(playlistId)
        val byTvgId = HashMap<String, MutableList<ChannelEntity>>()
        val byKey = HashMap<String, MutableList<ChannelEntity>>()
        for (c in channels) {
            c.epgId?.let { byTvgId.getOrPut(it.lowercase()) { mutableListOf() }.add(c) }
            for (n in listOfNotNull(c.tvgName, c.name)) {
                val key = TurkishText.channelKey(n)
                if (key.isNotEmpty()) byKey.getOrPut(key) { mutableListOf() }.add(c)
            }
        }
        val idMatch = HashMap<String, String>()   // channel id -> xmltv id (tvg-id match)
        val nameMatch = HashMap<String, String>() // channel id -> xmltv id (display-name match)
        val wanted = HashSet<String>()
        val buffer = ArrayList<EpgProgramEntity>(BATCH)
        var stored = 0

        suspend fun flush() {
            if (buffer.isEmpty()) return
            dao.insertPrograms(buffer.toList())
            stored += buffer.size
            buffer.clear()
        }

        try {
            fetcher.open(url, maxEpgBytes).use { src ->
                XmltvParser().parse(src.stream) { event ->
                    when (event) {
                        is XmltvParser.Event.Channel -> {
                            val xid = event.channel.id
                            byTvgId[xid.lowercase()]?.forEach { idMatch[it.id] = xid; wanted += xid }
                            for (dn in event.channel.displayNames + xid) {
                                byKey[TurkishText.channelKey(dn)]?.forEach { c ->
                                    if (c.id !in nameMatch) { nameMatch[c.id] = xid; wanted += xid }
                                }
                            }
                        }
                        is XmltvParser.Event.Programme -> {
                            val p = event.programme
                            val relevant = p.channelId in wanted || byTvgId.containsKey(p.channelId.lowercase())
                            val end = p.end.toEpochMilli()
                            val start = p.start.toEpochMilli()
                            if (relevant && end > windowStart && start < windowEnd) {
                                buffer += EpgProgramEntity(
                                    playlistId = playlistId, channelEpgId = p.channelId, title = p.title,
                                    start = start, end = end, description = p.description, generation = generation,
                                )
                                if (buffer.size >= BATCH) flush()
                            }
                        }
                    }
                }
                flush()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceException) {
            return DataResult.Error(e.error)
        } catch (e: SourceTooLargeException) {
            return DataResult.Error(AppError.Unsupported("source_too_large"))
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            return DataResult.Error(AppError.Parse("xmltv"))
        } catch (e: java.io.IOException) {
            return DataResult.Error(e.toAppError())
        } catch (e: RuntimeException) {
            return DataResult.Error(AppError.Parse(e.javaClass.simpleName))
        }

        db.withTransaction {
            dao.deleteStalePrograms(playlistId, generation)
            for (c in channels) {
                val resolved = idMatch[c.id] ?: nameMatch[c.id] ?: c.epgId?.takeIf { byTvgId.containsKey(it.lowercase()) && it in wanted }
                if (resolved != c.resolvedEpgId) dao.setResolvedEpgId(c.id, resolved)
            }
            dao.deleteProgramsEndedBefore(windowStart)
            dao.setEpgUpdated(playlistId, now)
        }
        lastPruneAt = now
        return DataResult.Success(stored, DataProvenance(sourceName(url), Instant.ofEpochMilli(now)))
    }

    private suspend fun pruneIfDue(now: Long) {
        if (now - lastPruneAt < PRUNE_INTERVAL_MS) return
        lastPruneAt = now
        dao.deleteProgramsEndedBefore(now - RETENTION_MS)
    }

    // ------------------------------------------------------------------ mapping

    private fun PlaylistEntity.toModel() = Playlist(
        id = id,
        name = name,
        sourceUri = sourceUri,
        channelCount = channelCount,
        updatedAt = Instant.ofEpochMilli(updatedAt),
        epgUrl = epgUrl,
    )

    private fun ChannelWithFavorite.toModel(): TvChannel {
        val c = channel
        return TvChannel(
            id = c.id,
            name = c.name,
            streamUrl = c.streamUrl,
            logoUrl = c.logoUrl,
            group = runCatching { ChannelGroup.valueOf(c.groupName) }.getOrDefault(ChannelGroup.OTHER),
            groupTitle = c.groupTitle,
            epgId = c.epgId,
            playlistId = c.playlistId,
            isFavorite = isFavorite,
            httpHeaders = c.headersJson?.let { runCatching { json.decodeFromString(headersSerializer, it) }.getOrNull() }.orEmpty(),
        )
    }

    private fun EpgProgramEntity.toModel() = EpgProgram(
        channelEpgId = channelEpgId,
        title = title,
        start = Instant.ofEpochMilli(start),
        end = Instant.ofEpochMilli(end),
        description = description,
    )

    companion object {
        const val MAX_PLAYLIST_BYTES = 20L * 1024 * 1024
        const val MAX_EPG_BYTES = 80L * 1024 * 1024
        const val RETENTION_MS = 6L * 60 * 60 * 1000
        const val EPG_HORIZON_MS = 7L * 24 * 60 * 60 * 1000
        private const val PRUNE_INTERVAL_MS = 60L * 60 * 1000
        private const val BATCH = 500

        fun channelId(playlistId: Long, url: String, name: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest("$url\n$name".toByteArray(Charsets.UTF_8))
            return "$playlistId:" + digest.take(10).joinToString("") { "%02x".format(it) }
        }

        /** The built-in community list is refreshed at most daily. */
        const val DEFAULT_REFRESH_MS = 24L * 60 * 60 * 1000

        /** Minimum gap between automatic retries of a failed community download. */
        const val DEFAULT_RETRY_MS = 15L * 60 * 1000

        internal fun sourceName(uri: String): String = when {
            uri == BuiltInSources.TR_FREE_URI -> TurkishFreeChannels.SOURCE_NAME
            BuiltInSources.isBuiltIn(uri) -> "TRT"
            uri.startsWith("http", true) -> runCatching { URI(uri).host }.getOrNull() ?: "M3U"
            else -> "M3U"
        }

        internal fun defaultName(uri: String): String {
            if (uri.startsWith("http", true)) {
                val parsed = runCatching { URI(uri) }.getOrNull()
                val file = parsed?.path?.substringAfterLast('/')?.ifEmpty { null }
                return file ?: parsed?.host ?: "M3U"
            }
            return uri.substringAfterLast('/').substringAfterLast("%2F").ifEmpty { "M3U" }
        }
    }
}
