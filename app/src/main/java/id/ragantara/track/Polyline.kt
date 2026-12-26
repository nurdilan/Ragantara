package id.ragantara.track

/** Kebalikan encode() di supabase/functions/process-activity/trim.ts. Segmen dipisah spasi. */
fun decodeRoute(line: String): List<Point> = line.split(' ').filter { it.isNotEmpty() }.flatMapIndexed { seg, part ->
    var i = 0
    var lat = 0
    var lng = 0
    fun next(): Int {
        var shift = 0
        var result = 0
        do {
            val b = part[i++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
        } while (b >= 0x20 && i < part.length)
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }
    val out = mutableListOf<Point>()
    while (i < part.length) {
        lat += next()
        if (i >= part.length) break
        lng += next()
        out += Point(0, lat / 1e5, lng / 1e5, seg)
    }
    out
}
