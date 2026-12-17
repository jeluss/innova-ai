package com.innova.drive.ui.phone.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.TollRepository
import com.innova.drive.core.model.TollTariffInfo
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.formatNumericDate
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.toUiState
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    R.string.phone_src_attr_kgm to R.string.phone_src_attr_kgm_licence,
    R.string.phone_src_attr_avrasya to R.string.phone_src_attr_avrasya_licence,
)

/** One published tariff document; crossings/motorways sharing a PDF are one row. */
data class TollSourceDoc(val titles: List<String>, val url: String, val host: String, val effectiveDate: LocalDate?)

/** Groups [TollTariffInfo.sources] by document URL, in the order the repository lists them. */
fun tollSourceDocs(info: TollTariffInfo): List<TollSourceDoc> =
    info.sources.groupBy { it.url }.map { (url, sources) ->
        TollSourceDoc(
            titles = sources.map { it.title }.distinct(),
            url = url,
            host = runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url,
            effectiveDate = sources.mapNotNull { it.effectiveDate }.maxOrNull(),
        )
    }

@HiltViewModel
class DataSourcesViewModel @Inject constructor(private val toll: TollRepository) : ViewModel() {
    private val _toll = MutableStateFlow<UiState<TollTariffInfo>>(UiState.Loading)
    val tollInfo: StateFlow<UiState<TollTariffInfo>> = _toll.asStateFlow()

    init {
        viewModelScope.launch { _toll.value = safeCall { toll.tariffInfo() }.toUiState() }
    }
}

@Composable
fun DataSourcesRoute(onBack: () -> Unit, viewModel: DataSourcesViewModel = hiltViewModel()) {
    val toll by viewModel.tollInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    DataSourcesScreen(onBack = onBack, toll = toll, onOpenUrl = { PhoneIntents.openUrl(context, it) })
}

@Composable
fun DataSourcesScreen(
    onBack: () -> Unit,
    /** Toll tariff documents (KGM PDFs, Avrasya Tüneli operator page); null hides the group. */
    toll: UiState<TollTariffInfo>? = null,
    onOpenUrl: (String) -> Boolean = { false },
) {
    PhoneScreen(title = stringResource(R.string.phone_about_data_sources), onBack = onBack) {
        item(key = "sources") {
            SettingsGroup(null) {
                DataSources.forEachIndexed { i, (name, licence) ->
                    if (i > 0) GroupDivider(0.dp)
                    PhoneRow(stringResource(name), subtitle = stringResource(licence), modifier = Modifier.testTag("data_source_$i"))
                }
            }
        }
        val info = (toll as? UiState.Ready)?.data
        if (info != null && info.sources.isNotEmpty()) {
            item(key = "toll_sources") {
                SettingsGroup(stringResource(R.string.phone_src_toll_group)) {
                    tollSourceDocs(info).forEachIndexed { i, doc ->
                        if (i > 0) GroupDivider(0.dp)
                        PhoneRow(
                            doc.titles.joinToString(", "),
                            subtitle = doc.effectiveDate?.let { stringResource(R.string.phone_src_toll_doc, formatNumericDate(it), doc.host) } ?: doc.host,
                            trailing = { Icon(InnovaIcons.OpenExternal, null, tint = InnovaTheme.colors.textTertiary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall)) },
                            onClick = { onOpenUrl(doc.url) },
                            modifier = Modifier.testTag("toll_source_$i"),
                        )
                    }
                    GroupDivider(0.dp)
                    SettingsRow(
                        stringResource(R.string.phone_src_toll_retrieved_label),
                        value = formatNumericDate(info.retrievedOn),
                        modifier = Modifier.testTag("toll_retrieved"),
                    )
                }
            }
        }
    }
}
