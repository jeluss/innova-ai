package com.innova.drive.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.ui.graphics.vector.ImageVector

/** Icon for a TomTom maneuver code. */
fun maneuverIcon(m: String?): ImageVector = when (m?.lowercase()) {
    null -> Icons.Filled.Straight
    "turnleft", "sharpleft", "keepleft", "exitleft", "rampleft" -> Icons.Filled.TurnLeft
    "turnright", "sharpright", "keepright", "exitright", "rampright" -> Icons.Filled.TurnRight
    "bearleft", "slightleft" -> Icons.Filled.TurnSlightLeft
    "bearright", "slightright" -> Icons.Filled.TurnSlightRight
    "uturnleft", "uturnright", "makeuturn", "uturn" -> Icons.Filled.UTurnLeft
    "arrive", "arriveleft", "arriveright", "waypointreached" -> Icons.Filled.Flag
    else -> if (m.startsWith("roundabout")) Icons.Filled.RoundaboutRight else Icons.Filled.Straight
}
