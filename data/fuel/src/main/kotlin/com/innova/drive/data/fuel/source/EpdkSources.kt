package com.innova.drive.data.fuel.source

import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.fetchText
import com.innova.drive.data.fuel.FuelBrands
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.text.Entities
import com.innova.drive.data.fuel.text.TurkishText
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** EPDK SOAP "genelSorgu" helper (documented on epdk.gov.tr → Web Servisler). */
internal object EpdkSoap {
    private val XML = "text/xml; charset=utf-8".toMediaType()
    private val RETURN = Regex("<return>(.*?)</return>", RegexOption.DOT_MATCHES_ALL)

    fun request(url: HttpUrl, sorguNo: Int, params: List<String>): Request {
        val p = params.joinToString("") { "<parametreler>${escape(it)}</parametreler>" }
        val body = """<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" """ +
            """xmlns:gen="http://genel.service.ws.epvys.g222.tubitak.gov.tr/"><soapenv:Header/><soapenv:Body>""" +
            "<gen:genelSorgu><sorguNo>$sorguNo</sorguNo>$p</gen:genelSorgu></soapenv:Body></soapenv:Envelope>"
        return Request.Builder().url(url).header("SOAPAction", "genelSorgu").post(body.toRequestBody(XML)).build()
    }

    /** Unescaped payload of `<return>`; throws when the envelope is not the expected SOAP response. */
    fun payload(envelope: String): String {
        val raw = RETURN.find(envelope)?.groupValues?.get(1)
            ?: if (envelope.contains("<return/>") || envelope.contains("genelSorguResponse")) "" else throw UnexpectedResponseException("not a genelSorgu response")
        val unwrapped = raw.trim().removePrefix("<![CDATA[").removeSuffix("]]>")
        return Entities.decode(unwrapped)
    }

    fun field(record: String, name: String): String? =
        Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(record)?.groupValues?.get(1)?.trim()

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

/**
 * EPDK "İllere Göre Akaryakıt Bayi Fiyatları" (SOAP sorguNo 72): per-brand dealer price per province, published
 * for the previous day. Labelled REGIONAL_AVERAGE. Stale rows of brands that stopped reporting are dropped.
 */
class EpdkPetrolSource(
    private val okHttp: OkHttpClient,
    private val endpoint: HttpUrl = "https://lisansws.epdk.gov.tr/services/bildirimPetrolAkaryakitFiyatlari.bildirimPetrolAkaryakitFiyatlariHttpSoap11Endpoint".toHttpUrl(),
) : FuelPriceSource {
    override val id = "epdk-petrol"
    override val displayName = "EPDK"
    override val brands = FuelBrands.EPDK_BRANDS
    override val fuelTypes = setOf(FuelType.GASOLINE, FuelType.DIESEL)
    override val kind = PriceKind.REGIONAL_AVERAGE

    override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
        val plate = region.epdkPlateParam ?: return emptyMap()
        val envelope = okHttp.fetchText(EpdkSoap.request(endpoint, 72, listOf(plate.toString())))
        return parse(envelope)
    }

    fun parse(envelope: String): Map<String, List<FuelPrice>> {
        val payload = EpdkSoap.payload(envelope)
        data class Row(val brand: String, val type: FuelType, val date: LocalDate, val price: java.math.BigDecimal)
        val rows = RECORD.findAll(payload).mapNotNull { m ->
            val r = m.groupValues[1]
            val type = when (EpdkSoap.field(r, "YakitTipi")) {
                "Kurşunsuz Benzin 95 Oktan" -> FuelType.GASOLINE
                "Motorin" -> FuelType.DIESEL
                else -> null
            } ?: return@mapNotNull null
            val brand = EpdkSoap.field(r, "FirmaMarkasi")?.let(FuelBrands::fromEpdkBrand) ?: return@mapNotNull null
            val date = EpdkSoap.field(r, "Tarih")?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            val price = TurkishText.parsePrice(EpdkSoap.field(r, "Fiyat")) ?: return@mapNotNull null
            Row(brand, type, date, price)
        }.toList()
        val newest = rows.maxOfOrNull { it.date } ?: return emptyMap()
        val minDate = newest.minusDays(MAX_LAG_DAYS)
        return rows.filter { !it.date.isBefore(minDate) }
            .groupBy { it.brand }
            .mapValues { (_, list) ->
                list.groupBy { it.type }.map { (type, same) ->
                    val latest = same.maxBy { it.date }
                    FuelPrice(type, latest.price, kind, latest.date.atStartOfDay(ISTANBUL_ZONE).toInstant(), displayName)
                }
            }
    }

    private companion object {
        val RECORD = Regex("<PetrolPiyasasiIllereGoreAkaryakitFiyatlari>(.*?)</PetrolPiyasasiIllereGoreAkaryakitFiyatlari>", RegexOption.DOT_MATCHES_ALL)
        const val MAX_LAG_DAYS = 3L
    }
}

/**
 * EPDK "LPG Piyasası İllere Göre LPG Fiyatları" (SOAP sorguNo 54, params date + plate): autogas price per LPG
 * licensee and province. Mapped to a station brand only where the licensee is that brand's own company.
 */
class EpdkLpgSource(
    private val okHttp: OkHttpClient,
    private val endpoint: HttpUrl = "https://lisansws.epdk.gov.tr/services/bildirimLPGTarife.bildirimLPGTarifeHttpSoap11Endpoint".toHttpUrl(),
) : FuelPriceSource {
    override val id = "epdk-lpg"
    override val displayName = "EPDK"
    override val brands = FuelBrands.LPG_LICENSEE_BRANDS
    override val fuelTypes = setOf(FuelType.LPG)
    override val kind = PriceKind.REGIONAL_AVERAGE

    override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
        val plate = region.epdkPlateParam ?: return emptyMap()
        val day = Instant.ofEpochMilli(nowMillis).atZone(ISTANBUL_ZONE).toLocalDate()
        val envelope = okHttp.fetchText(EpdkSoap.request(endpoint, 54, listOf(day.format(DATE), plate.toString())))
        return parse(envelope, day.atStartOfDay(ISTANBUL_ZONE).toInstant())
    }

    fun parse(envelope: String, effective: Instant): Map<String, List<FuelPrice>> {
        val payload = EpdkSoap.payload(envelope)
        val out = linkedMapOf<String, FuelPrice>()
        ROW.findAll(payload).forEach { m ->
            val r = m.groupValues[1]
            if (EpdkSoap.field(r, "c1") != "Otogaz") return@forEach
            val brand = EpdkSoap.field(r, "c2")?.let(FuelBrands::fromLpgLicensee) ?: return@forEach
            val price = TurkishText.parsePrice(EpdkSoap.field(r, "c3")) ?: return@forEach
            out.putIfAbsent(brand, FuelPrice(FuelType.LPG, price, kind, effective, displayName))
        }
        return out.mapValues { listOf(it.value) }
    }

    private companion object {
        val ROW = Regex("<Row>(.*?)</Row>", RegexOption.DOT_MATCHES_ALL)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    }
}
