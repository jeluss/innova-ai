package com.innova.drive.ui.car.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.innova.drive.core.common.NavigationIntents
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.GoogleMapsUrls
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.ui.car.R

/**
 * Traffic without any API key. "Ev" / "İş" hand the saved place to the navigation app (Google Maps shows live
 * traffic and the ETA). "Haritada trafik" opens Google Maps' own traffic layer and is offered only in the phone
 * preview: on the car screen a host may only start navigation intents (Car App Library), so that action would
 * open on the phone instead — not something to trigger while driving.
 */
@Composable
internal fun KeylessTrafficCard(
    favorites: List<FavoriteLocation>,
    center: GeoPoint?,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    val navigate = rememberNavigateAction()
    val context = LocalContext.current
    val toast = LocalCarToast.current
    val mapFailed = stringResource(R.string.car_traffic_map_failed)
    val onPhone = LocalDisplayTarget.current == DisplayTarget.PHONE
    val home = favorites.firstOrNull { it.kind == FavoriteKind.HOME }
    val work = favorites.firstOrNull { it.kind == FavoriteKind.WORK }
    val homeName = stringResource(R.string.car_traffic_home_target)
    val workName = stringResource(R.string.car_traffic_work_target)
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    InfoBlock(
        icon = InnovaIcons.Traffic,
        title = stringResource(R.string.car_traffic_keyless_title),
        modifier = modifier.testTag("traffic_keyless"),
    ) {
        BlockLine(stringResource(R.string.car_traffic_keyless_body))
        if (home == null && work == null) {
            BlockLine(stringResource(R.string.car_traffic_keyless_no_places), color = colors.textTertiary, maxLines = 3)
        } else {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                home?.let {
                    SecondaryButton(
                        stringResource(R.string.car_traffic_go_home),
                        { navigate(NavigationTarget(homeName, it.location, it.address)) },
                        modifier = Modifier.testTag("traffic_home"),
                        icon = InnovaIcons.Home,
                    )
                }
                work?.let {
                    SecondaryButton(
                        stringResource(R.string.car_traffic_go_work),
                        { navigate(NavigationTarget(workName, it.location, it.address)) },
                        modifier = Modifier.testTag("traffic_work"),
                        icon = InnovaIcons.Navigate,
                    )
                }
            }
        }
        if (onPhone) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            SecondaryButton(
                stringResource(R.string.car_traffic_show_map),
                { if (!openTrafficMap(context, center)) toast(mapFailed) },
                modifier = Modifier.testTag("traffic_map"),
                icon = InnovaIcons.Traffic,
            )
        }
        note?.let { BlockLine(it, color = colors.textTertiary) }
    }
}

/** Opens Google Maps' traffic layer (official Maps URL); falls back to any handler (browser). */
internal fun openTrafficMap(context: Context, center: GeoPoint?): Boolean {
    val uri = Uri.parse(GoogleMapsUrls.trafficMap(center))
    val candidates = listOf(
        Intent(Intent.ACTION_VIEW, uri).setPackage(NavigationIntents.GOOGLE_MAPS_PACKAGE),
        Intent(Intent.ACTION_VIEW, uri),
    )
    for (intent in candidates) {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            continue
        }
    }
    return false
}
