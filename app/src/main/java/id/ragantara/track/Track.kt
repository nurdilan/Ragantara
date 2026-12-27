package id.ragantara.track

import kotlin.math.*

data class Point(val t: Long, val lat: Double, val lng: Double, val seg: Int, val alt: Double = Double.NaN)

fun meters(a: Point, b: Point): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLng = Math.toRadians(b.lng - a.lng)
    val h = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).pow(2)
    return 2 * 6_371_000 * asin(min(1.0, sqrt(h)))
}

/** Tolak titik yang tidak akurat, diam di tempat, atau melompat tidak wajar. */
fun accept(last: Point?, p: Point, accuracyM: Float): Boolean {
    if (accuracyM > 30f) return false
    if (last == null || last.seg != p.seg) return true
    val d = meters(last, p)
    val s = (p.t - last.t) / 1000.0
    // gerak di bawah radius ketidakpastian GPS dianggap derau
    return s > 0 && d >= maxOf(3.0, accuracyM.toDouble()) && d / s <= 50.0
}

/** Jarak tidak dihitung melintasi jeda (segmen berbeda). */
fun distance(points: List<Point>): Double =
    points.zipWithNext().sumOf { (a, b) -> if (a.seg == b.seg) meters(a, b) else 0.0 }

fun spanMs(points: List<Point>): Long =
    points.groupBy { it.seg }.values.sumOf { it.last().t - it.first().t }

fun clock(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
}

fun km(m: Double): String = "%.2f km".format(m / 1000)

/** Menit per kilometer; "--" bila jarak terlalu pendek. */
fun pace(ms: Long, m: Double): String {
    if (m < 50) return "--"
    val s = (ms / m).roundToInt()
    return "%d:%02d /km".format(s / 60, s % 60)
}

fun encode(p: Point) = "${p.t},${p.lat},${p.lng},${p.seg}" + if (p.alt.isFinite()) ",${p.alt}" else ""

/** Baris rusak (mis. app mati saat menulis) dilewati. */
fun decode(line: String): Point? {
    val f = line.split(',')
    if (f.size !in 4..5) return null
    return Point(f[0].toLongOrNull() ?: return null, f[1].toDoubleOrNull() ?: return null,
        f[2].toDoubleOrNull() ?: return null, f[3].toIntOrNull() ?: return null,
        f.getOrNull(4)?.toDoubleOrNull() ?: Double.NaN)
}

/** Total naik dalam meter. Ketinggian GPS berisik, jadi naik-turun di bawah ambang diabaikan. */
fun elevationGain(points: List<Point>, threshold: Double = 8.0): Double =
    points.filter { it.alt.isFinite() }.groupBy { it.seg }.values.sumOf { segment ->
        var base = segment.first().alt
        var gain = 0.0
        for (p in segment) {
            if (p.alt - base >= threshold) { gain += p.alt - base; base = p.alt }
            else if (base - p.alt >= threshold) base = p.alt
        }
        gain
    }
