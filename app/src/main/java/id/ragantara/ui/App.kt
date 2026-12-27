@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package id.ragantara.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.ragantara.SyncWorker
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import android.content.Context
import id.ragantara.Api
import id.ragantara.ApiError
import id.ragantara.Friend
import id.ragantara.track.Phase
import id.ragantara.track.Recorder
import id.ragantara.track.Zone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.ragantara.R
import id.ragantara.Store
import id.ragantara.ui.theme.PrimaryButton

@Composable
fun App(context: Context, api: Api) {
    var user by remember { mutableStateOf(if (api.configured) api.userId else "local") }
    val owner = user ?: "none"
    val store = remember(owner) { Store(context, owner) }
    var name by remember(owner) { mutableStateOf(if (api.configured) api.name.takeIf { user != null } else store.name) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var friends by rememberSaveable { mutableStateOf(false) }
    var people by rememberSaveable { mutableStateOf(false) }
    var friend by remember(owner) { mutableStateOf<Friend?>(null) }
    var zones by remember(owner) { mutableStateOf(store.zones) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val activities = remember(owner, version) { store.list() }
    val pending = if (api.configured) activities.count { !store.synced(it.id) } else 0

    // jalankan panggilan jaringan; kegagalan ditampilkan, data lokal tetap aman
    fun network(failed: Int, block: () -> Unit, done: () -> Unit) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching(block).isSuccess }
            error = if (ok) null else failed
            if (api.configured && api.userId == null) user = null
            if (ok) done()
        }
    }
    fun sync() {
        if (!api.configured || user == null) return
        network(R.string.not_sent, {
            store.list().filter { !store.synced(it.id) }.forEach { api.upload(it); store.markSynced(it.id) }
        }) { version++ }
    }
    fun loadZones() {
        if (!api.configured || user == null) return
        var fresh = emptyList<Zone>()
        network(R.string.privacy_failed, { fresh = api.zones(); api.publish(null) }) { zones = fresh; store.zones = fresh }
    }
    LaunchedEffect(owner) { sync(); loadZones() }
    // muat ulang saat kembali ke app: SyncWorker mungkin sudah mengirim
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) version++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val tabs = listOf(
        R.string.home to Icons.Filled.Home, R.string.maps to Icons.Filled.Place,
        R.string.record to Icons.Filled.PlayArrow, R.string.groups to Icons.Filled.Face,
        R.string.you to Icons.Filled.Person)

    Scaffold(bottomBar = {
        if (name != null) NavigationBar {
            tabs.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i; openId = null; privacy = false; friend = null; people = false },
                    icon = { Icon(icon, null) }, label = { Text(stringResource(label)) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (name != null) {
                error?.let { Text(stringResource(it), Modifier.padding(horizontal = 24.dp)) }
                if (pending > 0) TextButton(::sync, Modifier.padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.send_now, pending))
                }
            }
            val open = activities.find { it.id == openId }
            when {
                name == null && api.configured -> SignIn(api) { user = api.userId }
                name == null -> LocalSignUp { store.name = it; name = it }
                open != null -> {
                    BackHandler { openId = null }
                    Detail(open, zones, onBack = { openId = null }, onVisibility = { value ->
                        network(R.string.privacy_failed, {
                            if (api.configured && store.synced(open.id)) api.setVisibility(open.id, value)
                        }) { store.save(open.copy(visibility = value)); version++ }
                    }, social = {
                        if (api.configured && store.synced(open.id)) SocialBlock(api, open.id, mine = true)
                    }, onEdit = { title, description ->
                        network(R.string.edit_failed, {
                            if (api.configured && store.synced(open.id)) api.edit(open.id, title, description)
                        }) { store.save(open.copy(title = title, description = description)); version++ }
                    }) {
                        network(R.string.delete_failed, { if (api.configured) api.delete(open.id) }) {
                            store.delete(open.id); openId = null; version++
                        }
                    }
                }
                tab == 0 && api.configured && friend != null -> {
                    BackHandler { friend = null }
                    FriendDetail(api, friend!!) { friend = null }
                }
                tab == 0 && api.configured && people -> {
                    BackHandler { people = false }
                    People(api) { people = false }
                }
                tab == 0 -> Column {
                    if (api.configured) Row(Modifier.padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!friends, { friends = false }, { Text(stringResource(R.string.mine)) })
                        FilterChip(friends, { friends = true }, { Text(stringResource(R.string.friends)) })
                    }
                    if (api.configured && friends) FriendFeed(api, onOpen = { friend = it }) { people = true }
                    else Feed(activities, onRecord = { tab = 2 }) { openId = it }
                }
                tab == 2 -> Record(store.defaultVisibility) { a -> store.save(a); version++; openId = a.id; tab = 0; if (api.configured) SyncWorker.enqueue(context) }
                tab == 4 && privacy -> {
                    BackHandler { privacy = false }
                    Privacy(zones, store.defaultVisibility, onBack = { privacy = false },
                        onDefault = { store.defaultVisibility = it },
                        onAdd = { zone ->
                            network(R.string.privacy_failed, {
                                if (api.configured) { api.addZone(zone); api.publish(null) }
                            }) { zones = zones + zone; store.zones = zones }
                        },
                        onRemove = { zone ->
                            network(R.string.privacy_failed, {
                                if (api.configured) { api.deleteZone(zone.id); api.publish(null) }
                            }) { zones = zones - zone; store.zones = zones }
                        })
                }
                tab == 4 -> You(name!!, activities, onOpen = { openId = it },
                    onPassword = if (api.configured) ({ value ->
                        network(R.string.password_failed, { api.changePassword(value) }) {}
                    }) else null,
                    onPrivacy = { privacy = true },
                    onSignOut = if (api.configured) ({
                        // rekaman yang belum disimpan tidak boleh terbawa ke akun lain
                        if (Recorder.state.value.phase != Phase.IDLE) error = R.string.finish_first
                        else { api.signOut(); user = null; tab = 0 }
                    }) else null,
                    onDeleteAccount = {
                        network(R.string.delete_failed, { api.deleteAccount() }) { store.wipe(); user = null; tab = 0 }
                    })
                else -> Box(Modifier.padding(32.dp)) { Text(stringResource(R.string.soon)) }
            }
        }
    }
}

@Composable
private fun LocalSignUp(onDone: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("RAGANTARA", style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.local_account))
        OutlinedTextField(value, { value = it.take(80) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.name)) }, singleLine = true)
        PrimaryButton(stringResource(R.string.start), { onDone(value.trim()) },
            Modifier.fillMaxWidth(), enabled = value.isNotBlank())
    }
}

@Composable
private fun SignIn(api: Api, onSignedIn: () -> Unit) {
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var forgot by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val valid = email.contains('@') && password.length >= 8 && (!register || name.isNotBlank())

    fun submit() {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (register) api.signUp(name.trim(), email.trim(), password)
                    else { api.signIn(email.trim(), password); true }
                }
            }
            busy = false
            result.onSuccess { signedIn ->
                if (signedIn) onSignedIn() else { message = R.string.check_email; register = false }
            }.onFailure { message = if (it is ApiError) R.string.auth_failed else R.string.offline }
        }
    }

    if (forgot) {
        Forgot(api, email, onBack = { forgot = false }, onDone = onSignedIn)
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("RAGANTARA", style = MaterialTheme.typography.headlineMedium)
        if (register) OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.name)) }, singleLine = true)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(),
            label = { Text("Email") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.password)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation())
        message?.let { Text(stringResource(it)) }
        PrimaryButton(stringResource(if (register) R.string.sign_up else R.string.sign_in), ::submit,
            Modifier.fillMaxWidth(), enabled = valid, loading = busy)
        if (!register) TextButton({ forgot = true }) { Text(stringResource(R.string.forgot)) }
        TextButton({ register = !register; message = null }) {
            Text(stringResource(if (register) R.string.have_account else R.string.no_account))
        }
    }
}

@Composable
private fun Forgot(api: Api, initial: String, onBack: () -> Unit, onDone: () -> Unit) {
    var email by rememberSaveable { mutableStateOf(initial) }
    var code by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun run(block: () -> Unit, done: () -> Unit) {
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching(block).isSuccess }
            busy = false
            failed = !ok
            if (ok) done()
        }
    }

    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.forgot), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        if (sent) {
            Text(stringResource(R.string.code_sent))
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(10) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.code)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.new_password)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            PrimaryButton(stringResource(R.string.save), { run({ api.resetPassword(email.trim(), code, password) }, onDone) },
                Modifier.fillMaxWidth(), enabled = code.length >= 6 && password.length >= 8, loading = busy)
        }
        if (failed) Text(stringResource(R.string.reset_failed))
        TextButton({ run({ api.recover(email.trim()) }) { sent = true } }, enabled = email.contains('@') && !busy) {
            Text(stringResource(R.string.send_code))
        }
        TextButton(onBack) { Text(stringResource(R.string.back)) }
    }
}
