package com.innova.drive.media

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyInfo

/**
 * "Now playing" song title from the stream's ICY `StreamTitle` (Shoutcast/Icecast), shown on the Android Auto media
 * card instead of only the station name. Only text the station itself sends is shown; nothing is looked up or guessed.
 *
 * ExoPlayer merges the MediaItem's own metadata over dynamic metadata, so the station name would always win
 * (`ExoPlayerImpl.buildUpdatedMediaMetadata`). [overlay] therefore rewrites the current metadata of the
 * forwarded player state: title = song, artist/subtitle = station.
 */
@UnstableApi
internal class IcyTitleTracker(
    private val isLive: (MediaItem?) -> Boolean,
    private val currentItem: () -> MediaItem?,
) : Player.Listener {

    var onChanged: () -> Unit = {}

    /** Sanitised title for [titleMediaId], or null. */
    var title: String? = null
        private set
    private var titleMediaId: String? = null

    override fun onMetadata(metadata: Metadata) {
        val item = currentItem() ?: return
        if (!isLive(item)) return
        for (i in 0 until metadata.length()) {
            val entry = metadata[i] as? IcyInfo ?: continue
            update(item.mediaId, IcyTitles.sanitize(entry.title, stationName(item)))
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem?.mediaId != titleMediaId) update(null, null)
    }

    fun clear() = update(null, null)

    private fun update(mediaId: String?, newTitle: String?) {
        val id = if (newTitle == null) null else mediaId
        if (id == titleMediaId && newTitle == title) return
        titleMediaId = id
        title = newTitle
        onChanged()
    }

    /** Puts the ICY title on the current item's metadata (only while that live item is current). */
    fun overlay(state: SimpleBasePlayer.State, current: MediaItem?): SimpleBasePlayer.State {
        val t = title ?: return state
        if (current == null || current.mediaId != titleMediaId || state.timeline.isEmpty) return state
        val md = IcyTitles.withSongTitle(state.currentMetadata, t, stationName(current))
        return state.buildUpon().setPlaylist(state.timeline, state.currentTracks, md).build()
    }

    private fun stationName(item: MediaItem): String? =
        (item.mediaMetadata.station ?: item.mediaMetadata.title)?.toString()
}

object IcyTitles {
    const val MAX_LENGTH = 120

    /** Latin-1 letters that Windows-1254 (Turkish) bytes turn into when decoded as ISO-8859-1. */
    private val CP1254_REPAIR = mapOf('ð' to 'ğ', 'Ð' to 'Ğ', 'ý' to 'ı', 'Ý' to 'İ', 'þ' to 'ş', 'Þ' to 'Ş')
    private val PLACEHOLDERS = setOf("-", "--", "?", "unknown", "bilinmiyor", "n/a", "null", "untitled", "stream", "live", "canli")

    /**
     * Cleans a raw `StreamTitle`: trims, collapses whitespace, repairs Windows-1254 mojibake (ExoPlayer falls back to
     * ISO-8859-1 when the bytes are not UTF-8, so "Þarký" becomes "Şarkı"), drops placeholders, titles that only repeat
     * the station name and anything without a letter or digit. Returns null when nothing useful is left.
     */
    fun sanitize(raw: String?, stationName: String?): String? {
        if (raw == null) return null
        var t = raw.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim().replace(Regex("\\s+"), " ")
        t = t.trim('-', ' ', '|', '/', '.', '\'', '"')
        if (t.isEmpty() || t.none { it.isLetterOrDigit() }) return null
        t = t.map { CP1254_REPAIR[it] ?: it }.joinToString("")
        val folded = VoiceQuery.fold(t)
        if (folded in PLACEHOLDERS) return null
        if (stationName != null && folded == VoiceQuery.fold(stationName)) return null
        if (t.length > MAX_LENGTH) t = t.take(MAX_LENGTH - 1).trimEnd() + "…"
        return t
    }

    /** Builds the metadata a controller should see for a live item whose stream sent [title]. */
    fun withSongTitle(base: MediaMetadata, title: String, station: String?): MediaMetadata = base.buildUpon()
        .setTitle(title)
        .setDisplayTitle(title)
        .apply { if (station != null) setArtist(station).setSubtitle(station).setStation(station) }
        .build()
}
