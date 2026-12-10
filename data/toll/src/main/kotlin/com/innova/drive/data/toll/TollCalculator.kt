package com.innova.drive.data.toll

import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollEstimateLine
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollTariff
import java.math.BigDecimal
import java.time.LocalTime

/**
 * Sums a user-built route. Bridge handling follows the publishers' rules encoded per fare:
 * - [TollTariff.includedCrossingIds]: the fare already contains that crossing (e.g. Bursa Kuzey → Osmangazi Köprüsü
 *   (İstanbul Yönü), Malkara → 1915 Çanakkale Köprüsü G-5, YSS Kuzey Çevre trips across the Bosphorus);
 * - [TollTariff.separateCrossingIds]: that crossing is paid at its own gate on this trip (Osmangazi Köprüsü
 *   (İzmir Yönü) → …).
 *
 * For each crossing c with E explicit items, I including fares and R requiring fares, the crossing is charged
 * `max(E − I, R)` times: an explicit crossing is absorbed by a fare that includes it, and a requiring fare adds it
 * when the user did not list it. Lines keep the user's order; added crossings appear right before their fare.
 */
internal object TollCalculator {

    fun estimate(
        items: List<TollRouteItem>,
        resolve: (TollRouteItem) -> TollTariff?,
        at: LocalTime?,
    ): TollEstimate {
        val resolved = items.map { it to resolve(it) }
        val unresolved = resolved.filter { it.second == null }.map { it.first }
        val tariffs = resolved.mapNotNull { (item, t) -> t?.let { item to it } }

        val explicit = HashMap<String, Int>()
        val included = HashMap<String, Int>()
        val required = HashMap<String, Int>()
        val crossingTariffs = HashMap<String, TollTariff>()
        tariffs.forEach { (item, t) ->
            when (item) {
                is TollRouteItem.Crossing -> {
                    explicit.merge(item.crossingId, 1, Int::plus)
                    crossingTariffs[item.crossingId] = t
                }
                is TollRouteItem.Motorway -> {
                    t.includedCrossingIds.forEach { included.merge(it, 1, Int::plus) }
                    t.separateCrossingIds.forEach { required.merge(it, 1, Int::plus) }
                }
            }
        }
        val ids = explicit.keys + required.keys
        val charged = ids.associateWith { c -> maxOf((explicit[c] ?: 0) - (included[c] ?: 0), required[c] ?: 0, 0) }
        val explicitLeft = charged.mapValues { (c, n) -> minOf(explicit[c] ?: 0, n) }.toMutableMap()
        val autoLeft = charged.mapValues { (c, n) -> n - minOf(explicit[c] ?: 0, n) }.toMutableMap()

        val lines = ArrayList<TollEstimateLine>()
        tariffs.forEach { (item, t) ->
            when (item) {
                is TollRouteItem.Crossing -> if ((explicitLeft[item.crossingId] ?: 0) > 0) {
                    explicitLeft[item.crossingId] = explicitLeft.getValue(item.crossingId) - 1
                    lines += TollEstimateLine(t, t.priceAt(at))
                }
                is TollRouteItem.Motorway -> {
                    t.separateCrossingIds.forEach { c ->
                        val crossing = crossingTariffs[c] ?: resolve(TollRouteItem.Crossing(c))
                        if (crossing != null && (autoLeft[c] ?: 0) > 0) {
                            autoLeft[c] = autoLeft.getValue(c) - 1
                            lines += TollEstimateLine(crossing, crossing.priceAt(at), addedForRoute = true)
                        }
                    }
                    lines += TollEstimateLine(t, t.priceAt(at))
                }
            }
        }
        return TollEstimate(
            lines = lines,
            totalTry = lines.fold(BigDecimal.ZERO.setScale(2)) { acc, l -> acc + l.priceTry },
            tariffDate = lines.mapNotNull { it.tariff.effectiveDate }.maxOrNull(),
            unresolved = unresolved,
        )
    }
}
