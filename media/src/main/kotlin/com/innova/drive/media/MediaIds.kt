package com.innova.drive.media

import com.innova.drive.core.model.RadioCategory

/**
 * Stable media ids of the browse tree (ARCHITECTURE §6). Ids are opaque strings for Android Auto;
 * they must survive process death because AA persists them (resumption, recents).
 *
 * Layout (Android Auto shows at most 4 browsable root children as tabs):
 * ```
 * innova:root
 * ├── radio:favorites               Favoriler (tab 1)
 * │    └── radio:station:<id>       playable
 * ├── radio                         Radyo (tab 2)
 * │   ├── radio:recents             Son dinlenenler
 * │   └── radio:category:<ENUM>     categories from RadioCategory
 * │        └── radio:station:<id>   playable
 * ├── history                       Son çalınanlar (tab 3; radio + local, kept by PlaybackHistoryStore)
 * ├── local                         Yerel müzik (tab 4)
 * │   └── local:folder:<treeUri>
 * │        └── local:item:<uri>     playable
 * └── more                          Diğer — only when a host allows fewer than 4 root children
 * info:<key>                        explanatory, neither browsable nor playable (empty states)
 * ```
 */
sealed interface MediaId {
    val raw: String

    data object Root : MediaId { override val raw = ROOT }
    data object Radio : MediaId { override val raw = RADIO }
    data object RadioFavorites : MediaId { override val raw = RADIO_FAVORITES }
    data object RadioRecents : MediaId { override val raw = RADIO_RECENTS }
    data class RadioCategoryNode(val category: RadioCategory) : MediaId {
        override val raw = RADIO_CATEGORY_PREFIX + category.name
    }
    data class Station(val stationId: String) : MediaId { override val raw = STATION_PREFIX + stationId }
    data object Local : MediaId { override val raw = LOCAL }
    data class LocalFolder(val folderUri: String) : MediaId { override val raw = LOCAL_FOLDER_PREFIX + folderUri }
    data class LocalItem(val uri: String) : MediaId { override val raw = LOCAL_ITEM_PREFIX + uri }
    data object History : MediaId { override val raw = HISTORY }
    /** Overflow node used when the host allows fewer root children than we have tabs. */
    data object More : MediaId { override val raw = MORE }
    /** Non-playable explanatory row (e.g. "Henüz favori yok"). */
    data class Info(val key: String) : MediaId { override val raw = INFO_PREFIX + key }

    val isPlayable: Boolean get() = this is Station || this is LocalItem

    companion object {
        const val ROOT = "innova:root"
        const val RADIO = "radio"
        const val RADIO_FAVORITES = "radio:favorites"
        const val RADIO_RECENTS = "radio:recents"
        const val RADIO_CATEGORY_PREFIX = "radio:category:"
        const val STATION_PREFIX = "radio:station:"
        const val LOCAL = "local"
        const val LOCAL_FOLDER_PREFIX = "local:folder:"
        const val LOCAL_ITEM_PREFIX = "local:item:"
        const val HISTORY = "history"
        const val MORE = "more"
        const val INFO_PREFIX = "info:"

        fun parse(raw: String?): MediaId? {
            if (raw.isNullOrEmpty()) return null
            return when {
                raw == ROOT -> Root
                raw == RADIO -> Radio
                raw == RADIO_FAVORITES -> RadioFavorites
                raw == RADIO_RECENTS -> RadioRecents
                raw == LOCAL -> Local
                raw == HISTORY -> History
                raw == MORE -> More
                raw.startsWith(INFO_PREFIX) -> raw.removePrefix(INFO_PREFIX).takeIf { it.isNotEmpty() }?.let(::Info)
                raw.startsWith(RADIO_CATEGORY_PREFIX) ->
                    RadioCategory.entries.firstOrNull { it.name == raw.removePrefix(RADIO_CATEGORY_PREFIX) }
                        ?.let(::RadioCategoryNode)
                raw.startsWith(STATION_PREFIX) -> raw.removePrefix(STATION_PREFIX).takeIf { it.isNotEmpty() }?.let(::Station)
                raw.startsWith(LOCAL_FOLDER_PREFIX) ->
                    raw.removePrefix(LOCAL_FOLDER_PREFIX).takeIf { it.isNotEmpty() }?.let(::LocalFolder)
                raw.startsWith(LOCAL_ITEM_PREFIX) -> raw.removePrefix(LOCAL_ITEM_PREFIX).takeIf { it.isNotEmpty() }?.let(::LocalItem)
                else -> null
            }
        }
    }
}
