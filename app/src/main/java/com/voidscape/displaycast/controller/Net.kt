package com.voidscape.displaycast.controller

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.cancellation.CancellationException

val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

class ApiError(message: String) : Exception(message)

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** A JSON value from plain Kotlin values, for request bodies. */
fun j(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is String -> JsonPrimitive(v)
    is List<*> -> JsonArray(v.map(::j))
    else -> error("Not JSON: $v")
}
fun obj(vararg fields: Pair<String, Any?>) = JsonObject(fields.associate { (k, v) -> k to j(v) })

private fun open(url: String, password: String?, method: String = "GET", body: String? = null) =
    (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 4000
        readTimeout = 4000
        useCaches = false
        if (!password.isNullOrEmpty()) setRequestProperty("Authorization", "Basic " + Base64.encodeToString(":$password".toByteArray(), Base64.NO_WRAP))
        if (body != null) {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            outputStream.use { it.write(body.toByteArray()) }
        }
    }

private fun HttpURLConnection.check() = apply {
    if (responseCode !in 200..299) throw ApiError(
        if (responseCode == 401) "Wrong password"
        else errorStream?.bufferedReader()?.readText()?.trim('"')?.ifBlank { null } ?: "$responseCode $responseMessage"
    )
}

/** Calls the DisplayCast API and returns the response body. */
suspend fun raw(base: String, password: String?, path: String, method: String = "GET", body: JsonElement? = null): String =
    withContext(Dispatchers.IO) {
        val c = open("$base/api/$path", password, method, body?.toString())
        try { c.check().inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }

/** Calls the DisplayCast API: every call returns the full state. */
suspend fun call(base: String, password: String?, path: String = "state", method: String = "GET", body: JsonElement? = null): State =
    json.decodeFromString(raw(base, password, path, method, body))

suspend fun bytes(base: String, password: String?, path: String): ByteArray? = withContext(Dispatchers.IO) {
    runCatching { open("$base/api/$path", password).let { c -> try { c.check().inputStream.readBytes() } finally { c.disconnect() } } }.getOrNull()
}

/**
 * The state whenever it changes, from the server-sent event stream; reconnects after 3 s. The stream is silent while
 * nothing changes, so the state is also read every 10 s: that keeps peers fresh and notices a connection that died.
 */
fun events(base: String, password: () -> String?): Flow<Result<State>> = channelFlow {
    while (isActive) {
        val c = open("$base/api/events", password()).apply { readTimeout = 0 }
        // Disconnecting is what ends a blocked read, so the watchdog does it when the check fails or the flow is cancelled.
        val watchdog = launch {
            try {
                while (true) {
                    delay(10_000)
                    send(Result.success(call(base, password())))
                }
            } catch (e: Exception) {
                if (e !is CancellationException) send(Result.failure(e))
            } finally { c.disconnect() }
        }
        try {
            runInterruptible(Dispatchers.IO) {
                c.check().inputStream.bufferedReader().forEachLine {
                    if (it.startsWith("data: ")) trySend(Result.success(json.decodeFromString<State>(it.substring(6))))
                }
            }
            throw ApiError("Disconnected")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            send(Result.failure(e))
        } finally {
            watchdog.cancel()
        }
        delay(3000)
    }
}

/** (url, name) of each beacon DisplayCast multicasts: "DisplayCast1|id|port|name" to 239.255.68.67:5368. */
fun beacons(ctx: Context): Flow<Pair<String, String>> = channelFlow {
    val lock = (ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("displaycast")
        .apply { setReferenceCounted(false); acquire() }
    val sock = runCatching { MulticastSocket(5368).apply { soTimeout = 5000 } }.getOrNull()
    val group = InetSocketAddress("239.255.68.67", 5368)
    val beacon = Regex("^DisplayCast1\\|[^|]+\\|(\\d+)\\|(.*)$", RegexOption.DOT_MATCHES_ALL)
    if (sock != null) launch(Dispatchers.IO) {
        val buf = ByteArray(1024)
        var joined = 0L
        while (isActive) {
            if (System.currentTimeMillis() - joined > 30_000) { // re-join so newly connected networks are picked up
                joined = System.currentTimeMillis()
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                    .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) } // supportsMulticast() is unreliable on Android
                    .forEach { runCatching { sock.joinGroup(group, it) } } // already joined
            }
            val p = DatagramPacket(buf, buf.size)
            try { sock.receive(p) } catch (_: SocketTimeoutException) { continue } catch (_: IOException) { break }
            beacon.find(String(p.data, 0, p.length))?.let { send("http://${p.address.hostAddress}:${it.groupValues[1]}" to it.groupValues[2]) }
        }
    }
    try { awaitCancellation() } finally { sock?.close(); lock.release() }
}

/**
 * (url, name) of each DisplayCast on port 8080 in the phone's /24, for networks that drop multicast to Wi-Fi clients.
 * A password-protected one answers 401 with the DisplayCast realm and is named by its address until unlocked.
 */
suspend fun scan(ctx: Context): List<Pair<String, String>> = coroutineScope {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    cm.getLinkProperties(cm.activeNetwork)?.linkAddresses.orEmpty().map { it.address }
        .filter { it is Inet4Address && it.isSiteLocalAddress }
        .flatMap { a -> (1..254).map { "${a.hostAddress!!.substringBeforeLast('.')}.$it" } }
        .map { ip -> async(Dispatchers.IO) { runCatching { probe(ip) }.getOrNull() } }.awaitAll().filterNotNull()
}

private fun probe(ip: String): Pair<String, String>? = (URL("http://$ip:8080/api/state").openConnection() as HttpURLConnection).run {
    connectTimeout = 500
    readTimeout = 2000
    try {
        when (responseCode) {
            200 -> json.decodeFromString<State>(inputStream.bufferedReader().readText()).takeIf { it.screens.isNotEmpty() }?.name
            401 -> ip.takeIf { getHeaderField("WWW-Authenticate")?.contains("DisplayCast") == true }
            else -> null
        }?.let { "http://$ip:8080" to it.ifEmpty { ip } }
    } finally { disconnect() }
}
