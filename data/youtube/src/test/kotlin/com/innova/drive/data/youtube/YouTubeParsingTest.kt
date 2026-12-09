package com.innova.drive.data.youtube

import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeParsingTest {

    @Test
    fun `iso durations`() {
        assertEquals(3723L, IsoDuration.parseSeconds("PT1H2M3S"))
        assertEquals(59L, IsoDuration.parseSeconds("PT59S"))
        assertEquals(600L, IsoDuration.parseSeconds("PT10M"))
        assertEquals(7200L, IsoDuration.parseSeconds("PT2H"))
        assertEquals(93_784L, IsoDuration.parseSeconds("P1DT2H3M4S"))
        assertEquals(604_800L, IsoDuration.parseSeconds("P1W"))
        assertEquals(0L, IsoDuration.parseSeconds("P0D"))
        assertEquals(5L, IsoDuration.parseSeconds("pt5.5s"))
        assertNull(IsoDuration.parseSeconds("PT"))
        assertNull(IsoDuration.parseSeconds("P"))
        assertNull(IsoDuration.parseSeconds("1H2M"))
        assertNull(IsoDuration.parseSeconds(""))
        assertNull(IsoDuration.parseSeconds(null))
    }

    @Test
    fun `error reasons`() {
        val quota = """{"error":{"code":403,"errors":[{"reason":"quotaExceeded","domain":"youtube.quota"}]}}"""
        assertEquals(AppError.RateLimited(null), YouTubeErrors.fromHttp(403, quota))
        val daily = """{"error":{"code":403,"errors":[{"reason":"dailyLimitExceeded"}]}}"""
        assertEquals(AppError.RateLimited(null), YouTubeErrors.fromHttp(403, daily))
        val oldKey = """{"error":{"code":400,"errors":[{"reason":"keyInvalid"}]}}"""
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), YouTubeErrors.fromHttp(400, oldKey))
        val expired = """{"error":{"code":400,"message":"API key expired. Please renew the API key.","errors":[{"reason":"badRequest"}]}}"""
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), YouTubeErrors.fromHttp(400, expired))
        val androidBlocked = """{"error":{"code":403,"details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"API_KEY_ANDROID_APP_BLOCKED"}]}}"""
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), YouTubeErrors.fromHttp(403, androidBlocked))
        val badParam = """{"error":{"code":400,"errors":[{"reason":"invalidSearchFilter"}]}}"""
        assertEquals(AppError.Http(400), YouTubeErrors.fromHttp(400, badParam))
        assertEquals(AppError.RateLimited(null), YouTubeErrors.fromHttp(429, null))
        assertEquals(AppError.NoData, YouTubeErrors.fromHttp(404, "<html>"))
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), YouTubeErrors.fromHttp(403, "not json"))
    }

    @Test
    fun `android key headers only for googleapis hosts`() {
        val server = MockWebServer().apply { enqueue(MockResponse()); start() }
        val client = OkHttpClient.Builder().addInterceptor(AndroidKeyRestrictionInterceptor("com.innova.drive") { "AB:CD" }).build()
        client.newCall(Request.Builder().url(server.url("/x")).build()).execute().close()
        val req = server.takeRequest()
        assertNull(req.getHeader("X-Android-Package"))
        assertNull(req.getHeader("X-Android-Cert"))
        server.shutdown()
    }
}
