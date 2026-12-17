package com.innova.drive.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.innova.drive.core.model.AverageSpeedZone
import com.innova.drive.core.model.CameraAhead
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.RouteCameraKind
import com.innova.drive.core.model.Signpost
import com.innova.drive.core.design.components.SpeedLimitSign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.GpsOff
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Traffic
import androidx.compose.material3.Icon

/** Colours of the guidance panels (same on phone and car; the map is always dark around them). */
object GuidanceColors {
    val panel = Color(0xF2111419)
    val panelStroke = Color(0x1FFFFFFF)
    val textSecondary = Color(0xFFB4BAC4)
    val sign = Color(0xFF1F5FD1)
    val signText = Color.White
    val progressTrack = Color(0x26FFFFFF)
    /** Motorway (otoyol) signs are green in Turkey; city / state road signs blue ([sign]). */
    val signMotorway = Color(0xFF00744A)
    /** Junction diagram: roads not taken, and the faint road bed under every arm. */
    val junctionDim = Color(0x73FFFFFF)
    val junctionRoad = Color(0x1FFFFFFF)
    /** Secondary row inside a guidance card ("Sonra", lane hints). */
    val panelRaised = Color(0x14FFFFFF)
    /** Over the limit (speed readout, camera badge, average speed). */
    val over = Color(0xFFE5383B)
}

/** Maneuvers that only exist on motorways (their signposts are green). */
fun isMotorwayManeuver(maneuver: String?): Boolean = maneuver != null &&
    (maneuver.startsWith("exitMotorway") || maneuver.startsWith("switchMotorway") || maneuver.startsWith("enterMotorway") || maneuver == "takeExit")

/** Motorway sign look: road number badge and/or "Çıkış 3 · Kadıköy" on blue. Nothing when TomTom sent neither. */
@Composable
fun SignpostRow(signpost: Signpost?, roadNumber: String?, modifier: Modifier = Modifier, textSize: Int = 14, motorway: Boolean = false) {
    val signColor = if (motorway) GuidanceColors.signMotorway else GuidanceColors.sign
    val toward = listOfNotNull(signpost?.toward, signpost?.exitName?.takeIf { signpost.toward == null }).firstOrNull()
    val exit = signpost?.exitNumber
    if (toward == null && exit == null && roadNumber == null) return
    val style = TextStyle(color = GuidanceColors.signText, fontSize = textSize.sp, fontWeight = FontWeight.SemiBold)
    Row(modifier.testTag("navi_signpost"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (roadNumber != null) {
            Box(Modifier.clip(RoundedCornerShape(4.dp)).background(signColor).border(1.5.dp, Color.White, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text(roadNumber, style = style, maxLines = 1)
            }
        }
        if (toward != null || exit != null) {
            Row(
                Modifier.weight(1f, fill = false).clip(RoundedCornerShape(4.dp)).background(signColor).border(1.dp, GuidanceColors.signText.copy(alpha = 0.85f), RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (exit != null) {
                    Text(stringResource(R.string.nav_exit, exit), style = style, maxLines = 1)
                    if (toward != null) Text("  ·  ", style = style)
                }
                if (toward != null) Text(toward, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Current speed in a dark disc; turns red above the route's limit (+3 km/h tolerance for GPS). */
@Composable
fun SpeedReadout(speedKmh: Float?, limitKmh: Int?, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val v = speedKmh?.toInt() ?: return
    val over = limitKmh != null && v > limitKmh + 3
    val cd = stringResource(R.string.nav_speed_cd, v)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (over) GuidanceColors.over else GuidanceColors.panel)
            .border(1.dp, GuidanceColors.panelStroke, CircleShape)
            .semantics { contentDescription = cd }
            .testTag("navi_speed"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(v.toString(), style = TextStyle(color = Color.White, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(stringResource(R.string.nav_kmh), style = TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = (size.value * 0.16f).sp), maxLines = 1)
        }
    }
}

/** Thin bar: how much of the route is driven. Drawn in the draw phase only. */
@Composable
fun RouteProgressBar(fraction: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(GuidanceColors.progressTrack)
            .drawBehind {
                val f = fraction().coerceIn(0f, 1f)
                drawRect(MapPalette.route, size = size.copy(width = size.width * f))
            }
            .testTag("navi_progress"),
    )
}


/** Above the limit with the same +3 km/h GPS tolerance as [SpeedReadout]. */
fun overLimit(speedKmh: Float?, limitKmh: Int?): Boolean = speedKmh != null && limitKmh != null && speedKmh.toInt() > limitKmh + 3

/** "450 m" (10 m steps) below 1 km, "1,2 km" above. Pure. */
fun cameraDistanceText(meters: Double): String {
    val m = meters.coerceAtLeast(0.0)
    if (m < 995) return "${(Math.round(m / 10.0) * 10).coerceAtLeast(10)} m"
    val tenths = Math.round(m / 100.0)
    return "${tenths / 10},${tenths % 10} km"
}

/**
 * Speed / red-light camera ahead: camera glyph, the enforced limit and the distance, [height] tall (the speed cluster's
 * size). Red while the car is above the camera's limit.
 */
@Composable
fun CameraBadge(camera: CameraAhead, speedKmh: Float?, modifier: Modifier = Modifier, height: Dp = 56.dp) {
    val c = camera.camera
    val limit = c.maxSpeedKmh?.takeIf { c.kind != RouteCameraKind.RED_LIGHT }
    val over = overLimit(speedKmh, limit)
    val dist = cameraDistanceText(camera.distanceMeters)
    val red = c.kind == RouteCameraKind.RED_LIGHT
    val cd = when {
        red -> stringResource(R.string.nav_camera_red_cd, dist)
        limit != null -> stringResource(R.string.nav_camera_limit_cd, limit, dist)
        else -> stringResource(R.string.nav_camera_cd, dist)
    }
    val shape = RoundedCornerShape(height / 4)
    Row(
        modifier
            .height(height)
            .clip(shape)
            .background(if (over) GuidanceColors.over else GuidanceColors.panel)
            .border(1.dp, GuidanceColors.panelStroke, shape)
            .testTag("navi_camera")
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (red) Icons.Outlined.Traffic else Icons.Outlined.PhotoCamera,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(height * 0.42f),
        )
        Column(verticalArrangement = Arrangement.Center) {
            if (limit != null) {
                Text(limit.toString(), style = TextStyle(color = Color.White, fontSize = (height.value * 0.36f).coerceAtLeast(16f).sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = Modifier.testTag("navi_camera_limit"))
            }
            Text(dist, style = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.Medium), maxLines = 1, modifier = Modifier.testTag("navi_camera_distance"))
        }
    }
}

/**
 * "Ortalama hız" section: the running average (red above the section limit), [height] tall; the section's limit sign
 * only when it differs from [routeLimitKmh] (the sign already shown beside the speed).
 */
@Composable
fun AverageSpeedChip(zone: AverageSpeedZone, modifier: Modifier = Modifier, height: Dp = 56.dp, routeLimitKmh: Int? = null) {
    val avg = zone.averageKmh?.toInt()
    val over = avg != null && overLimit(avg.toFloat(), zone.limitKmh)
    val label = stringResource(R.string.nav_average_speed)
    val cd = listOfNotNull(
        label,
        zone.limitKmh?.let { stringResource(R.string.nav_average_limit_cd, it) },
        avg?.let { stringResource(R.string.nav_speed_cd, it) },
    ).joinToString(", ")
    val shape = RoundedCornerShape(height / 4)
    Row(
        modifier
            .height(height)
            .clip(shape)
            .background(if (over) GuidanceColors.over else GuidanceColors.panel)
            .border(1.dp, GuidanceColors.panelStroke, shape)
            .testTag("navi_average")
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(start = if (zone.limitKmh != null && zone.limitKmh != routeLimitKmh) 6.dp else 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        zone.limitKmh?.takeIf { it != routeLimitKmh }?.let { SpeedLimitSign(it, size = height - 12.dp) }
        Column(verticalArrangement = Arrangement.Center) {
            Text(label, style = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp), maxLines = 1)
            if (avg != null) {
                Text(
                    stringResource(R.string.nav_average_value, avg),
                    style = TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    modifier = Modifier.testTag("navi_average_value"),
                )
            }
        }
    }
}

/** Small pill on the map while the position is carried along the route without GPS: "Tünel" / "GPS sinyali yok". */
@Composable
fun DeadReckoningPill(inTunnel: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .clip(shape)
            .background(GuidanceColors.panel)
            .border(1.dp, GuidanceColors.panelStroke, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("navi_tunnel"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(if (inTunnel) Icons.Outlined.Landscape else Icons.Outlined.GpsOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(
            stringResource(if (inTunnel) R.string.nav_tunnel else R.string.nav_no_gps),
            style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

/** Connection status of a running guidance, for [ConnectionPill]. */
enum class GuidanceConnection { OFFLINE, OFFLINE_REROUTE, REROUTE_PENDING }

/** What [ConnectionPill] shows for [s]; null = nothing (online, nothing pending, or arrived). Pure. */
fun guidanceConnection(s: NavSession): GuidanceConnection? = when {
    s.arrived -> null
    s.offline && s.reroutePending -> GuidanceConnection.OFFLINE_REROUTE
    s.offline -> GuidanceConnection.OFFLINE
    s.reroutePending -> GuidanceConnection.REROUTE_PENDING
    else -> null
}

/** Small pill on the map: "Çevrimdışı", "Çevrimdışı · yeni rota bekleniyor" or "Yeni rota bekleniyor". */
@Composable
fun ConnectionPill(status: GuidanceConnection, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .clip(shape)
            .background(GuidanceColors.panel)
            .border(1.dp, GuidanceColors.panelStroke, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("navi_offline"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(
            stringResource(
                when (status) {
                    GuidanceConnection.OFFLINE -> R.string.nav_offline
                    GuidanceConnection.OFFLINE_REROUTE -> R.string.nav_offline_reroute
                    GuidanceConnection.REROUTE_PENDING -> R.string.nav_reroute_pending
                },
            ),
            style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
