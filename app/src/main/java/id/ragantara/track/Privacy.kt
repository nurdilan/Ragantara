package id.ragantara.track

/** Radius yang selalu disembunyikan di titik awal dan akhir. Samakan dengan supabase/functions/process-activity/trim.ts */
const val END_RADIUS_M = 200

data class Zone(val id: String, val lat: Double, val lng: Double, val radiusM: Int)

/** Jalur seperti yang boleh dilihat orang lain. Bagian yang dibuang memecah jalur jadi segmen terpisah. */
fun publicRoute(points: List<Point>, zones: List<Zone>): List<Point> {
    if (points.isEmpty()) return points
    val ends = listOf(points.first(), points.last()).map { Zone("", it.lat, it.lng, END_RADIUS_M) }
    val circles = ends + zones
    val kept = mutableListOf<Point>()
    var seg = 0
    var broken = false
    var lastSeg = points.first().seg
    for (p in points) {
        val hidden = circles.any { meters(p, Point(0, it.lat, it.lng, 0)) <= it.radiusM }
        if (hidden || p.seg != lastSeg) broken = true
        lastSeg = p.seg
        if (hidden) continue
        if (broken && kept.isNotEmpty()) seg++
        broken = false
        kept += p.copy(seg = seg)
    }
    val lonely = kept.groupBy { it.seg }.filterValues { it.size < 2 }.keys
    return kept.filterNot { it.seg in lonely }
}
