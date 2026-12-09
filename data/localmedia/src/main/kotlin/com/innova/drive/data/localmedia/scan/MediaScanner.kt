package com.innova.drive.data.localmedia.scan

import com.innova.drive.core.model.LocalMediaKind
import java.util.Locale

/** One row returned by a `DocumentsContract` child-documents query. */
data class DocEntry(
    val documentId: String,
    val name: String,
    val mimeType: String?,
    val size: Long?,
    val lastModified: Long?,
) {
    val isDirectory: Boolean get() = mimeType == MIME_DIR

    companion object {
        /** `DocumentsContract.Document.MIME_TYPE_DIR`. */
        const val MIME_DIR = "vnd.android.document/directory"
    }
}

/**
 * Storage Access Framework tree access. Production: [SafDocumentTree] (ContentResolver + DocumentsContract queries,
 * one query per directory instead of one `DocumentFile` call per file). Tests use an in-memory fake.
 * Methods may throw [SecurityException] when the persisted permission was revoked, or
 * [java.io.FileNotFoundException] when the tree no longer exists.
 */
interface DocumentTree {
    fun takePermission(treeUri: String)
    fun releasePermission(treeUri: String)
    fun hasPermission(treeUri: String): Boolean
    fun rootDocumentId(treeUri: String): String
    fun displayName(treeUri: String): String?
    fun children(treeUri: String, parentDocumentId: String): List<DocEntry>
    fun documentUri(treeUri: String, documentId: String): String
}

/** Which files are playable media, and which are sidecar subtitles. */
object MediaTypes {
    val AUDIO_EXTENSIONS = setOf("mp3", "flac", "aac", "m4a", "ogg", "oga", "opus", "wav")
    val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mkv", "webm", "3gp")
    val SUBTITLE_EXTENSIONS = setOf("srt", "vtt")

    private val AUDIO_MIMES = setOf(
        "audio/mpeg", "audio/mp3", "audio/flac", "audio/x-flac", "audio/aac", "audio/aacp", "audio/mp4", "audio/x-m4a",
        "audio/m4a", "audio/ogg", "audio/opus", "application/ogg", "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave",
    )
    private val VIDEO_MIMES = setOf("video/mp4", "video/x-m4v", "video/x-matroska", "video/webm", "video/3gpp")

    fun extensionOf(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun baseName(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) name else name.substring(0, dot)
    }

    /** Extension decides when known; otherwise only well-known playable MIME types are accepted. */
    fun classify(name: String, mimeType: String?): LocalMediaKind? {
        when (extensionOf(name)) {
            in AUDIO_EXTENSIONS -> return LocalMediaKind.AUDIO
            in VIDEO_EXTENSIONS -> return LocalMediaKind.VIDEO
            in SUBTITLE_EXTENSIONS -> return null
        }
        val mime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim() ?: return null
        return when (mime) {
            in AUDIO_MIMES -> LocalMediaKind.AUDIO
            in VIDEO_MIMES -> LocalMediaKind.VIDEO
            else -> null
        }
    }

    fun isSubtitle(name: String): Boolean = extensionOf(name) in SUBTITLE_EXTENSIONS
}

data class ScannedItem(
    val uri: String,
    val documentId: String,
    val displayName: String,
    /** Lower-cased relative path inside the tree; used for stable ordering (folder, then file name). */
    val sortKey: String,
    val kind: LocalMediaKind,
    val mimeType: String?,
    val size: Long?,
    val lastModified: Long?,
    val subtitleUri: String?,
)

data class ScanResult(val items: List<ScannedItem>, val truncated: Boolean)

/** Recursive, bounded SAF scan. Pure logic over [DocumentTree]; runs on a background dispatcher. */
class MediaScanner(
    private val tree: DocumentTree,
    private val maxDepth: Int = 12,
    private val maxItems: Int = 20_000,
) {
    fun scan(treeUri: String, isCancelled: () -> Boolean = { false }): ScanResult {
        val out = ArrayList<ScannedItem>()
        val queue = ArrayDeque<Triple<String, String, Int>>() // documentId, relative path, depth
        queue += Triple(tree.rootDocumentId(treeUri), "", 0)
        while (queue.isNotEmpty()) {
            if (isCancelled()) break
            val (dirId, path, depth) = queue.removeFirst()
            val entries = tree.children(treeUri, dirId)
            val subtitles = entries.filter { !it.isDirectory && MediaTypes.isSubtitle(it.name) }
            for (e in entries) {
                if (e.isDirectory) {
                    // Hidden folders (".thumbnails", ".trash") hold no user media.
                    if (!e.name.startsWith(".") && depth + 1 <= maxDepth) queue += Triple(e.documentId, "$path${e.name}/", depth + 1)
                    continue
                }
                val kind = MediaTypes.classify(e.name, e.mimeType) ?: continue
                val subtitle = if (kind == LocalMediaKind.VIDEO) matchSubtitle(e.name, subtitles) else null
                out += ScannedItem(
                    uri = tree.documentUri(treeUri, e.documentId),
                    documentId = e.documentId,
                    displayName = e.name,
                    sortKey = (path + e.name).lowercase(Locale.ROOT),
                    kind = kind,
                    mimeType = e.mimeType,
                    size = e.size,
                    lastModified = e.lastModified,
                    subtitleUri = subtitle?.let { tree.documentUri(treeUri, it.documentId) },
                )
                if (out.size >= maxItems) return ScanResult(out, truncated = true)
            }
        }
        return ScanResult(out, truncated = false)
    }

    companion object {
        private val PREFERRED_LANGS = listOf("tr", "tur", "turkish", "türkçe", "turkce")

        /**
         * Sidecar subtitle for [videoName] among [candidates] in the same folder:
         * `Film.srt` (exact base name) > `Film.tr.srt` (Turkish) > `Film.<other>.srt`; `.srt` before `.vtt` on ties.
         */
        fun matchSubtitle(videoName: String, candidates: List<DocEntry>): DocEntry? {
            val base = MediaTypes.baseName(videoName).lowercase(Locale.ROOT)
            var best: DocEntry? = null
            var bestScore = Int.MAX_VALUE
            for (c in candidates) {
                val subBase = MediaTypes.baseName(c.name).lowercase(Locale.ROOT)
                val score = when {
                    subBase == base -> 0
                    subBase.startsWith("$base.") -> {
                        val lang = subBase.removePrefix("$base.")
                        if (lang in PREFERRED_LANGS) 10 else 20
                    }
                    else -> continue
                } + if (MediaTypes.extensionOf(c.name) == "srt") 0 else 1
                if (score < bestScore) {
                    best = c
                    bestScore = score
                }
            }
            return best
        }
    }
}
