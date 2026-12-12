package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.UiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Static skeleton rows (no infinite shimmer: calm on the road, idle-friendly in tests). */
@Composable
fun LoadingSkeleton(modifier: Modifier = Modifier, rows: Int = 4, withLeading: Boolean = true) {
    val label = stringResource(R.string.innova_loading)
    val block = InnovaTheme.colors.surfaceElevated
    Column(
        modifier.semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
    ) {
        repeat(rows) { i ->
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                if (withLeading) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block))
                    Spacer(Modifier.width(InnovaTheme.spacing.m))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.55f else 0.4f).height(12.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block))
                    Box(Modifier.fillMaxWidth(0.3f).height(10.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block.copy(alpha = 0.6f)))
                }
            }
        }
    }
}

/** Inline 20 dp progress with label, for loading inside a card. */
@Composable
fun InlineLoading(modifier: Modifier = Modifier, text: String = stringResource(R.string.innova_loading)) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(InnovaTheme.sizes.iconSmall), color = InnovaTheme.colors.primary, strokeWidth = 2.dp, trackColor = Color.Transparent)
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(text, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
    }
}

/** Centered message block used by empty/error/missing-key states. */
@Composable
fun MessageView(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    tone: AlertTone = AlertTone.INFO,
    action: (@Composable () -> Unit)? = null,
) {
    val car = isCarSurface()
    val compact = InnovaTheme.sizes.compact
    val block: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = if (car) 560.dp else 420.dp)) {
            TintedIconCircle(icon, tone, size = if (compact) 40.dp else if (car) 56.dp else 44.dp)
            Spacer(Modifier.height(if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m))
            Text(
                title,
                style = InnovaTheme.typography.titleSmall,
                color = InnovaTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (body != null) {
                Spacer(Modifier.height(InnovaTheme.spacing.xs))
                Text(
                    body,
                    style = InnovaTheme.typography.bodySmall,
                    color = InnovaTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (action != null) {
                Spacer(Modifier.height(InnovaTheme.spacing.l))
                action()
            }
        }
    }
    if (!car) {
        Box(modifier.fillMaxSize().padding(InnovaTheme.spacing.l), contentAlignment = Alignment.Center) { block() }
        return
    }
    // Car: on short canvases the block scrolls rather than clipping its action (never inside an unbounded parent).
    BoxWithConstraints(modifier.fillMaxSize()) {
        val inner = if (constraints.hasBoundedHeight) {
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
        } else {
            Modifier.fillMaxWidth()
        }
        Box(inner.padding(if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.l), contentAlignment = Alignment.Center) { block() }
    }
}

@Composable
fun EmptyView(title: String, modifier: Modifier = Modifier, body: String? = null, icon: ImageVector = InnovaIcons.Info, action: (@Composable () -> Unit)? = null) =
    MessageView(icon, title, modifier, body, AlertTone.INFO, action)

/** Inline error with "Tekrar dene". Missing/invalid API keys are routed to [MissingKeyView]. */
@Composable
fun ErrorView(error: AppError, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    when (error) {
        is AppError.MissingApiKey -> MissingKeyView(error.service, modifier)
        is AppError.InvalidApiKey -> MissingKeyView(error.service, modifier, invalid = true)
        else -> MessageView(
            icon = if (error is AppError.NoNetwork) InnovaIcons.Offline else InnovaIcons.Error,
            title = appErrorMessage(error),
            modifier = modifier,
            tone = if (error is AppError.NoData) AlertTone.INFO else AlertTone.WARNING,
            action = onRetry?.let { retry -> { SecondaryButton(stringResource(R.string.innova_retry), retry, icon = InnovaIcons.Refresh) } },
        )
    }
}

/** "TomTom anahtarı gerekli — Telefonda Ayarlar > API anahtarları". */
@Composable
fun MissingKeyView(service: ApiService, modifier: Modifier = Modifier, invalid: Boolean = false) {
    val name = serviceName(service)
    MessageView(
        icon = InnovaIcons.Key,
        title = stringResource(if (invalid) R.string.innova_invalid_key_title else R.string.innova_missing_key_title, name),
        body = stringResource(R.string.innova_missing_key_hint),
        modifier = modifier,
        tone = AlertTone.WARNING,
    )
}

/** "Son güncelleme 14:26 • çevrimdışı" caption: `warning` icon, `textSecondary` text. */
@Composable
fun StaleDataCaption(
    fetchedAt: Instant,
    modifier: Modifier = Modifier,
    offline: Boolean = true,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val time = TimeFormatter.withZone(zone).format(fetchedAt)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(InnovaIcons.Offline, null, tint = InnovaTheme.colors.warning, modifier = Modifier.size(if (isCarSurface()) 20.dp else 14.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.xs))
        Text(
            stringResource(if (offline) R.string.innova_stale_caption_offline else R.string.innova_stale_caption, time),
            style = InnovaTheme.typography.caption,
            color = InnovaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Renders a [UiState]: skeleton while loading, [ErrorView] on failure, [content] when ready.
 * When data is stale (served from cache after an error) a [StaleDataCaption] is shown above the content.
 */
@Composable
fun <T> UiStateView(
    state: UiState<T>,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    loading: @Composable () -> Unit = { LoadingSkeleton(Modifier.padding(InnovaTheme.spacing.s)) },
    content: @Composable (data: T, provenance: DataProvenance?) -> Unit,
) {
    Box(modifier) {
        when (state) {
            UiState.Loading -> loading()
            is UiState.Failed -> ErrorView(state.error, onRetry = onRetry)
            is UiState.Ready -> Column {
                val prov = state.provenance
                if (state.staleError != null && prov != null) {
                    StaleDataCaption(prov.fetchedAt, Modifier.padding(bottom = InnovaTheme.spacing.s), offline = state.staleError is AppError.NoNetwork || prov.fromCache)
                }
                content(state.data, prov)
            }
        }
    }
}

@Composable
fun serviceName(service: ApiService): String = stringResource(
    when (service) {
        ApiService.OPEN_METEO -> R.string.innova_service_open_meteo
        ApiService.RADIO_BROWSER -> R.string.innova_service_radio_browser
        ApiService.OVERPASS -> R.string.innova_service_overpass
        ApiService.TOMTOM_TRAFFIC -> R.string.innova_service_tomtom
        ApiService.YOUTUBE_DATA -> R.string.innova_service_youtube
        ApiService.SPOTIFY -> R.string.innova_service_spotify
    },
)

/** String resource + format args describing an [AppError]. Pure, so the mapping is unit-testable. */
data class ErrorText(val resId: Int, val args: List<Any> = emptyList())

/**
 * Turkish text for every [AppError], including the machine reasons repositories put into
 * [AppError.Unsupported] / [AppError.PermissionDenied] / [AppError.Http] (never shown raw).
 * Missing/invalid keys need the service name and are formatted by [appErrorMessage].
 */
fun appErrorText(error: AppError): ErrorText = when (error) {
    AppError.NoNetwork -> ErrorText(R.string.innova_error_no_network)
    AppError.Timeout -> ErrorText(R.string.innova_error_timeout)
    is AppError.Http -> when (error.code) {
        401, 403, 451 -> ErrorText(R.string.innova_error_http_forbidden, listOf(error.code))
        404, 410 -> ErrorText(R.string.innova_error_http_not_found, listOf(error.code))
        in 500..599 -> ErrorText(R.string.innova_error_http_server, listOf(error.code))
        else -> ErrorText(R.string.innova_error_http, listOf(error.code))
    }
    is AppError.RateLimited -> error.retryAfterSeconds?.takeIf { it in 1..3_600 }
        ?.let { ErrorText(R.string.innova_error_rate_limited_seconds, listOf(it.toInt())) }
        ?: ErrorText(R.string.innova_error_rate_limited)
    is AppError.MissingApiKey -> ErrorText(R.string.innova_missing_key_title)
    is AppError.InvalidApiKey -> ErrorText(R.string.innova_invalid_key_title)
    is AppError.PermissionDenied -> when {
        error.permission.contains("LOCATION", ignoreCase = true) -> ErrorText(R.string.innova_error_permission_location)
        error.permission.contains("NOTIFICATION", ignoreCase = true) -> ErrorText(R.string.innova_error_permission_notifications)
        else -> ErrorText(R.string.innova_error_permission)
    }
    AppError.LocationUnavailable -> ErrorText(R.string.innova_error_location)
    is AppError.Unsupported -> unsupportedText(error.reason)
    AppError.NoData -> ErrorText(R.string.innova_error_no_data)
    is AppError.Parse -> ErrorText(R.string.innova_error_parse_server)
    is AppError.Unknown -> ErrorText(R.string.innova_error_unknown)
}

private fun unsupportedText(reason: String): ErrorText = when {
    reason == "pharmacy-duty:country" -> ErrorText(R.string.innova_error_pharmacy_country)
    reason.startsWith("pharmacy-duty") -> ErrorText(R.string.innova_error_pharmacy_province)
    reason.startsWith("earthquake:no-source") -> ErrorText(R.string.innova_error_earthquake_no_source)
    reason == "spotify_not_installed" -> ErrorText(R.string.innova_error_spotify_not_installed)
    reason == "spotify_version" -> ErrorText(R.string.innova_error_spotify_version)
    reason == "spotify_not_connected" -> ErrorText(R.string.innova_error_spotify_not_connected)
    reason == "source_too_large" -> ErrorText(R.string.innova_error_source_too_large)
    reason.startsWith("unsupported_scheme") -> ErrorText(R.string.innova_error_unsupported_scheme)
    reason.contains("LocationManager", ignoreCase = true) -> ErrorText(R.string.innova_error_location)
    else -> ErrorText(R.string.innova_error_unsupported)
}

/** User-presentable Turkish message for an [AppError]. */
@Composable
fun appErrorMessage(error: AppError): String = when (error) {
    is AppError.MissingApiKey -> stringResource(R.string.innova_missing_key_title, serviceName(error.service))
    is AppError.InvalidApiKey -> stringResource(R.string.innova_invalid_key_title, serviceName(error.service))
    else -> {
        val t = appErrorText(error)
        stringResource(t.resId, *t.args.toTypedArray())
    }
}
