package com.innova.drive.data.speedlimit.camera

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteCameraKind
import com.innova.drive.data.speedlimit.MaxSpeedParser
import kotlinx.serialization.Serializable

@Serializable
data class CameraMember(val type: String, val ref: Long, val role: String = "")

/** Element of the camera tile query (`out qt` nodes with lat/lon, `out body qt` relations with members). */
@Serializable
data class CameraElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val tags: Map<String, String> = emptyMap(),
    val members: List<CameraMember> = emptyList(),
)

@Serializable
data class CameraTileResponse(val elements: List<CameraElement> = emptyList(), val remark: String? = null)

/** A single enforcement point (fixed or red-light camera). [facing] = OSM direction the camera faces, degrees. */
data class CameraPoint(
    val id: String,
    val point: GeoPoint,
    val kind: RouteCameraKind,
    val maxSpeedKmh: Int?,
    val facing: Float?,
)

/** A node of an average-speed section relation. */
data class SectionNode(val nodeId: Long, val point: GeoPoint, val facing: Float?)

/** `type=enforcement` + `enforcement=average_speed` relation with its node members by role. */
data class AverageSection(
    val relationId: Long,
    val maxSpeedKmh: Int?,
    val from: List<SectionNode>,
    val to: List<SectionNode>,
    val devices: List<SectionNode>,
) {
    val id: String get() = "osm:relation/$relationId"
}

/** Everything known about cameras in a set of tiles (merged; elements may repeat across tiles). */
data class CameraFeatures(val points: List<CameraPoint>, val sections: List<AverageSection>) {
    companion object {
        val EMPTY = CameraFeatures(emptyList(), emptyList())

        fun from(responses: List<CameraTileResponse>): CameraFeatures {
            val nodes = LinkedHashMap<Long, CameraElement>()
            val relations = LinkedHashMap<Long, CameraElement>()
            for (r in responses) for (e in r.elements) {
                when (e.type) {
                    "node" -> {
                        // The same node can come as a camera and as a relation member; keep the tagged copy.
                        val known = nodes[e.id]
                        if (known == null || known.tags.size < e.tags.size) nodes[e.id] = e
                    }
                    "relation" -> relations[e.id] = e
                }
            }

            val points = LinkedHashMap<String, CameraPoint>()
            val sections = mutableListOf<AverageSection>()
            val sectionNodeIds = HashSet<Long>()

            fun sectionNode(id: Long): SectionNode? {
                val n = nodes[id] ?: return null
                val p = n.point() ?: return null
                return SectionNode(id, p, facing(n.tags))
            }

            for (rel in relations.values) {
                if (rel.tags["type"] != "enforcement") continue
                val relMax = MaxSpeedParser.parseNumericKmh(rel.tags["maxspeed"])
                val nodeMembers = rel.members.filter { it.type == "node" }
                when (rel.tags["enforcement"]) {
                    "average_speed" -> {
                        nodeMembers.forEach { sectionNodeIds += it.ref }
                        fun role(r: String) = nodeMembers.filter { it.role == r }.mapNotNull { sectionNode(it.ref) }.distinctBy { it.nodeId }
                        val section = AverageSection(rel.id, relMax, role("from"), role("to"), role("device"))
                        if (section.from.isNotEmpty() || section.to.isNotEmpty() || section.devices.isNotEmpty()) sections += section
                    }
                    "maxspeed", "traffic_signals" -> {
                        val kind = if (rel.tags["enforcement"] == "traffic_signals") RouteCameraKind.RED_LIGHT else RouteCameraKind.FIXED
                        for (m in nodeMembers.filter { it.role == "device" }) {
                            val n = nodes[m.ref] ?: continue
                            val p = n.point() ?: continue
                            val max = if (kind == RouteCameraKind.FIXED) MaxSpeedParser.parseNumericKmh(n.tags["maxspeed"]) ?: relMax else null
                            points["osm:node/${n.id}"] = CameraPoint("osm:node/${n.id}", p, kind, max, facing(n.tags))
                        }
                    }
                }
            }

            for (n in nodes.values) {
                if (n.tags["highway"] != "speed_camera") continue
                val id = "osm:node/${n.id}"
                if (n.id in sectionNodeIds || id in points) continue
                val p = n.point() ?: continue
                points[id] = CameraPoint(id, p, RouteCameraKind.FIXED, MaxSpeedParser.parseNumericKmh(n.tags["maxspeed"]), facing(n.tags))
            }
            return CameraFeatures(points.values.toList(), sections)
        }

        private fun CameraElement.point(): GeoPoint? {
            val la = lat ?: return null
            val lo = lon ?: return null
            return runCatching { GeoPoint(la, lo) }.getOrNull()
        }

        private val CARDINAL = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
            .withIndex().associate { (i, s) -> s to i * 22.5f }

        /**
         * Direction the camera faces from `direction` / `camera:direction`: degrees (negative values normalised) or
         * a cardinal ("NE"). "forward"/"backward", ranges and lists ("90;270") → null (not interpretable without the way).
         */
        fun facing(tags: Map<String, String>): Float? {
            val raw = (tags["direction"] ?: tags["camera:direction"])?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            raw.toFloatOrNull()?.let { if (it.isFinite()) return ((it % 360f) + 360f) % 360f }
            return CARDINAL[raw.uppercase()]
        }
    }
}
