package com.voidscape.displaycast.controller

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.net.URL

data class Conn(val state: State? = null, val error: String? = null)

data class Instance(val url: String, val name: String, val saved: Saved?, val conn: Conn?) {
    val state get() = conn?.state
}

/** Finds instances, keeps a live event stream to each, and holds what the app stores. */
class Hub(app: Application) : AndroidViewModel(app) {
    private val file = File(app.filesDir, "store.json")
    val store = MutableStateFlow(runCatching { json.decodeFromString<Store>(file.readText()) }.getOrElse { Store() })
    private val found = MutableStateFlow(mapOf<String, Pair<String, Long>>()) // url -> (name, last seen)
    val conns = MutableStateFlow(mapOf<String, Conn>())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    private val streams = mutableMapOf<String, Job>()
    private val thumbs = mutableMapOf<String, Pair<Long, ImageBitmap>>()
    private val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(5000) } }

    /** Saved instances and those seen in the last 15 s, favorites first. */
    val instances = combine(store, found, conns, clock) { s, f, c, now ->
        (s.instances.map { it.url } + f.filterValues { now - it.second < 15_000 }.keys).distinct().map { u ->
            val sv = s.instances.find { it.url == u }
            Instance(u, c[u]?.state?.name?.ifEmpty { null } ?: sv?.name ?: f[u]?.first ?: u, sv, c[u])
        }.sortedWith(compareBy({ it.saved?.favorite != true }, { it.name.lowercase() }))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun update(f: (Store) -> Store) {
        store.update(f)
        runCatching { file.writeText(json.encodeToString(store.value)) }
    }
    fun prefs(f: (Prefs) -> Prefs) = update { it.copy(prefs = f(it.prefs)) }
    fun pw(url: String) = store.value.instances.find { it.url == url }?.password
    fun name(url: String) = instances.value.find { it.url == url }?.name ?: url

    private fun seen(url: String, name: String) = found.update { it + (url to (name to System.currentTimeMillis())) }

    /** Discovery and the event streams; runs while the app is in the foreground. */
    suspend fun run() = coroutineScope {
        launch { beacons(getApplication()).collect { (u, n) -> seen(u, n) } }
        launch { while (true) { scan(getApplication()).forEach { (u, n) -> seen(u, n) }; delay(30_000) } }
        try {
            while (true) {
                val want = instances.value.map { it.url }.toSet()
                streams.keys.filter { it !in want }.forEach { streams.remove(it)?.cancel() }
                want.filter { it !in streams }.forEach { u -> streams[u] = launch { watch(u) } }
                delay(2000)
            }
        } finally {
            streams.values.forEach { it.cancel() }
            streams.clear()
        }
    }

    private suspend fun watch(u: String) = events(u) { pw(u) }.collect { r ->
        r.onSuccess { st ->
            conns.update { it + (u to Conn(st)) }
            seen(u, st.name)
            st.peers.forEach { seen(it.url, it.name) } // reaches instances multicast can't (other subnets)
            if (store.value.instances.any { it.url == u && it.name != st.name }) save(u) { it.copy(name = st.name) }
        }.onFailure { e ->
            conns.update { it + (u to Conn(null, e.message ?: "Unreachable")) }
            if (e is ApiError && e.message == "Wrong password") seen(u, found.value[u]?.first ?: u) // reachable: keep it listed to unlock
        }
    }

    /** Drops the stream so it reconnects with the current password. */
    fun reconnect(url: String) { streams.remove(url)?.cancel() }

    fun save(url: String, f: (Saved) -> Saved) = update { s ->
        val cur = s.instances.find { it.url == url } ?: Saved(url, name(url))
        s.copy(instances = s.instances.filter { it.url != url } + f(cur))
    }
    fun forget(url: String) { update { s -> s.copy(instances = s.instances.filter { it.url != url }) }; reconnect(url) }

    /** Adds an instance by address (`192.168.1.20`, or `host:port` if not on 8080); returns an error, or null. */
    suspend fun add(address: String, password: String): String? {
        var a = address.trim()
        if (!a.contains("://")) a = "http://" + if (Regex(":\\d+$").containsMatchIn(a)) a else "$a:8080"
        val url = runCatching { URL(a).let { "${it.protocol}://${it.host}:${if (it.port < 0) it.defaultPort else it.port}" } }
            .getOrElse { return "Not a valid address" }
        return try {
            val st = call(url, password)
            save(url) { it.copy(name = st.name, password = password.ifEmpty { null }, manual = true, hidden = false) }
            conns.update { it + (url to Conn(st)) }
            reconnect(url)
            null
        } catch (e: Exception) {
            "Could not reach it: ${e.message}"
        }
    }

    /** Calls the API and takes the state it returns; failures show as a message. */
    fun act(url: String, path: String, method: String = "POST", body: JsonElement? = null, then: (State) -> Unit = {}) =
        viewModelScope.launch {
            runCatching { call(url, pw(url), path, method, body) }
                .onSuccess { st -> conns.update { it + (url to Conn(st)) }; then(st) }
                .onFailure { messages.tryEmit("${name(url)}: ${it.message}") }
        }

    fun putScreen(url: String, id: String, vararg patch: Pair<String, Any?>) = act(url, "screens/${enc(id)}", "PUT", obj(*patch))

    /** Sets one slot's entry in a per-slot list of a display: sources, fill or names. */
    fun setSlot(url: String, d: Display, key: String, slot: Int, value: Any?) {
        val list: MutableList<Any?> = when (key) { "fill" -> d.state.fill; "names" -> d.state.names; else -> d.state.sources }.toMutableList()
        while (list.size <= slot) list.add(if (key == "fill") false else null)
        list[slot] = value
        putScreen(url, d.id, key to list)
    }

    fun press(k: Key) = viewModelScope.launch {
        val u = k.instance
        try {
            val st = conns.value[u]?.state ?: call(u, pw(u))
            val d by lazy { st.screens.find { it.id == k.screen }?.state ?: throw ApiError("${k.screen} not found") }
            val screen = "screens/${enc(k.screen)}"
            when (k.kind) {
                Kind.Toggle, Kind.Show, Kind.Hide -> {
                    val show = k.kind == Kind.Show || (k.kind == Kind.Toggle && !lit(k, st))
                    act(u, (if (k.screen == ALL) "" else "$screen/") + if (show) "show" else "hide")
                }
                Kind.Route -> setSlot(u, Display(k.screen, state = d), "sources", k.slot, k.source)
                Kind.Layout -> act(u, screen, "PUT", obj("layout" to k.layout))
                Kind.Mute -> act(u, screen, "PUT", obj("muted" to !d.muted))
                Kind.Preset -> act(u, "presets/${enc(k.preset)}/apply")
                Kind.Identify -> act(u, "identify")
                Kind.Restart -> act(u, "restart")
            }
        } catch (e: Exception) {
            messages.tryEmit("${name(u)}: ${e.message}")
        }
    }

    /** Saves an instance's settings; a new port moves it to a new address, which [moved] is told about. */
    fun saveSettings(url: String, name: String, port: Int, password: String, clear: Boolean, discovery: Boolean, moved: (String) -> Unit) {
        val body = obj(
            *listOfNotNull("name" to name.trim().ifEmpty { null }, "port" to port, "discovery" to discovery,
                if (password.isNotEmpty()) "password" to password else if (clear) "password" to null else null).toTypedArray()
        )
        act(url, "settings", "PUT", body) {
            val newPw = if (password.isNotEmpty()) password else if (clear) null else pw(url)
            val newUrl = url.substringBeforeLast(':') + ":$port"
            if (newUrl != url || newPw != pw(url)) {
                val cur = store.value.instances.find { it.url == url }
                if (newUrl != url) forget(url)
                save(newUrl) { (cur ?: it).copy(url = newUrl, password = newPw) }
                reconnect(newUrl)
                if (newUrl != url) moved(newUrl)
            }
        }
    }

    // Boards
    fun boards(f: (List<Board>) -> List<Board>) = update { it.copy(boards = f(it.boards).ifEmpty { listOf(Board(1, "Main")) }) }
    fun board(id: Long, f: (Board) -> Board) = boards { bs -> bs.map { if (it.id == id) f(it) else it } }
    fun saveKey(board: Long, k: Key) = board(board) { b ->
        b.copy(keys = if (b.keys.any { it.id == k.id }) b.keys.map { if (it.id == k.id) k else it } else b.keys + k)
    }
    fun deleteKey(board: Long, id: Long) = board(board) { b -> b.copy(keys = b.keys.filter { it.id != id }) }
    fun moveKey(board: Long, id: Long, by: Int) = board(board) { b ->
        val i = b.keys.indexOfFirst { it.id == id }
        val to = (i + by).coerceIn(0, b.keys.lastIndex)
        b.copy(keys = b.keys.toMutableList().apply { add(to, removeAt(i)) })
    }

    // Files
    fun export(uri: Uri, text: suspend () -> String) = viewModelScope.launch {
        runCatching {
            val t = text()
            withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { it.write(t.toByteArray()) } }
        }.onSuccess { messages.tryEmit("Exported") }.onFailure { messages.tryEmit("Export failed: ${it.message}") }
    }
    fun import(uri: Uri, use: (String) -> Unit) = viewModelScope.launch {
        runCatching {
            withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
        }.mapCatching(use).onFailure { messages.tryEmit("Not a file this can import") }
    }
    fun importBoards(text: String) {
        val b = json.decodeFromString<Backup>(text).boards
        boards { cur -> cur.filter { c -> b.none { it.name == c.name } } + b }
        messages.tryEmit("Imported ${b.size} board${if (b.size == 1) "" else "s"}")
    }

    /** A source's thumbnail, refetched once the server's 15 s cache has passed. */
    suspend fun thumb(url: String, source: String): ImageBitmap? {
        val key = "$url|$source"
        thumbs[key]?.let { (t, img) -> if (System.currentTimeMillis() - t < 15_000) return img }
        val img = bytes(url, pw(url), "thumbnail?source=${enc(source)}")?.let { b ->
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
        } ?: return thumbs[key]?.second
        thumbs[key] = System.currentTimeMillis() to img
        return img
    }
}
