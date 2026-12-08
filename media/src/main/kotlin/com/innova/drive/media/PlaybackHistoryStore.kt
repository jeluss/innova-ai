package com.innova.drive.media

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One played item, with everything needed to play it again without the original repository. */
data class HistoryEntry(
    val mediaId: String,
    val title: String,
    val subtitle: String?,
    val artworkUri: String?,
    val playbackUri: String,
    val isLive: Boolean,
    val folderUri: String?,
    val mimeType: String?,
    val positionMs: Long,
    val playedAtMillis: Long,
)

/**
 * "Son çalınanlar" (radio + local) and the last played item for resumption, kept in a private
 * SharedPreferences file of the media module. Holds no secrets.
 */
class PlaybackHistoryStore(private val prefs: SharedPreferences, private val maxEntries: Int = MAX_ENTRIES) {

    private val lock = Any()

    fun entries(): List<HistoryEntry> = synchronized(lock) { read() }

    fun last(): HistoryEntry? = entries().firstOrNull()

    fun find(mediaId: String): HistoryEntry? = entries().firstOrNull { it.mediaId == mediaId }

    fun record(entry: HistoryEntry) = synchronized(lock) {
        val updated = listOf(entry) + read().filter { it.mediaId != entry.mediaId }
        write(updated.take(maxEntries))
    }

    fun updatePosition(mediaId: String, positionMs: Long) = synchronized(lock) {
        val current = read()
        if (current.none { it.mediaId == mediaId }) return@synchronized
        write(current.map { if (it.mediaId == mediaId) it.copy(positionMs = positionMs.coerceAtLeast(0L)) else it })
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY_ENTRIES).apply() }

    private fun read(): List<HistoryEntry> {
        val json = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.toEntry() }
        } catch (e: org.json.JSONException) {
            emptyList()
        }
    }

    private fun write(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    private fun HistoryEntry.toJson() = JSONObject().apply {
        put("id", mediaId)
        put("title", title)
        putOpt("subtitle", subtitle)
        putOpt("art", artworkUri)
        put("uri", playbackUri)
        put("live", isLive)
        putOpt("folder", folderUri)
        putOpt("mime", mimeType)
        put("pos", positionMs)
        put("at", playedAtMillis)
    }

    private fun JSONObject.toEntry(): HistoryEntry? {
        val id = optString("id").takeIf { it.isNotEmpty() } ?: return null
        val uri = optString("uri").takeIf { it.isNotEmpty() } ?: return null
        return HistoryEntry(
            mediaId = id,
            title = optString("title"),
            subtitle = optStringOrNull("subtitle"),
            artworkUri = optStringOrNull("art"),
            playbackUri = uri,
            isLive = optBoolean("live"),
            folderUri = optStringOrNull("folder"),
            mimeType = optStringOrNull("mime"),
            positionMs = optLong("pos"),
            playedAtMillis = optLong("at"),
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotEmpty() } else null

    companion object {
        const val PREFS_NAME = "innova_media_history"
        private const val KEY_ENTRIES = "entries"
        const val MAX_ENTRIES = 30

        fun create(context: Context): PlaybackHistoryStore =
            PlaybackHistoryStore(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
    }
}
