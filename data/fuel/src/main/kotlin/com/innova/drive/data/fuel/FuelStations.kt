package com.innova.drive.data.fuel

import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.overpass.OverpassElement
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.region.Provinces
import com.innova.drive.data.fuel.text.TurkishText

/** OSM `amenity=fuel` element → [FuelStation] (prices attached separately). */
object FuelStationMapper {
    fun toStation(e: OverpassElement, center: GeoPoint): FuelStation? {
        val point = e.point() ?: return null
        val brand = FuelBrands.fromOsmTags(e.tags)
        val display = brand?.let { FuelBrands.DISPLAY[it] }
        val name = (e.tags["name"] ?: e.tags["name:tr"] ?: e.tags["brand"] ?: display ?: e.tags["operator"] ?: "").trim()
        return FuelStation(
            id = "osm:${e.key}",
            name = name,
            brand = brand,
            brandDisplayName = display,
            location = point,
            distanceMeters = center.distanceTo(point),
            address = address(e.tags),
            openingHours = e.tags["opening_hours"]?.trim()?.ifEmpty { null },
            prices = emptyList(),
        )
    }

    fun address(tags: Map<String, String>): String? {
        val street = listOfNotNull(tags["addr:street"], tags["addr:housenumber"]).joinToString(" ").ifBlank { null }
        val area = tags["addr:district"] ?: tags["addr:suburb"] ?: tags["addr:city"]
        return listOfNotNull(street, area).joinToString(", ").ifBlank { null }
    }

    /** False only when OSM explicitly says the station does not sell [type] (`fuel:diesel=no`, `fuel:lpg=no`). */
    fun sells(tags: Map<String, String>, type: FuelType): Boolean = when (type) {
        FuelType.DIESEL -> tags["fuel:diesel"] != "no"
        FuelType.LPG -> tags["fuel:lpg"] != "no"
        FuelType.GASOLINE -> tags["fuel:octane_95"] != "no" || tags["fuel:octane_98"] == "yes" || tags["fuel:octane_97"] == "yes"
    }

    /**
     * True when the station's own address tags place it in a different province than [region]
     * (prices for the region must then not be attached). Missing tags → assumed same region.
     */
    fun outsideRegion(tags: Map<String, String>, region: FuelRegion): Boolean {
        tags["addr:province"]?.let { p ->
            val plate = Provinces.plateFor(TurkishText.fold(p))
            if (plate != null && plate != region.plateCode) return true
        }
        tags["addr:city"]?.let { c ->
            val plate = Provinces.plateFor(TurkishText.fold(c))
            if (plate != null && plate != region.plateCode) return true
        }
        return false
    }
}

/** Pure sorting rules for [FuelSort]. Stations without a price for the wanted fuel type always come last. */
object FuelSorter {
    fun sort(stations: List<FuelStation>, type: FuelType, sort: FuelSort, preferredBrands: Set<String>): List<FuelStation> {
        val byDistance = compareBy<FuelStation> { it.distanceMeters }.thenBy { it.id }
        return when (sort) {
            FuelSort.NEAREST -> stations.sortedWith(byDistance)
            FuelSort.PREFERRED_BRAND -> stations.sortedWith(
                compareBy<FuelStation> { if (it.brand != null && it.brand in preferredBrands) 0 else 1 }.then(byDistance),
            )
            FuelSort.CHEAPEST -> {
                val (priced, unpriced) = stations.partition { it.priceFor(type) != null }
                priced.sortedWith(compareBy<FuelStation> { it.priceFor(type)!!.pricePerLiter }.then(byDistance)) +
                    unpriced.sortedWith(byDistance)
            }
            FuelSort.BALANCED -> {
                val (priced, unpriced) = stations.partition { it.priceFor(type) != null }
                balanced(priced, type).sortedWith(compareBy<Pair<FuelStation, Double>> { it.second }.thenBy { it.first.distanceMeters })
                    .map { it.first } + unpriced.sortedWith(byDistance)
            }
        }
    }

    /** Score = 0.5 × normalized price + 0.5 × normalized distance (0 best, 1 worst) over the priced set. */
    internal fun balanced(priced: List<FuelStation>, type: FuelType): List<Pair<FuelStation, Double>> {
        if (priced.isEmpty()) return emptyList()
        val prices = priced.map { it.priceFor(type)!!.pricePerLiter.toDouble() }
        val dists = priced.map { it.distanceMeters }
        fun norm(v: Double, min: Double, max: Double) = if (max - min < 1e-9) 0.0 else (v - min) / (max - min)
        val pMin = prices.min(); val pMax = prices.max(); val dMin = dists.min(); val dMax = dists.max()
        return priced.mapIndexed { i, s -> s to (0.5 * norm(prices[i], pMin, pMax) + 0.5 * norm(dists[i], dMin, dMax)) }
    }
}
