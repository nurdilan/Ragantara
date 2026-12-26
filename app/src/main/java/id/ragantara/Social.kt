package id.ragantara

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.OffsetDateTime

data class Person(val id: String, val name: String)
data class Comment(val id: String, val userId: String, val name: String, val body: String)
data class Friend(
    val id: String, val userId: String, val name: String, val title: String, val description: String,
    val startedAt: Long, val movingMs: Long, val distanceM: Double, val route: String,
)
/** status: null = belum diikuti, "pending" = menunggu disetujui, "accepted" = diikuti */
data class Found(val person: Person, val status: String?)

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
private fun JSONObject.profileName() = optJSONObject("profiles")?.text("name").orEmpty().ifEmpty { "?" }
private const val MINIMAL = "return=minimal"

private fun Api.rows(path: String) = JSONArray(authed("GET", "/rest/v1/$path")).objects()
private fun Api.rpc(name: String, body: JSONObject = JSONObject()) = authed("POST", "/rest/v1/rpc/$name", body.toString())

private fun Api.following(): Map<String, String> =
    rows("follows?select=followee_id,status&follower_id=eq.$userId")
        .associate { it.getString("followee_id") to it.getString("status") }

/** Aktivitas orang yang diikuti. Aturan akses server yang menentukan mana yang boleh terlihat. */
fun Api.friendFeed(): List<Friend> {
    val ids = following().filterValues { it == "accepted" }.keys
    if (ids.isEmpty()) return emptyList()
    val select = "id,user_id,title,description,started_at,moving_s,distance_m,public_polyline," +
        "profiles!activities_user_id_fkey(name)"
    return rows("activities?select=$select&user_id=in.(${ids.joinToString(",")})&order=started_at.desc&limit=30").map {
        Friend(it.getString("id"), it.getString("user_id"), it.profileName(), it.getString("title"),
            it.text("description"), OffsetDateTime.parse(it.getString("started_at")).toInstant().toEpochMilli(),
            it.getLong("moving_s") * 1000, it.getDouble("distance_m"), it.text("public_polyline"))
    }
}

fun Api.search(query: String): List<Found> {
    val clean = query.filter { it.isLetterOrDigit() || it == ' ' }.trim()
    if (clean.length < 2) return emptyList()
    val mine = following()
    val pattern = URLEncoder.encode("*$clean*", "UTF-8")
    return rows("profiles?select=id,name&name=ilike.$pattern&id=neq.$userId&order=name&limit=20")
        .map { Found(Person(it.getString("id"), it.getString("name")), mine[it.getString("id")]) }
}

fun Api.follow(id: String) {
    val row = JSONObject().put("follower_id", userId).put("followee_id", id)
    authed("POST", "/rest/v1/follows?on_conflict=follower_id,followee_id", row.toString(),
        "resolution=ignore-duplicates,$MINIMAL")
}
fun Api.unfollow(id: String) { authed("DELETE", "/rest/v1/follows?follower_id=eq.$userId&followee_id=eq.$id") }

fun Api.requests(): List<Person> =
    rows("follows?select=follower_id,profiles!follows_follower_id_fkey(name)&followee_id=eq.$userId&status=eq.pending")
        .map { Person(it.getString("follower_id"), it.profileName()) }
fun Api.accept(id: String) { rpc("accept_follow", JSONObject().put("follower", id)) }
fun Api.reject(id: String) { authed("DELETE", "/rest/v1/follows?follower_id=eq.$id&followee_id=eq.$userId") }

fun Api.isPrivate(): Boolean =
    rows("profiles?select=is_private&id=eq.$userId").firstOrNull()?.getBoolean("is_private") ?: false
fun Api.setPrivate(value: Boolean) { rpc("set_private", JSONObject().put("value", value)) }

fun Api.kudos(activity: String): List<String> =
    rows("kudos?select=user_id&activity_id=eq.$activity").map { it.getString("user_id") }
fun Api.setKudos(activity: String, on: Boolean) {
    if (on) authed("POST", "/rest/v1/kudos?on_conflict=activity_id,user_id",
        JSONObject().put("activity_id", activity).put("user_id", userId).toString(),
        "resolution=ignore-duplicates,$MINIMAL")
    else authed("DELETE", "/rest/v1/kudos?activity_id=eq.$activity&user_id=eq.$userId")
}

fun Api.comments(activity: String): List<Comment> =
    rows("comments?select=id,user_id,body,profiles!comments_user_id_fkey(name)&activity_id=eq.$activity&order=created_at")
        .map { Comment(it.getString("id"), it.getString("user_id"), it.profileName(), it.getString("body")) }
fun Api.addComment(activity: String, body: String) {
    val row = JSONObject().put("activity_id", activity).put("user_id", userId).put("body", body)
    authed("POST", "/rest/v1/comments", row.toString(), MINIMAL)
}
fun Api.deleteComment(id: String) { authed("DELETE", "/rest/v1/comments?id=eq.$id") }

fun Api.block(id: String) {
    val row = JSONObject().put("blocker_id", userId).put("blocked_id", id)
    authed("POST", "/rest/v1/blocks?on_conflict=blocker_id,blocked_id", row.toString(),
        "resolution=ignore-duplicates,$MINIMAL")
}
fun Api.unblock(id: String) { authed("DELETE", "/rest/v1/blocks?blocker_id=eq.$userId&blocked_id=eq.$id") }
fun Api.blocked(): List<Person> =
    JSONArray(rpc("my_blocks")).objects().map { Person(it.getString("id"), it.getString("name")) }

fun Api.report(user: String, activity: String, reason: String) {
    val row = JSONObject().put("user_id", userId).put("target_user_id", user).put("activity_id", activity)
        .put("reason", reason)
    authed("POST", "/rest/v1/reports", row.toString(), MINIMAL)
}
