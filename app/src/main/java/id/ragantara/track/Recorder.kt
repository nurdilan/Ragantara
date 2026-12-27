package id.ragantara.track

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class Phase { IDLE, RECORDING, PAUSED }

data class Session(
    val phase: Phase = Phase.IDLE,
    val sport: String = "run",
    val startedAt: Long = 0,
    val points: List<Point> = emptyList(),
    val movedMs: Long = 0,
    val resumedAt: Long = 0,
    val seg: Int = 0, // naik setiap kali dilanjutkan
) {
    fun movingMs(now: Long = SystemClock.elapsedRealtime()) =
        movedMs + if (phase == Phase.RECORDING) now - resumedAt else 0
}

/** Sumber tunggal sesi rekam. Titik ditulis ke disk supaya bisa dipulihkan. */
object Recorder {
    val state = MutableStateFlow(Session())
    private var file: File? = null

    fun restore(context: Context) {
        val f = File(context.filesDir, "current.csv")
        file = f
        if (state.value.phase != Phase.IDLE || !f.exists()) return
        val lines = f.readLines()
        val head = lines.firstOrNull()?.split(',') ?: return
        val points = lines.drop(1).mapNotNull(::decode)
        state.value = Session(Phase.PAUSED, head[0], head.getOrNull(1)?.toLongOrNull() ?: 0,
            points, spanMs(points))
    }

    fun start(sport: String) {
        val now = System.currentTimeMillis()
        file?.writeText("$sport,$now\n")
        state.value = Session(Phase.RECORDING, sport, now, resumedAt = SystemClock.elapsedRealtime())
    }

    fun pause() = state.update {
        if (it.phase != Phase.RECORDING) it else it.copy(phase = Phase.PAUSED, movedMs = it.movingMs())
    }

    fun resume() = state.update {
        if (it.phase != Phase.PAUSED) it
        else it.copy(phase = Phase.RECORDING, resumedAt = SystemClock.elapsedRealtime(),
            seg = (it.points.lastOrNull()?.seg ?: -1) + 1)
    }

    fun add(t: Long, lat: Double, lng: Double, accuracy: Float, alt: Double = Double.NaN) {
        val s = state.value
        if (s.phase != Phase.RECORDING) return
        val last = s.points.lastOrNull()
        val p = Point(t, lat, lng, s.seg, alt)
        if (!accept(last, p, accuracy)) return
        file?.appendText(encode(p) + "\n")
        state.update { it.copy(points = it.points + p) }
    }

    fun clear() {
        file?.delete()
        state.value = Session()
    }
}
