package id.ragantara

import android.content.Context
import id.ragantara.track.Zone
import id.ragantara.track.elevationGain
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

class ApiError(val status: Int, message: String) : IOException(message)

/** Supabase lewat REST. Semua fungsi memblokir: panggil dari Dispatchers.IO. */
class Api(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    val configured = BuildConfig.SUPABASE_KEY.isNotEmpty()
    val userId: String? get() = prefs.getString("user", null)
    val name: String get() = prefs.getString("name", "") ?: ""

    private fun send(method: String, path: String, body: String?, token: String?, prefer: String?): String {
        val c = URL(BuildConfig.SUPABASE_URL + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            c.setRequestProperty("Content-Type", "application/json")
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            prefer?.let { c.setRequestProperty("Prefer", it) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val ok = c.responseCode in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (!ok) throw ApiError(c.responseCode, text)
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun keep(json: JSONObject) {
        val user = json.getJSONObject("user")
        prefs.edit()
            .putString("access", json.getString("access_token"))
            .putString("refresh", json.getString("refresh_token"))
            .putString("user", user.getString("id"))
            .putString("name", user.optJSONObject("user_metadata")?.optString("name")?.ifEmpty { null }
                ?: user.optString("email").substringBefore('@'))
            .apply()
    }

    /** false berarti akun dibuat tetapi email harus dikonfirmasi dulu. */
    fun signUp(name: String, email: String, password: String): Boolean {
        val body = JSONObject().put("email", email).put("password", password)
            .put("data", JSONObject().put("name", name))
        val json = JSONObject(send("POST", "/auth/v1/signup", body.toString(), null, null))
        if (!json.has("access_token")) return false
        keep(json)
        return true
    }

    fun signIn(email: String, password: String) {
        val body = JSONObject().put("email", email).put("password", password)
        keep(JSONObject(send("POST", "/auth/v1/token?grant_type=password", body.toString(), null, null)))
    }

    fun signOut() { prefs.edit().clear().apply() }

    // kunci bersama: layar dan SyncWorker tidak boleh menukar refresh token bersamaan
    internal fun authed(method: String, path: String, body: String? = null, prefer: String? = null): String =
        synchronized(Api::class.java) { attempt(method, path, body, prefer) }

    private fun attempt(method: String, path: String, body: String?, prefer: String?): String {
        return try {
            send(method, path, body, prefs.getString("access", null), prefer)
        } catch (e: ApiError) {
            if (e.status != 401) throw e
            val refresh = JSONObject().put("refresh_token", prefs.getString("refresh", null))
            try {
                keep(JSONObject(send("POST", "/auth/v1/token?grant_type=refresh_token", refresh.toString(), null, null)))
            } catch (r: ApiError) {
                if (r.status in listOf(400, 401, 403)) signOut() // sesi habis: minta masuk lagi
                throw r
            }
            send(method, path, body, prefs.getString("access", null), prefer)
        }
    }

    /** Aman diulang: baris yang sudah ada diabaikan. */
    fun upload(a: Activity, owner: String = userId ?: throw ApiError(401, "keluar")) {
        val once = "resolution=ignore-duplicates,return=minimal"
        val row = JSONObject()
            .put("id", a.id).put("user_id", owner).put("sport", a.sport).put("title", a.title)
            .put("description", a.description).put("visibility", a.visibility)
            .put("started_at", Instant.ofEpochMilli(a.startedAt).toString())
            .put("timezone", java.util.TimeZone.getDefault().id)
            .put("moving_s", a.movingMs / 1000)
            .put("elapsed_s", maxOf(a.movingMs, a.elapsedMs) / 1000)
            .put("distance_m", a.distanceM.toInt())
            .put("elevation_gain_m", elevationGain(a.points).toInt())
        authed("POST", "/rest/v1/activities?on_conflict=id", row.toString(), once)
        val points = JSONArray()
        a.points.forEach {
            val point = JSONArray().put(it.t).put(it.lat).put(it.lng).put(it.seg)
            if (it.alt.isFinite()) point.put(it.alt)
            points.put(point)
        }
        val track = JSONObject().put("activity_id", a.id).put("user_id", owner).put("points", points)
        authed("POST", "/rest/v1/activity_tracks?on_conflict=activity_id", track.toString(), once)
        setVisibility(a.id, a.visibility) // baris lama bisa punya nilai sebelum diubah
        edit(a.id, a.title, a.description)
        publish(a.id)
    }

    fun edit(id: String, title: String, description: String) {
        val body = JSONObject().put("activity", id).put("new_title", title).put("new_description", description)
        authed("POST", "/rest/v1/rpc/update_activity", body.toString())
    }

    /** Minta email berisi kode pemulihan. */
    fun recover(email: String) {
        send("POST", "/auth/v1/recover", JSONObject().put("email", email).toString(), null, null)
    }

    fun resetPassword(email: String, code: String, password: String) {
        val body = JSONObject().put("type", "recovery").put("email", email).put("token", code)
        val session = JSONObject(send("POST", "/auth/v1/verify", body.toString(), null, null))
        send("PUT", "/auth/v1/user", JSONObject().put("password", password).toString(),
            session.getString("access_token"), null)
        keep(session)
    }

    fun changePassword(password: String) {
        authed("PUT", "/auth/v1/user", JSONObject().put("password", password).toString())
    }

    fun setVisibility(id: String, value: String) {
        val body = JSONObject().put("activity", id).put("value", value)
        authed("POST", "/rest/v1/rpc/set_visibility", body.toString())
    }

    /** Server memotong rute untuk dilihat orang lain. null = semua aktivitas. */
    fun publish(id: String?) {
        val body = JSONObject()
        if (id != null) body.put("activity_id", id)
        authed("POST", "/functions/v1/process-activity", body.toString())
    }

    fun zones(): List<Zone> {
        val rows = JSONArray(authed("GET", "/rest/v1/privacy_zones?select=id,lat,lng,radius_m&order=created_at"))
        return (0 until rows.length()).map { rows.getJSONObject(it) }
            .map { Zone(it.getString("id"), it.getDouble("lat"), it.getDouble("lng"), it.getInt("radius_m")) }
    }

    fun addZone(z: Zone) {
        val row = JSONObject().put("id", z.id).put("user_id", userId).put("lat", z.lat).put("lng", z.lng)
            .put("radius_m", z.radiusM)
        authed("POST", "/rest/v1/privacy_zones", row.toString(), "return=minimal")
    }

    fun deleteZone(id: String) { authed("DELETE", "/rest/v1/privacy_zones?id=eq.$id") }

    fun delete(id: String) { authed("DELETE", "/rest/v1/activities?id=eq.$id") }

    fun deleteAccount() {
        authed("POST", "/functions/v1/delete-account", "{}")
        signOut()
    }
}
