package com.innova.drive.media

import android.content.Context
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import com.innova.drive.core.model.RadioRepository

/**
 * "Favorilere ekle / çıkar" as a custom playback action (heart on the Android Auto playback view, or in its
 * overflow menu when space is short). Hosts without custom-action support simply don't show it; adding favourites
 * on the phone keeps working. It duplicates no standard action (next/previous stay the transport keys).
 */
object FavoriteAction {
    const val ACTION = "com.innova.drive.media.TOGGLE_FAVORITE"
    val command = SessionCommand(ACTION, Bundle.EMPTY)

    /** Buttons for the current item: the heart only for radio stations, nothing otherwise. */
    fun buttons(context: Context, isStation: Boolean, isFavorite: Boolean): List<CommandButton> {
        if (!isStation) return emptyList()
        val button = CommandButton.Builder(if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(context.getString(if (isFavorite) R.string.media_action_favorite_remove else R.string.media_action_favorite_add))
            .setSessionCommand(command)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        return listOf(button)
    }
}

/** Toggles the favourite state of the playing station. */
class FavoriteToggler(private val tree: MediaLibraryTree, private val radio: RadioRepository) {
    /** New favourite state, or null when [mediaId] is not a station we know. */
    suspend fun toggle(mediaId: String?): Boolean? {
        val station = tree.stationForFavorite(mediaId) ?: return null
        val favorite = !tree.isFavorite(station.id)
        radio.setFavorite(station, favorite)
        return favorite
    }
}
