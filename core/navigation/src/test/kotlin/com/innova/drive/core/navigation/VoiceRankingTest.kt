package com.innova.drive.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceRankingTest {
    private fun v(name: String, locale: String = "tr-TR", q: Int = 300, lat: Int = 300, net: Boolean = false, missing: Boolean = false) =
        TtsVoice(name, locale, q, lat, net, missing)

    @Test fun highestQualityLocalTurkishWins_offline() {
        val voices = listOf(
            v("en-us-x-sfg-local", "en-US", q = 500),
            v("tr-tr-x-cfs-network", q = 500, net = true),
            v("tr-tr-x-mfm-local", q = 400, lat = 200),
            v("tr-tr-x-efu-local", q = 400, lat = 300),
            v("tr-tr-x-ama-local", q = 500, missing = true),
            v("tr-tr-language", q = 300),
        )
        assertEquals("tr-tr-x-mfm-local", VoiceRanking.best(voices, online = false)!!.name)
        // Online, the very-high-quality network voice is allowed.
        assertEquals("tr-tr-x-cfs-network", VoiceRanking.best(voices, online = true)!!.name)
    }

    @Test fun onTieLocalBeatsNetwork_andTurkeyBeatsOtherTurkish() {
        assertEquals("a-local", VoiceRanking.best(listOf(v("b-net", net = true), v("a-local")), online = true)!!.name)
        assertEquals("tr", VoiceRanking.best(listOf(v("cy", "tr-CY", q = 500), v("tr", "tr-TR", q = 300)), online = false)!!.name)
    }

    @Test fun noTurkishVoice_isNull() {
        assertNull(VoiceRanking.best(listOf(v("en", "en-US")), online = true))
    }
}
