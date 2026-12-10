package com.innova.drive.data.toll

import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.data.toll.TollTestSupport.fixture
import com.innova.drive.data.toll.TollTestSupport.json
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TollSourcesTest {

    private fun avrasyaDto(text: String = fixture("avrasya_priceHtml_tr.json")) = json.decodeFromString(AvrasyaClient.Dto.serializer(), text)

    @Test fun avrasyaRealResponse() {
        val bands = AvrasyaClient.parse(avrasyaDto())
        assertEquals(listOf(AvrasyaBand("05:00", "23:59", 33_000), AvrasyaBand("00:00", "04:59", 16_500)), bands)
    }

    @Test fun avrasyaWithoutCarColumnIsRejected() {
        val text = fixture("avrasya_priceHtml_tr.json").replace("Otomobil", "Kamyon")
        assertThrows(UnexpectedResponseException::class.java) { AvrasyaClient.parse(avrasyaDto(text)) }
    }

    @Test fun avrasyaWithoutPriceIsRejected() {
        val text = fixture("avrasya_priceHtml_tr.json").replace("330,00 TL", "—")
        assertThrows(UnexpectedResponseException::class.java) { AvrasyaClient.parse(avrasyaDto(text)) }
    }

    @Test fun avrasyaDirectionDependentPricesAreRejected() {
        val dto = avrasyaDto()
        val other = dto.europeToAsia!!.replace("330,00 TL", "350,00 TL")
        assertThrows(UnexpectedResponseException::class.java) {
            AvrasyaClient.parse(dto.copy(isTabForm = true, asiaToEurope = other))
        }
        // Same table in both directions is fine.
        assertEquals(2, AvrasyaClient.parse(dto.copy(isTabForm = true, asiaToEurope = dto.europeToAsia)).size)
    }

    @Test fun kgmIndexListsTheTwentyBundledDocuments() {
        val base = KgmTariffIndexClient.DEFAULT_URL.toHttpUrl()
        val urls = KgmTariffIndexClient.parse(fixture("kgm_ucretler_yeni.html"), base)
        assertEquals(20, urls.size)
        val bundled = (TollTestSupport.table.crossings.map { it.sourceUrl } + TollTestSupport.table.motorways.map { it.info.sourceUrl })
            .filter { it.endsWith(".pdf") }.toSet()
        assertEquals(bundled, urls.toSet())
    }

    @Test fun kgmIndexWithoutDocumentsIsRejected() {
        assertThrows(UnexpectedResponseException::class.java) {
            KgmTariffIndexClient.parse("<html><body>Bakım çalışması</body></html>", KgmTariffIndexClient.DEFAULT_URL.toHttpUrl())
        }
    }
}
