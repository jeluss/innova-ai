package com.innova.drive.ui.phone.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup

/** Licence attributions, in one place only (Ayarlar › Hakkında › Veri kaynakları). */
private val DataSources: List<Pair<Int, Int>> = listOf(
    R.string.phone_src_attr_osm to R.string.phone_src_attr_osm_licence,
    R.string.phone_src_attr_open_meteo to R.string.phone_src_attr_open_meteo_licence,
    R.string.phone_src_attr_afad to R.string.phone_src_attr_afad_licence,
    R.string.phone_src_attr_kandilli to R.string.phone_src_attr_kandilli_licence,
    R.string.phone_src_attr_izmir to R.string.phone_src_attr_izmir_licence,
    R.string.phone_src_attr_ankara to R.string.phone_src_attr_ankara_licence,
    R.string.phone_src_attr_radio_browser to R.string.phone_src_attr_radio_browser_licence,
    R.string.phone_src_attr_iptv_org to R.string.phone_src_attr_iptv_org_licence,
)

@Composable
fun DataSourcesScreen(onBack: () -> Unit) {
    PhoneScreen(title = stringResource(R.string.phone_about_data_sources), onBack = onBack) {
        item(key = "sources") {
            SettingsGroup(null) {
                DataSources.forEachIndexed { i, (name, licence) ->
                    if (i > 0) GroupDivider()
                    PhoneRow(stringResource(name), subtitle = stringResource(licence), modifier = Modifier.testTag("data_source_$i"))
                }
            }
        }
    }
}
