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
import com.innova.drive.core.model.Signpost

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
            .background(if (over) Color(0xFFE5383B) else GuidanceColors.panel)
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

