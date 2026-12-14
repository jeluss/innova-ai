package com.innova.drive.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.ui.graphics.vector.ImageVector

/** Small icon for a TomTom maneuver code (chips, lists); [ManeuverGlyph] draws the large junction sketch. */
fun maneuverIcon(m: String?): ImageVector = when {
    m == null -> Icons.Filled.Straight
    m.startsWith("arrive") || m.startsWith("waypoint") -> Icons.Filled.Flag
    m.startsWith("roundabout") || m == "exitRoundabout" -> Icons.Filled.RoundaboutRight
    else -> when (maneuverDirection(m)) {
        "right" -> Icons.Filled.TurnRight
        "sharpRight" -> Icons.Filled.TurnSharpRight
        "slightRight" -> Icons.Filled.TurnSlightRight
        "left" -> Icons.Filled.TurnLeft
        "sharpLeft" -> Icons.Filled.TurnSharpLeft
        "slightLeft" -> Icons.Filled.TurnSlightLeft
        "back" -> Icons.Filled.UTurnLeft
        else -> Icons.Filled.Straight
    }
}
