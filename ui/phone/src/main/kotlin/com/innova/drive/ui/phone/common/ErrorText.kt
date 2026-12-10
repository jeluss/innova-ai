package com.innova.drive.ui.phone.common

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.innova.drive.core.design.components.serviceName
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.model.AppError
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.components.PhoneIcons

/** What the user can do about an error; the screen decides how to wire it. */
enum class ErrorAction { RETRY, GRANT_LOCATION, LOCATION_SETTINGS, NOTIFICATION_SETTINGS, OPEN_KEYS, NONE }

/** Short Turkish headline for every [AppError]. */
@Composable
fun errorTitle(error: AppError): String = when (error) {
    AppError.NoNetwork -> stringResource(R.string.phone_v3_err_network_title)
    AppError.Timeout -> stringResource(R.string.phone_v3_err_timeout_title)
    is AppError.Http -> stringResource(R.string.phone_v3_err_http_title, error.code)
    is AppError.RateLimited -> stringResource(R.string.phone_v3_err_rate_title)
    is AppError.MissingApiKey -> stringResource(R.string.phone_v3_err_missing_key_title, serviceName(error.service))
    is AppError.InvalidApiKey -> stringResource(R.string.phone_v3_err_invalid_key_title, serviceName(error.service))
    is AppError.PermissionDenied -> stringResource(
        when (error.permission) {
            Manifest.permission.POST_NOTIFICATIONS -> R.string.phone_v3_err_perm_notif_title
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION -> R.string.phone_v3_err_perm_location_title
            else -> R.string.phone_v3_err_perm_title
        },
    )
    AppError.LocationUnavailable -> stringResource(R.string.phone_v3_err_location_title)
    is AppError.Unsupported -> stringResource(R.string.phone_v3_err_unsupported_title)
    AppError.NoData -> stringResource(R.string.phone_v3_err_no_data_title)
    is AppError.Parse -> stringResource(R.string.phone_v3_err_parse_title)
    is AppError.Unknown -> stringResource(R.string.phone_v3_err_unknown_title)
}

/** One or two sentences: why it happened and what helps. */
@Composable
fun errorBody(error: AppError): String = when (error) {
    AppError.NoNetwork -> stringResource(R.string.phone_v3_err_network_body)
    AppError.Timeout -> stringResource(R.string.phone_v3_err_timeout_body)
    is AppError.Http -> stringResource(R.string.phone_v3_err_http_body)
    is AppError.RateLimited -> error.retryAfterSeconds?.takeIf { it > 0 }
        ?.let { stringResource(R.string.phone_v3_err_rate_body_seconds, it.toInt()) }
        ?: stringResource(R.string.phone_v3_err_rate_body)
    is AppError.MissingApiKey -> stringResource(R.string.phone_v3_err_missing_key_body)
    is AppError.InvalidApiKey -> stringResource(R.string.phone_v3_err_invalid_key_body)
    is AppError.PermissionDenied -> stringResource(
        when (error.permission) {
            Manifest.permission.POST_NOTIFICATIONS -> R.string.phone_v3_err_perm_notif_body
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION -> R.string.phone_v3_err_perm_location_body
            else -> R.string.phone_v3_err_perm_body
        },
    )
    AppError.LocationUnavailable -> stringResource(R.string.phone_v3_err_location_body)
    is AppError.Unsupported -> stringResource(R.string.phone_v3_err_unsupported_body)
    AppError.NoData -> stringResource(R.string.phone_v3_err_no_data_body)
    is AppError.Parse -> stringResource(R.string.phone_v3_err_parse_body)
    is AppError.Unknown -> stringResource(R.string.phone_v3_err_unknown_body)
}

fun errorIcon(error: AppError): ImageVector = when (error) {
    AppError.NoNetwork, AppError.Timeout -> InnovaIcons.Offline
    is AppError.MissingApiKey, is AppError.InvalidApiKey -> InnovaIcons.Key
    is AppError.PermissionDenied ->
        if (error.permission == Manifest.permission.POST_NOTIFICATIONS) PhoneIcons.Notifications else InnovaIcons.Places
    AppError.LocationUnavailable -> InnovaIcons.NearMe
    AppError.NoData, is AppError.Unsupported -> InnovaIcons.Info
    else -> InnovaIcons.Error
}

fun errorAction(error: AppError): ErrorAction = when (error) {
    is AppError.PermissionDenied ->
        if (error.permission == Manifest.permission.POST_NOTIFICATIONS) ErrorAction.NOTIFICATION_SETTINGS else ErrorAction.GRANT_LOCATION
    is AppError.MissingApiKey, is AppError.InvalidApiKey -> ErrorAction.OPEN_KEYS
    is AppError.Unsupported -> ErrorAction.NONE
    AppError.LocationUnavailable -> ErrorAction.RETRY
    else -> ErrorAction.RETRY
}
