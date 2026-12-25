package id.ragantara

import android.content.Context
import id.ragantara.track.*
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Activity(
    val id: String = UUID.randomUUID().toString(),
    val sport: String,
    val title: String,
    val description: String,
    val visibility: String,
    val startedAt: Long,
    val movingMs: Long,
    val points: List<Point>,
    val elapsedMs: Long = movingMs,
) {
    val distanceM get() = distance(points)
}

/** Penyimpanan lokal sementara. Nanti diganti Room + Supabase dengan fungsi yang sama. */
class Store(private val context: Context, owner: String) {
    private val dir = File(context.filesDir, "activities/$owner").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    var name: String?
        get() = prefs.getString("name", null)
        set(v) { prefs.edit().putString("name", v).apply() }

    var defaultVisibility: String
        get() = prefs.getString("visibility", "followers")!!
        set(v) { prefs.edit().putString("visibility", v).apply() }

    private val zoneFile = File(context.filesDir, "zones-$owner.csv")

    var zones: List<Zone>
        get() = if (!zoneFile.exists()) emptyList() else zoneFile.readLines().mapNotNull {
            val f = it.split(',')
            if (f.size != 4) null else Zone(f[0], f[1].toDouble(), f[2].toDouble(), f[3].toInt())
        }
        set(v) { zoneFile.writeText(v.joinToString("\n") { "${it.id},${it.lat},${it.lng},${it.radiusM}" }) }

    fun save(a: Activity) {
        val json = JSONObject()
            .put("id", a.id).put("sport", a.sport).put("title", a.title)
            .put("description", a.description).put("visibility", a.visibility)
            .put("startedAt", a.startedAt).put("movingMs", a.movingMs).put("elapsedMs", a.elapsedMs)
            .put("points", a.points.joinToString("\n", transform = ::encode))
        val tmp = File(dir, "${a.id}.tmp")
        tmp.writeText(json.toString())
        check(tmp.renameTo(File(dir, "${a.id}.json")))
    }

    fun list(): List<Activity> = (dir.listFiles { f -> f.extension == "json" } ?: emptyArray())
        .mapNotNull { f ->
            runCatching {
                val j = JSONObject(f.readText())
                Activity(j.getString("id"), j.getString("sport"), j.getString("title"),
                    j.getString("description"), j.getString("visibility"), j.getLong("startedAt"),
                    j.getLong("movingMs"), j.getString("points").lines().mapNotNull(::decode),
                    j.optLong("elapsedMs", j.getLong("movingMs")))
            }.getOrNull()
        }.sortedByDescending { it.startedAt }

    fun delete(id: String) {
        File(dir, "$id.json").delete()
        File(dir, "$id.synced").delete()
    }

    fun synced(id: String) = File(dir, "$id.synced").exists()
    fun markSynced(id: String) { File(dir, "$id.synced").createNewFile() }
    fun wipe() { dir.deleteRecursively(); zoneFile.delete() }
}
