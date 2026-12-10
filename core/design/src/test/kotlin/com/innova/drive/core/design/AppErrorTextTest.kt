package com.innova.drive.core.design

import com.innova.drive.core.design.components.ErrorText
import com.innova.drive.core.design.components.appErrorText
import com.innova.drive.core.model.AppError
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every machine reason repositories emit maps to a specific Turkish string (never the raw reason). */
class AppErrorTextTest {

    @Test
    fun httpCodes_areGroupedByMeaning() {
        assertEquals(ErrorText(R.string.innova_error_http_forbidden, listOf(403)), appErrorText(AppError.Http(403)))
        assertEquals(ErrorText(R.string.innova_error_http_not_found, listOf(404)), appErrorText(AppError.Http(404)))
        assertEquals(ErrorText(R.string.innova_error_http_server, listOf(503)), appErrorText(AppError.Http(503)))
        assertEquals(ErrorText(R.string.innova_error_http, listOf(418)), appErrorText(AppError.Http(418)))
    }

    @Test
    fun rateLimit_usesRetryAfterWhenSane() {
        assertEquals(ErrorText(R.string.innova_error_rate_limited_seconds, listOf(30)), appErrorText(AppError.RateLimited(30)))
        assertEquals(ErrorText(R.string.innova_error_rate_limited), appErrorText(AppError.RateLimited(null)))
        assertEquals(ErrorText(R.string.innova_error_rate_limited), appErrorText(AppError.RateLimited(86_400)))
    }

    @Test
    fun unsupportedReasons_fromDataModules_haveSpecificTexts() {
        val cases = mapOf(
            "pharmacy-duty:country" to R.string.innova_error_pharmacy_country,
            "pharmacy-duty:34" to R.string.innova_error_pharmacy_province,
            "earthquake:no-source-enabled" to R.string.innova_error_earthquake_no_source,
            "spotify_not_installed" to R.string.innova_error_spotify_not_installed,
            "spotify_version" to R.string.innova_error_spotify_version,
            "spotify_not_connected" to R.string.innova_error_spotify_not_connected,
            "source_too_large" to R.string.innova_error_source_too_large,
            "unsupported_scheme:ftp" to R.string.innova_error_unsupported_scheme,
            "no LocationManager" to R.string.innova_error_location,
            "something-new" to R.string.innova_error_unsupported,
        )
        cases.forEach { (reason, res) -> assertEquals(reason, res, appErrorText(AppError.Unsupported(reason)).resId) }
    }

    @Test
    fun permissions_areNamed() {
        assertEquals(R.string.innova_error_permission_location, appErrorText(AppError.PermissionDenied("android.permission.ACCESS_FINE_LOCATION")).resId)
        assertEquals(R.string.innova_error_permission_notifications, appErrorText(AppError.PermissionDenied("POST_NOTIFICATIONS")).resId)
        assertEquals(R.string.innova_error_permission, appErrorText(AppError.PermissionDenied("CAMERA")).resId)
    }

    @Test
    fun parseAndUnknown_neverExposeDetail() {
        assertEquals(ErrorText(R.string.innova_error_parse_server), appErrorText(AppError.Parse("Unexpected JSON token at offset 12")))
        assertEquals(ErrorText(R.string.innova_error_unknown), appErrorText(AppError.Unknown("NullPointerException")))
    }
}
