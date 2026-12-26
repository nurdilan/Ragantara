@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package id.ragantara.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.ragantara.*
import id.ragantara.R
import id.ragantara.track.*
import id.ragantara.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Memuat data dari server; reload dinaikkan untuk memuat ulang. null = sedang memuat. */
@Composable
private fun <T> load(key: Any, reload: Int, block: () -> T): Result<T>? {
    var result by remember(key) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(key, reload) { result = withContext(Dispatchers.IO) { runCatching(block) } }
    return result
}

/** Menjalankan satu aksi jaringan; gagal ditampilkan sebagai pesan. */
private class Action(val busy: Boolean, val failed: Boolean, val start: (() -> Unit, () -> Unit) -> Unit)

@Composable
private fun action(): Action {
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    return Action(busy, failed) { block, done ->
        if (!busy) {
            busy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching(block).isSuccess }
                busy = false
                failed = !ok
                if (ok) done()
            }
        }
    }
}

@Composable
private fun PersonRow(name: String, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        content()
    }

@Composable
fun FriendFeed(api: Api, onOpen: (Friend) -> Unit, onPeople: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    val feed = load(Unit, reload) { api.friendFeed() }
    Page {
        PrimaryButton(stringResource(R.string.find_friends), onPeople, Modifier.fillMaxWidth())
        val items = feed?.getOrNull()
        when {
            feed == null -> CircularProgressIndicator()
            items == null -> {
                Text(stringResource(R.string.offline))
                TextButton({ reload++ }) { Text(stringResource(R.string.retry)) }
            }
            items.isEmpty() -> Text(stringResource(R.string.friends_empty))
            else -> items.forEach { a ->
                Column(Modifier.fillMaxWidth().clickable { onOpen(a) }.padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(a.name, style = MaterialTheme.typography.labelMedium)
                    Text(a.title, style = MaterialTheme.typography.titleLarge)
                    Text(DateFormat.getDateTimeInstance().format(Date(a.startedAt)))
                    Text("${km(a.distanceM)} · ${clock(a.movingMs)}")
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun FriendDetail(api: Api, a: Friend, onBack: () -> Unit) {
    val act = action()
    var dialog by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var reported by rememberSaveable { mutableStateOf(false) }
    val route = remember(a.route) { decodeRoute(a.route) }
    Page {
        TextButton(onBack) { Text(stringResource(R.string.back)) }
        Text(a.name, style = MaterialTheme.typography.labelMedium)
        Text(a.title, style = MaterialTheme.typography.headlineMedium)
        if (a.description.isNotEmpty()) Text(a.description)
        if (route.size > 1) RouteMap(route, null, follow = false, Modifier.fillMaxWidth().height(280.dp)) {
            RouteShape(route)
        } else Text(stringResource(R.string.route_private))
        StatBlock(stringResource(R.string.distance), km(a.distanceM), large = true)
        StatBlock(stringResource(R.string.time), clock(a.movingMs))
        StatBlock(stringResource(R.string.pace), pace(a.movingMs, a.distanceM))
        SocialBlock(api, a.id, mine = false)
        if (act.failed) Text(stringResource(R.string.offline))
        if (reported) Text(stringResource(R.string.report_sent))
        Row {
            TextButton({ dialog = "report" }) { Text(stringResource(R.string.report)) }
            TextButton({ dialog = "block" }) {
                Text(stringResource(R.string.block), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (dialog == "block") AlertDialog(
        onDismissRequest = { dialog = "" },
        text = { Text(stringResource(R.string.block_ask, a.name)) },
        confirmButton = { TextButton({ dialog = ""; act.start({ api.block(a.userId) }, onBack) }) {
            Text(stringResource(R.string.block)) } },
        dismissButton = { TextButton({ dialog = "" }) { Text(stringResource(R.string.cancel)) } })
    if (dialog == "report") AlertDialog(
        onDismissRequest = { dialog = "" },
        text = { OutlinedTextField(reason, { reason = it.take(500) },
            label = { Text(stringResource(R.string.report_reason)) }) },
        confirmButton = { TextButton({
            dialog = ""
            act.start({ api.report(a.userId, a.id, reason.trim()) }) { reported = true; reason = "" }
        }, enabled = reason.trim().length >= 3) { Text(stringResource(R.string.send)) } },
        dismissButton = { TextButton({ dialog = "" }) { Text(stringResource(R.string.cancel)) } })
}

/** Kudos dan komentar. mine = aktivitas sendiri (tidak bisa memberi kudos, boleh hapus komentar siapa pun). */
@Composable
fun SocialBlock(api: Api, activity: String, mine: Boolean) {
    var reload by remember { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    val act = action()
    val data = load(activity, reload) { api.kudos(activity) to api.comments(activity) } ?: return
    val value = data.getOrNull()
    if (value == null) {
        TextButton({ reload++ }) { Text(stringResource(R.string.social_offline)) }
        return
    }
    val (kudos, comments) = value
    val given = api.userId in kudos
    if (mine) Text(stringResource(R.string.kudos_count, kudos.size))
    else FilterChip(given, { act.start({ api.setKudos(activity, !given) }) { reload++ } },
        { Text(stringResource(R.string.kudos_count, kudos.size)) })
    comments.forEach { c ->
        Column {
            Text(c.name, style = MaterialTheme.typography.labelMedium)
            Text(c.body)
            if (mine || c.userId == api.userId)
                TextButton({ act.start({ api.deleteComment(c.id) }) { reload++ } }) {
                    Text(stringResource(R.string.delete))
                }
        }
    }
    OutlinedTextField(draft, { draft = it.take(500) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.write_comment)) })
    if (act.failed) Text(stringResource(R.string.offline))
    OutlinedButton({ act.start({ api.addComment(activity, draft.trim()) }) { draft = ""; reload++ } },
        enabled = draft.isNotBlank() && !act.busy) { Text(stringResource(R.string.send)) }
}

@Composable
fun People(api: Api, onBack: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val act = action()
    val found = load(query, reload) { api.search(query) }
    val own = load(Unit, reload) { Triple(api.requests(), api.blocked(), api.isPrivate()) }?.getOrNull()
    fun change(block: () -> Unit) = act.start(block) { reload++ }
    Page {
        TextButton(onBack) { Text(stringResource(R.string.back)) }
        OutlinedTextField(draft, { draft = it.take(80) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.search_name)) }, singleLine = true)
        PrimaryButton(stringResource(R.string.search), { query = draft.trim(); reload++ },
            Modifier.fillMaxWidth(), enabled = draft.trim().length >= 2)
        if (act.failed || found?.isFailure == true) Text(stringResource(R.string.offline))
        val results = found?.getOrNull()
        if (query.isNotEmpty() && results != null && results.isEmpty()) Text(stringResource(R.string.no_result))
        results?.forEach { f ->
            PersonRow(f.person.name) {
                TextButton({ change { if (f.status == null) api.follow(f.person.id) else api.unfollow(f.person.id) } }) {
                    Text(stringResource(when (f.status) {
                        null -> R.string.follow
                        "pending" -> R.string.cancel_request
                        else -> R.string.unfollow
                    }))
                }
            }
        }
        if (own != null) {
            val (requests, blocked, locked) = own
            if (requests.isNotEmpty()) Text(stringResource(R.string.requests), style = MaterialTheme.typography.titleLarge)
            requests.forEach { p ->
                PersonRow(p.name) {
                    TextButton({ change { api.accept(p.id) } }) { Text(stringResource(R.string.accept)) }
                    TextButton({ change { api.reject(p.id) } }) { Text(stringResource(R.string.reject)) }
                }
            }
            PersonRow(stringResource(R.string.private_account)) {
                Switch(locked, { value -> change { api.setPrivate(value) } })
            }
            if (blocked.isNotEmpty()) Text(stringResource(R.string.blocked), style = MaterialTheme.typography.titleLarge)
            blocked.forEach { p ->
                PersonRow(p.name) { TextButton({ change { api.unblock(p.id) } }) { Text(stringResource(R.string.unblock)) } }
            }
        }
    }
}
