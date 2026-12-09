package com.innova.drive.data.tv.community

import android.content.Context
import com.innova.drive.data.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small persisted switch for the built-in "Türkiye ücretsiz kanallar" source (shown by default). */
interface TvSourceSettings {
    val communityEnabled: StateFlow<Boolean>
    fun setCommunityEnabled(enabled: Boolean)

    /** Localised playlist name ("Türkiye ücretsiz kanallar"). */
    fun communityName(): String
}

@Singleton
class SharedPrefsTvSourceSettings @Inject constructor(
    @ApplicationContext private val context: Context,
) : TvSourceSettings {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val enabled = MutableStateFlow(prefs.getBoolean(KEY_COMMUNITY, true))

    override val communityEnabled: StateFlow<Boolean> = enabled.asStateFlow()

    override fun setCommunityEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COMMUNITY, enabled).apply()
        this.enabled.value = enabled
    }

    override fun communityName(): String = context.getString(R.string.tv_builtin_tr_free_name)

    private companion object {
        const val PREFS = "innova_tv_sources"
        const val KEY_COMMUNITY = "community_tr_enabled"
    }
}
