package com.innova.drive.data.youtube.publicfeed

import android.util.Xml
import com.innova.drive.core.model.AppError
import java.io.IOException
import java.io.StringReader
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser

/** HTTP failure of a public YouTube endpoint, already mapped to [AppError]. */
class PublicFeedException(val error: AppError) : IOException(error.toString())

/**
 * Keyless, official public YouTube endpoints:
 *  - channel upload feed `https://www.youtube.com/feeds/videos.xml?channel_id=<UC…>` (Atom, latest 15 uploads),
 *  - oEmbed `https://www.youtube.com/oembed?url=<watch url>&format=json` (title/author/thumbnail of one video).
 * Both were verified from the build container on 2026-12-09 (HTTP 200). No API key, no scraping.
 */
@Singleton
class YouTubePublicClient @Inject constructor(private val client: OkHttpClient) {

    /** Overridden by tests (MockWebServer). */
    internal var baseUrl: String = "https://www.youtube.com/"

    private val json = Json { ignoreUnknownKeys = true }

    /** Blocking; call on an IO dispatcher. */
    fun channelFeed(channelId: String): RssFeed {
        val url = (baseUrl + "feeds/videos.xml").toHttpUrl().newBuilder().addQueryParameter("channel_id", channelId).build()
        return RssParser.parse(get(url.toString()))
    }

    /** Blocking; call on an IO dispatcher. */
    fun oembed(videoId: String): OEmbed {
        val url = (baseUrl + "oembed").toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId")
            .addQueryParameter("format", "json")
            .build()
        return json.decodeFromString(OEmbed.serializer(), get(url.toString()))
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("Accept", "*/*").build()
        client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) {
                throw PublicFeedException(
                    when (r.code) {
                        404, 410 -> AppError.NoData
                        // oEmbed answers 401/403 for private or non-embeddable videos.
                        401, 403 -> AppError.Unsupported(NOT_EMBEDDABLE)
                        429 -> AppError.RateLimited(r.header("Retry-After")?.toLongOrNull())
                        else -> AppError.Http(r.code)
                    },
                )
            }
            return r.body?.string() ?: throw PublicFeedException(AppError.NoData)
        }
    }

    companion object {
        /** [AppError.Unsupported] reason: the video is private or its owner disabled embedding. */
        const val NOT_EMBEDDABLE = "not_embeddable"
    }
}

@Serializable
data class OEmbed(
    val title: String? = null,
    @kotlinx.serialization.SerialName("author_name") val authorName: String? = null,
    @kotlinx.serialization.SerialName("author_url") val authorUrl: String? = null,
    @kotlinx.serialization.SerialName("thumbnail_url") val thumbnailUrl: String? = null,
)

data class RssEntry(
    val videoId: String,
    val title: String,
    val channelId: String?,
    val channelTitle: String?,
    val published: Instant?,
    val thumbnailUrl: String?,
    val views: Long?,
)

data class RssFeed(val channelId: String?, val title: String?, val entries: List<RssEntry>)

/** Atom parser for the public channel feed (namespaces: Atom, `yt:`, `media:`). */
object RssParser {
    private const val YT = "http://www.youtube.com/xml/schemas/2015"
    private const val MEDIA = "http://search.yahoo.com/mrss/"

    fun parse(xml: String): RssFeed {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        p.setInput(StringReader(xml))
        var feedTitle: String? = null
        var feedChannel: String? = null
        val entries = ArrayList<RssEntry>()

        var inEntry = false
        var inAuthor = false
        var videoId: String? = null
        var title: String? = null
        var channelId: String? = null
        var author: String? = null
        var published: Instant? = null
        var thumb: String? = null
        var views: Long? = null

        var sawFeed = false
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val ns = p.namespace
                when {
                    p.name == "feed" -> sawFeed = true
                    p.name == "entry" -> {
                        inEntry = true
                        videoId = null; title = null; channelId = null; author = null; published = null; thumb = null; views = null
                    }
                    p.name == "author" -> inAuthor = true
                    ns == YT && p.name == "videoId" && inEntry -> videoId = p.nextText().trim()
                    ns == YT && p.name == "channelId" -> {
                        val v = p.nextText().trim()
                        if (inEntry) channelId = v else feedChannel = if (v.startsWith("UC")) v else "UC$v"
                    }
                    ns == MEDIA && p.name == "thumbnail" && inEntry -> thumb = p.getAttributeValue(null, "url")
                    ns == MEDIA && p.name == "statistics" && inEntry -> views = p.getAttributeValue(null, "views")?.toLongOrNull()
                    ns != MEDIA && p.name == "title" -> {
                        val v = p.nextText().trim()
                        if (inEntry) title = v else if (feedTitle == null) feedTitle = v
                    }
                    p.name == "name" && inAuthor && inEntry -> author = p.nextText().trim()
                    p.name == "published" && inEntry -> published = runCatching { OffsetDateTime.parse(p.nextText().trim()).toInstant() }.getOrNull()
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (p.name) {
                    "author" -> inAuthor = false
                    "entry" -> {
                        inEntry = false
                        val id = videoId
                        val t = title
                        if (id != null && t != null) entries += RssEntry(id, t, channelId, author, published, thumb, views)
                    }
                }
            }
            event = p.next()
        }
        // An empty or non-Atom body (captive portal, error page) is a parse error, never "a channel without videos".
        if (!sawFeed) throw org.xmlpull.v1.XmlPullParserException("not an Atom feed")
        return RssFeed(feedChannel, feedTitle, entries)
    }
}
