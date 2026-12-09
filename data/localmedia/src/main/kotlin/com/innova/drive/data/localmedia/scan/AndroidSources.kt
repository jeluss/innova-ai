package com.innova.drive.data.localmedia.scan

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton

/** [DocumentTree] over the Storage Access Framework. */
@Singleton
class SafDocumentTree @Inject constructor(@ApplicationContext context: Context) : DocumentTree {
    private val resolver = context.contentResolver

    override fun takePermission(treeUri: String) {
        resolver.takePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun releasePermission(treeUri: String) {
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    override fun hasPermission(treeUri: String): Boolean {
        val uri = Uri.parse(treeUri)
        return resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
    }

    override fun rootDocumentId(treeUri: String): String = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))

    override fun displayName(treeUri: String): String? {
        val tree = Uri.parse(treeUri)
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    override fun children(treeUri: String, parentDocumentId: String): List<DocEntry> {
        val tree = Uri.parse(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocumentId)
        val cursor = resolver.query(childrenUri, PROJECTION, null, null, null)
            ?: throw FileNotFoundException("No cursor for $parentDocumentId")
        return cursor.use { c ->
            val out = ArrayList<DocEntry>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                out += DocEntry(
                    documentId = id,
                    name = c.getString(1) ?: id.substringAfterLast('/'),
                    mimeType = c.getString(2),
                    size = if (c.isNull(3)) null else c.getLong(3),
                    lastModified = if (c.isNull(4)) null else c.getLong(4),
                )
            }
            out
        }
    }

    override fun documentUri(treeUri: String, documentId: String): String =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUri), documentId).toString()

    private companion object {
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}

data class MediaMetadata(val title: String?, val artist: String?, val album: String?, val durationMs: Long?)

/** Reads embedded tags. Implementations must be safe to call from a background thread. */
fun interface MetadataReader {
    fun read(uri: String): MediaMetadata?
}

@Singleton
class RetrieverMetadataReader @Inject constructor(@ApplicationContext private val context: Context) : MetadataReader {
    override fun read(uri: String): MediaMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uri))
            fun key(k: Int) = retriever.extractMetadata(k)?.trim()?.takeIf { it.isNotEmpty() }
            MediaMetadata(
                title = key(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = key(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: key(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = key(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 },
            )
        } catch (e: RuntimeException) {
            null // corrupt file, unsupported container or permission revoked
        } finally {
            runCatching { retriever.release() }
        }
    }
}
