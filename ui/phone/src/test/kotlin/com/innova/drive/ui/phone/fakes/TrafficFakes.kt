package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TrafficSummary
import kotlinx.coroutines.flow.MutableStateFlow

class FakeFavorites(initial: List<FavoriteLocation> = emptyList()) : FavoriteLocationRepository {
    override val favorites = MutableStateFlow(initial)
    override suspend fun save(kind: FavoriteKind, location: GeoPoint, address: String?) {
        favorites.value = (favorites.value.filterNot { it.kind == kind } + FavoriteLocation(kind.ordinal.toLong(), kind, kind.name, location, address))
            .sortedBy { it.kind.ordinal }
    }
    override suspend fun remove(kind: FavoriteKind) {
        favorites.value = favorites.value.filterNot { it.kind == kind }
    }
}

/** Defaults to the real no-key contract: MissingApiKey without any request. */
class FakeTrafficRepository(
    var result: DataResult<TrafficSummary> = DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC)),
) : TrafficRepository {
    val centers = mutableListOf<GeoPoint>()
    override suspend fun summary(center: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<TrafficSummary> {
        centers += center
        return result
    }
}

object TrafficTestData {
    val home = GeoPoint(40.990912, 29.030345)
    val work = GeoPoint(41.076512, 29.012201)
    fun place(kind: FavoriteKind, point: GeoPoint, address: String? = null) = FavoriteLocation(kind.ordinal.toLong(), kind, kind.name, point, address)
}
