package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme

/** Connectivity shown in the status bar. */
enum class StatusConnectivity { WIFI, CELLULAR, OFFLINE, UNKNOWN }

/** "**INNOVA** Drive" wordmark. */
@Composable
fun InnovaWordmark(modifier: Modifier = Modifier) {
    val brand = stringResource(R.string.innova_brand)
    val product = stringResource(R.string.innova_product)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Medium, letterSpacing = InnovaTheme.typography.titleSmall.letterSpacing)) { append(brand) }
            append(" ")
            withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(product) }
        },
        style = InnovaTheme.typography.titleSmall,
        color = InnovaTheme.colors.textPrimary,
        maxLines = 1,
        modifier = modifier.semantics { contentDescription = "$brand $product" },
    )
}

/**
 * Top status bar (`statusBar`: 60 dp car / 48 dp compact car / 48 dp phone). Left: wordmark (Home) or section title
 * with optional back chevron. Right: [accessory] (e.g. the speed-limit sign on compact Home), park chip (only when
 * parked), connectivity, clock (`numeric`, `textPrimary`; null = not drawn, e.g. when the host draws its own clock),
 * outside temperature. [endInset] keeps the right end clear of host chrome (Android Auto's "Menü" pill).
 */
@Composable
fun InnovaStatusBar(
    clock: String?,
    modifier: Modifier = Modifier,
    title: String? = null,
    showWordmark: Boolean = title == null,
    onBack: (() -> Unit)? = null,
    parked: Boolean = false,
    connectivity: StatusConnectivity = StatusConnectivity.UNKNOWN,
    temperatureC: Int? = null,
    accessory: (@Composable () -> Unit)? = null,
    endInset: Dp = 0.dp,
) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val compact = InnovaTheme.sizes.compact
    Row(
        modifier
            .fillMaxWidth()
            .height(InnovaTheme.sizes.statusBar)
            .padding(end = (if (compact) InnovaTheme.spacing.l else InnovaTheme.spacing.xl) + endInset.coerceAtLeast(0.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            InnovaIconButton(
                icon = InnovaIcons.Back,
                contentDescription = stringResource(R.string.innova_back),
                onClick = onBack,
                size = InnovaTheme.sizes.statusBar,
                iconSize = 24.dp,
            )
        } else {
            Spacer(Modifier.width(if (compact) InnovaTheme.spacing.l else InnovaTheme.spacing.xl))
        }
        if (showWordmark) {
            InnovaWordmark()
            if (title != null) {
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Text(title, style = type.titleSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The title takes the free width (the right-hand group is measured first, so it is never pushed out).
        if (!showWordmark && title != null) {
            Text(
                title,
                style = type.titleSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Spacer(Modifier.width(InnovaTheme.spacing.m))
        } else {
            Spacer(Modifier.weight(1f))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (compact) InnovaTheme.spacing.l else InnovaTheme.spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accessory?.invoke()
            if (parked) ParkChip()
            ConnectivityIcon(connectivity)
            if (clock != null) Text(clock, style = type.numeric, color = colors.textPrimary, maxLines = 1, softWrap = false)
            if (temperatureC != null) {
                Text(
                    stringResource(R.string.innova_temperature_c, temperatureC.toString()),
                    style = type.numeric,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** "P  Park modu" chip, `primaryMuted` fill + `primary` text. */
@Composable
fun ParkChip(modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val car = isCarSurface()
    Row(
        modifier
            .height(if (car) 36.dp else 28.dp)
            .clip(shape)
            .background(colors.primaryMuted, shape)
            .padding(horizontal = InnovaTheme.spacing.s + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(InnovaIcons.Parking, null, tint = colors.primary, modifier = Modifier.size(if (car) 20.dp else 16.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.xs))
        Text(stringResource(R.string.innova_park_chip), style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Medium), color = colors.primary, maxLines = 1)
    }
}

@Composable
private fun ConnectivityIcon(connectivity: StatusConnectivity) {
    if (connectivity == StatusConnectivity.UNKNOWN) return
    val colors = InnovaTheme.colors
    val (icon, tint, label) = when (connectivity) {
        StatusConnectivity.WIFI -> Triple(InnovaIcons.Wifi, colors.textSecondary, R.string.innova_network_online)
        StatusConnectivity.CELLULAR -> Triple(InnovaIcons.Cellular, colors.textSecondary, R.string.innova_network_online)
        else -> Triple(InnovaIcons.WifiOff, colors.warning, R.string.innova_network_offline)
    }
    Icon(icon, stringResource(label), tint = tint, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
}
