import android.content.Context
import android.os.SystemClock
import id.ragantara.*
import id.ragantara.track.*
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.random.Random

var failed = 0
fun case(id: String, body: () -> Unit) =
    runCatching(body).fold({ println("LOLOS $id") }, { failed++; println("GAGAL $id: ${it.message}") })
fun want(ok: Boolean, what: String) { if (!ok) error(what) }

const val M = 1.0 / 111_195 // derajat lintang per meter

/** Jarak yang tercatat untuk jejak dengan derau GPS. */
fun track(seconds: Int, speed: Double, noise: Double, accuracy: Float): Double {
    val r = Random(7); val out = mutableListOf<Point>()
    for (i in 0 until seconds / 2) {
        val p = Point(i * 2000L, (i * 2 * speed + r.nextDouble(-noise, noise)) * M, r.nextDouble(-noise, noise) * M, 0)
        if (accept(out.lastOrNull(), p, accuracy)) out += p
    }
    return distance(out)
}

fun main() {
    fun dir() = kotlin.io.path.createTempDirectory().toFile()

    case("F02-E1 diam 10 menit, derau 4 m: jarak < 100 m") {
        val d = track(600, 0.0, 4.0, 15f); want(d < 100, "tercatat ${d.toInt()} m") }
    case("F02-H1 jalan 10 menit 1,4 m/s: galat < 10%") {
        val d = track(600, 1.4, 1.0, 5f); want(d in 756.0..924.0, "tercatat ${d.toInt()} m, seharusnya 840") }

    case("F02-E2 jeda tidak menambah waktu dan jarak") {
        val c = Context(dir()); Recorder.restore(c); Recorder.start("run")
        Recorder.add(0, 0.0, 0.0, 5f); SystemClock.now += 60_000; Recorder.add(60_000, 100 * M, 0.0, 5f)
        Recorder.pause(); SystemClock.now += 500_000; Recorder.resume()
        Recorder.add(560_000, 900 * M, 0.0, 5f); SystemClock.now += 10_000; Recorder.add(570_000, 920 * M, 0.0, 5f)
        val s = Recorder.state.value
        want(s.movingMs() == 70_000L, "waktu ${s.movingMs()}")
        want(distance(s.points) in 119.0..121.0, "jarak ${distance(s.points)}")
        // F02-E3: app mati lalu dibuka lagi, baris terakhir terpotong
        java.io.File(c.filesDir, "current.csv").appendText("5800")
        val saved = s.points
        Recorder.state.value = Session(); Recorder.restore(c)
        want(Recorder.state.value.phase == Phase.PAUSED && Recorder.state.value.points == saved, "sesi tidak pulih")
        Recorder.clear()
    }

    case("F02-E4 simpan lokal: emoji, baris baru, terpisah per akun") {
        val c = Context(dir())
        val a = Activity(sport = "run", title = "Pagi 🏃 é", description = "a\nb,\"c\"", visibility = "only_me",
            startedAt = 1, movingMs = 2000, points = listOf(Point(1, 1.5, 2.5, 0)), elapsedMs = 9000)
        Store(c, "u1").save(a)
        want(Store(c, "u1").list() == listOf(a), "isi berubah")
        want(Store(c, "u2").list().isEmpty(), "akun lain bisa melihat")
    }

    var expired = false
    val seen = mutableListOf<String>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 8765), 0)
    server.createContext("/") { x ->
        val path = x.requestURI.toString(); seen += "${x.requestMethod} $path"
        x.requestBody.readBytes()
        val session = """{"access_token":"a","refresh_token":"r","user":{"id":"u1","email":"x@y.id","user_metadata":{"name":"Uji"}}}"""
        val (code, body) = when {
            "grant_type=password" in path -> 200 to session
            "grant_type=refresh_token" in path -> 400 to """{"error":"invalid_grant"}"""
            path.startsWith("/rest") && expired -> 401 to "{}"
            "follows?select=followee_id" in path -> 200 to """[{"followee_id":"u9","status":"accepted"},{"followee_id":"u8","status":"pending"}]"""
            "activities?select=" in path -> 200 to """[{"id":"a1","user_id":"u9","title":"Pagi","description":null,"started_at":"2026-12-25T05:46:15.511296+00:00","moving_s":60,"distance_m":250,"public_polyline":null,"profiles":{"name":"Budi"}}]"""
            "signup" in path -> 200 to """{"id":"u2"}"""
            else -> 201 to ""
        }
        val b = body.toByteArray()
        x.sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong())
        x.responseBody.use { it.write(b) }
    }
    server.start()
    val api = Api(Context(dir()))
    val act = Activity(sport = "run", title = "t", description = "", visibility = "followers",
        startedAt = 0, movingMs = 1000, points = emptyList())

    case("F01-H2 masuk lalu unggah aktivitas dan jalur") {
        api.signIn("x@y.id", "12345678"); want(api.userId == "u1" && api.name == "Uji", "sesi salah")
        seen.clear(); api.upload(act); want(seen.size == 5, "permintaan: $seen")
    }
    case("F01-E1 daftar yang butuh konfirmasi email tidak membuat sesi") {
        val fresh = Api(Context(dir())); want(!fresh.signUp("n", "n@y.id", "12345678") && fresh.userId == null, "ada sesi") }
    case("F03-H1 feed teman hanya meminta yang sudah diikuti") {
        seen.clear(); val f = api.friendFeed().single()
        want(f.name == "Budi" && f.route == "" && f.description == "" && f.movingMs == 60_000L, "hasil $f")
        want(seen.last().contains("user_id=in.(u9)&"), "permintaan: ${seen.last()}")
    }
    case("F03-E1 rute dari server terbaca (2 segmen)") {
        val p = decodeRoute("_p~iF~ps|U_ulLnnqC_mqNvxq`@ _p~iF~ps|U_ulLnnqC")
        want(p.size == 5 && p.map { it.seg } == listOf(0, 0, 0, 1, 1), "titik $p")
        want(p[2].lat == 43.252 && p[2].lng == -126.453, "koordinat ${p[2]}")
        want(decodeRoute("").isEmpty(), "kosong")
    }
    case("F02-E9 elevasi: derau diabaikan, tanjakan dihitung, format lama terbaca") {
        fun at(alts: List<Double>) = alts.mapIndexed { i, a -> Point(i.toLong(), 0.0, 0.0, 0, a) }
        want(elevationGain(at(List(100) { 50.0 + if (it % 2 == 0) 3.0 else -3.0 })) == 0.0, "derau terhitung")
        want(elevationGain(at((0..30).map { it.toDouble() })) in 22.0..30.0, "tanjakan 30 m")
        val p = Point(1, 2.0, 3.0, 0, 12.5); want(decode(encode(p)) == p, "bolak-balik")
        want(decode("1,2.0,3.0,0") == Point(1, 2.0, 3.0, 0), "format lama")
    }
    case("F01-N1 sesi kedaluwarsa: pengguna dikeluarkan supaya bisa masuk lagi") {
        expired = true
        want(runCatching { api.upload(act) }.isFailure, "harus gagal")
        want(api.userId == null, "masih dianggap masuk, unggah gagal selamanya")
    }
    server.stop(0)
    case("F08 rute publik: 200 m awal/akhir dan zona disembunyikan") {
        val line = (0..100).map { Point(it * 1000L, it * 20 * M, 0.0, 0) } // 2 km lurus
        val open = publicRoute(line, emptyList())
        want(open.first().lat > 200 * M && open.last().lat < 1800 * M, "ujung masih tampak")
        val cut = publicRoute(line, listOf(Zone("z", 1000 * M, 0.0, 100)))
        want(cut.map { it.seg }.distinct().size == 2 && cut.none { it.lat in 901 * M..1099 * M }, "zona bocor")
        want(publicRoute(line.take(15), emptyList()).isEmpty(), "rute pendek harus hilang")
        println("  titik tampil: ${open.size} tanpa zona, ${cut.size} dengan zona")
    }
    println("gagal: $failed")
}
