package com.innova.drive.data.localmedia

import com.innova.drive.data.localmedia.scan.DocEntry
import com.innova.drive.data.localmedia.scan.DocumentTree
import java.io.FileNotFoundException

/**
 * In-memory SAF tree. Document ids are paths like `primary:Music/Album/01.mp3`, URIs mimic the
 * ExternalStorageProvider format so prefix logic matches real devices.
 */
internal class FakeDocumentTree : DocumentTree {
    class Node(val name: String, val mime: String?, val size: Long? = 1000, val modified: Long? = 1) {
        val children = mutableListOf<Node>()
        val isDir get() = mime == DocEntry.MIME_DIR
    }

    private val roots = mutableMapOf<String, Node>()   // treeUri -> root node
    private val rootIds = mutableMapOf<String, String>() // treeUri -> root document id
    val granted = mutableSetOf<String>()
    val denyTake = mutableSetOf<String>()
    var childrenQueries = 0

    fun tree(rootDocId: String): String {
        val treeUri = "content://com.android.externalstorage.documents/tree/" + rootDocId.replace(":", "%3A").replace("/", "%2F")
        roots[treeUri] = Node(rootDocId.substringAfterLast('/').substringAfterLast(':'), DocEntry.MIME_DIR)
        rootIds[treeUri] = rootDocId
        return treeUri
    }

    fun dir(treeUri: String, path: String): Node = path.split('/').filter { it.isNotEmpty() }.fold(roots.getValue(treeUri)) { node, part ->
        node.children.firstOrNull { it.name == part && it.isDir } ?: Node(part, DocEntry.MIME_DIR).also { node.children += it }
    }

    fun file(treeUri: String, path: String, mime: String? = null, size: Long? = 1000, modified: Long? = 1) {
        val parent = dir(treeUri, path.substringBeforeLast('/', ""))
        parent.children.removeAll { it.name == path.substringAfterLast('/') }
        parent.children += Node(path.substringAfterLast('/'), mime, size, modified)
    }

    fun delete(treeUri: String, path: String) {
        dir(treeUri, path.substringBeforeLast('/', "")).children.removeAll { it.name == path.substringAfterLast('/') }
    }

    override fun takePermission(treeUri: String) {
        if (treeUri in denyTake) throw SecurityException("No persistable permission grant for $treeUri")
        granted += treeUri
    }

    override fun releasePermission(treeUri: String) { granted -= treeUri }
    override fun hasPermission(treeUri: String): Boolean = treeUri in granted
    override fun rootDocumentId(treeUri: String): String = rootIds[treeUri] ?: throw FileNotFoundException(treeUri)
    override fun displayName(treeUri: String): String? = roots[treeUri]?.name

    override fun children(treeUri: String, parentDocumentId: String): List<DocEntry> {
        childrenQueries++
        if (treeUri !in granted) throw SecurityException("Permission Denial: reading $treeUri")
        val rootId = rootDocumentId(treeUri)
        val rel = parentDocumentId.removePrefix(rootId).trim('/')
        val node = if (rel.isEmpty()) roots.getValue(treeUri) else dir(treeUri, rel)
        return node.children.map { c ->
            DocEntry("$parentDocumentId/${c.name}", c.name, c.mime, if (c.isDir) null else c.size, c.modified)
        }
    }

    override fun documentUri(treeUri: String, documentId: String): String =
        "$treeUri/document/" + documentId.replace(":", "%3A").replace("/", "%2F")
}
