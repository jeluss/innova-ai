package com.innova.drive.data.localmedia

import android.net.Uri
import androidx.room.withTransaction
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.data.localmedia.db.FolderEntity
import com.innova.drive.data.localmedia.db.LocalMediaDatabase
import com.innova.drive.data.localmedia.db.MediaItemEntity
import com.innova.drive.data.localmedia.db.MetadataState
import com.innova.drive.data.localmedia.db.PositionEntity
import com.innova.drive.data.localmedia.scan.DocumentTree
import com.innova.drive.data.localmedia.scan.MediaScanner
import com.innova.drive.data.localmedia.scan.MediaTypes
import com.innova.drive.data.localmedia.scan.MetadataReader
import com.innova.drive.data.localmedia.scan.ScannedItem
import java.io.FileNotFoundException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Local audio/video from folders the user picked with the Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`).
 *
 * - The folder index is cached in Room; scanning happens on [addFolder] / [rescan] / first [items] call.
 * - Tags (title/artist/album/duration) are read lazily in the background after a scan, bounded to
 *   [METADATA_PARALLELISM] concurrent `MediaMetadataRetriever`s and [METADATA_BATCH] files per run; until then the
 *   file name is the title. Unchanged files keep their tags across rescans.
 * - A revoked permission marks the folder unavailable and yields [AppError.PermissionDenied]; the folder stays listed
 *   so the user can re-grant or remove it.
 */
@Singleton
class LocalMediaRepositoryImpl @Inject constructor(
    db: LocalMediaDatabase,
    private val tree: DocumentTree,
    private val metadata: MetadataReader,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope,
    private val time: TimeSource,
) : LocalMediaRepository {

    private val database = db
    private val dao = db.dao()
    private val scanMutex = Mutex()
    private val enrichJobs = ConcurrentHashMap<String, Job>()

    /** Tests disable background enrichment and call [enrichMetadata] directly. */
    internal var autoEnrich: Boolean = true

    override val folders: Flow<List<LocalFolder>> = dao.observeFolders().map { list -> list.map { it.toModel() } }

    override suspend fun addFolder(treeUri: String): DataResult<LocalFolder> = withContext(io) {
        try {
            tree.takePermission(treeUri)
        } catch (e: SecurityException) {
            return@withContext DataResult.Error(AppError.PermissionDenied(treeUri))
        }
        val name = runCatching { tree.displayName(treeUri) }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallbackName(treeUri)
        val existing = dao.folder(treeUri)
        dao.upsertFolder(
            FolderEntity(
                treeUri = treeUri,
                name = name,
                available = true,
                itemCount = existing?.itemCount ?: 0,
                lastScanAt = existing?.lastScanAt,
                addedAt = existing?.addedAt ?: time.nowMillis(),
            ),
        )
        when (val r = scanFolder(treeUri)) {
            is DataResult.Success -> DataResult.Success(dao.folder(treeUri)!!.toModel(), r.provenance)
            is DataResult.Error -> DataResult.Error(r.error, cached = dao.folder(treeUri)?.toModel())
        }
    }

    override suspend fun removeFolder(treeUri: String) = withContext(io) {
        enrichJobs.remove(treeUri)?.cancel()
        scanMutex.withLock {
            database.withTransaction {
                dao.deletePositionsOf(treeUri)
                dao.deleteFolder(treeUri) // cascades to items
            }
        }
        tree.releasePermission(treeUri)
    }

    override suspend fun items(folderUri: String, kind: LocalMediaKind?): DataResult<List<LocalMediaItem>> = withContext(io) {
        val folder = dao.folder(folderUri) ?: return@withContext DataResult.Error(AppError.NoData)
        if (!tree.hasPermission(folderUri)) {
            dao.setAvailable(folderUri, false)
            return@withContext DataResult.Error(AppError.PermissionDenied(folderUri))
        }
        if (folder.lastScanAt == null || !folder.available) {
            val r = scanFolder(folderUri)
            if (r is DataResult.Error) return@withContext DataResult.Error(r.error)
        }
        val rows = dao.items(folderUri, kind?.name)
        if (autoEnrich && rows.any { it.metadataState == MetadataState.PENDING }) startEnrichment(folderUri)
        val scannedAt = dao.folder(folderUri)?.lastScanAt ?: time.nowMillis()
        DataResult.Success(rows.map { it.toModel() }, DataProvenance(SOURCE, Instant.ofEpochMilli(scannedAt), fromCache = true))
    }

    override suspend fun folderOf(itemUri: String): LocalFolder? = withContext(io) {
        dao.folderOfItem(itemUri)?.let { dao.folder(it) }?.toModel()
            ?: dao.folders().firstOrNull { isInsideTree(itemUri, it.treeUri) }?.toModel()
    }

    override suspend fun rescan(): DataResult<Int> = withContext(io) {
        val all = dao.folders()
        if (all.isEmpty()) return@withContext DataResult.Success(0, DataProvenance(SOURCE, Instant.ofEpochMilli(time.nowMillis())))
        var total = 0
        var firstError: AppError? = null
        var anyOk = false
        for (f in all) {
            when (val r = scanFolder(f.treeUri)) {
                is DataResult.Success -> { total += r.data; anyOk = true }
                is DataResult.Error -> if (firstError == null) firstError = r.error
            }
        }
        if (!anyOk && firstError != null) {
            DataResult.Error(firstError)
        } else {
            DataResult.Success(total, DataProvenance(SOURCE, Instant.ofEpochMilli(time.nowMillis())))
        }
    }

    override suspend fun savePosition(uri: String, positionMs: Long) = withContext(io) {
        dao.upsertPosition(PositionEntity(uri, positionMs.coerceAtLeast(0), time.nowMillis()))
    }

    override suspend fun lastPosition(uri: String): Long = withContext(io) { dao.position(uri) ?: 0L }

    // ------------------------------------------------------------------ scanning

    /** Scans one tree and replaces its index. Returns the number of media items. */
    internal suspend fun scanFolder(treeUri: String): DataResult<Int> = scanMutex.withLock {
        if (!tree.hasPermission(treeUri)) {
            dao.setAvailable(treeUri, false)
            return@withLock DataResult.Error(AppError.PermissionDenied(treeUri))
        }
        val ctx = currentCoroutineContext()
        val result = try {
            MediaScanner(tree).scan(treeUri) { !ctx.isActive }
        } catch (e: SecurityException) {
            dao.setAvailable(treeUri, false)
            return@withLock DataResult.Error(AppError.PermissionDenied(treeUri))
        } catch (e: FileNotFoundException) {
            dao.setAvailable(treeUri, false)
            return@withLock DataResult.Error(AppError.NoData)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            return@withLock DataResult.Error(AppError.Unknown(e.javaClass.simpleName))
        }
        if (!ctx.isActive) throw CancellationException("scan cancelled")

        val previous = dao.allItems(treeUri).associateBy { it.uri }
        val rows = result.items.map { it.toEntity(treeUri, previous[it.uri]) }
        val now = time.nowMillis()
        database.withTransaction {
            dao.deleteItems(treeUri)
            rows.chunked(500).forEach { dao.insertItems(it) }
            dao.finishScan(treeUri, rows.size, now)
        }
        if (autoEnrich && rows.any { it.metadataState == MetadataState.PENDING }) startEnrichment(treeUri)
        DataResult.Success(rows.size, DataProvenance(SOURCE, Instant.ofEpochMilli(now)))
    }

    private fun ScannedItem.toEntity(folderUri: String, old: MediaItemEntity?): MediaItemEntity {
        val unchanged = old != null && old.size == size && old.lastModified == lastModified && old.metadataState != MetadataState.PENDING
        return MediaItemEntity(
            uri = uri,
            folderUri = folderUri,
            displayName = displayName,
            sortKey = sortKey,
            title = if (unchanged) old!!.title else MediaTypes.baseName(displayName),
            artist = if (unchanged) old!!.artist else null,
            album = if (unchanged) old!!.album else null,
            durationMs = if (unchanged) old!!.durationMs else null,
            kind = kind.name,
            mimeType = mimeType,
            subtitleUri = subtitleUri,
            size = size,
            lastModified = lastModified,
            metadataState = if (unchanged) old!!.metadataState else MetadataState.PENDING,
        )
    }

    // ------------------------------------------------------------------ metadata

    private fun startEnrichment(folderUri: String) {
        val running = enrichJobs[folderUri]
        if (running != null && running.isActive) return
        enrichJobs[folderUri] = appScope.launch(io) {
            // Keep going in bounded batches until the folder has no pending files.
            while (isActive && enrichMetadata(folderUri, METADATA_BATCH) > 0) Unit
        }
    }

    /** Reads tags for up to [limit] pending files of [folderUri]; returns how many were processed. */
    internal suspend fun enrichMetadata(folderUri: String, limit: Int): Int = withContext(io) {
        val pending = dao.pendingMetadata(folderUri, limit)
        if (pending.isEmpty()) return@withContext 0
        val gate = Semaphore(METADATA_PARALLELISM)
        coroutineScope {
            pending.map { item ->
                async {
                    val md = gate.withPermit { runCatching { metadata.read(item.uri) }.getOrNull() }
                    if (md == null) {
                        dao.setMetadata(item.uri, item.title, null, null, null, MetadataState.FAILED)
                    } else {
                        dao.setMetadata(
                            item.uri,
                            md.title ?: item.title,
                            md.artist,
                            md.album,
                            md.durationMs,
                            MetadataState.DONE,
                        )
                    }
                }
            }.awaitAll()
        }
        pending.size
    }

    /** Awaits background enrichment of [folderUri] (tests). */
    internal suspend fun awaitEnrichment(folderUri: String) {
        enrichJobs[folderUri]?.join()
    }

    // ------------------------------------------------------------------ mapping

    private fun FolderEntity.toModel() = LocalFolder(uri = treeUri, name = name, itemCount = itemCount)

    private fun MediaItemEntity.toModel() = LocalMediaItem(
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        kind = runCatching { LocalMediaKind.valueOf(kind) }.getOrDefault(LocalMediaKind.AUDIO),
        folderUri = folderUri,
        mimeType = mimeType,
        subtitleUri = subtitleUri,
    )

    companion object {
        const val METADATA_PARALLELISM = 2
        const val METADATA_BATCH = 64
        private const val SOURCE = "Yerel klasör"

        /** Document URIs built with `buildDocumentUriUsingTree` start with `<treeUri>/document/`. */
        internal fun isInsideTree(itemUri: String, treeUri: String): Boolean =
            itemUri.startsWith("$treeUri/document/")

        internal fun fallbackName(treeUri: String): String {
            val last = Uri.decode(treeUri.substringAfterLast('/'))
            return last.substringAfterLast(':').substringAfterLast('/').ifEmpty { last }.ifEmpty { treeUri }
        }
    }
}
