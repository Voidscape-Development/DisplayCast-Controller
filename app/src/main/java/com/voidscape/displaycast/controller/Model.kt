package com.voidscape.displaycast.controller

import kotlinx.serialization.Serializable

// The DisplayCast REST API's state snapshot (see the DisplayCast README).

@Serializable data class Signal(val live: Boolean = false, val width: Int = 0, val height: Int = 0, val fps: Double? = null)

@Serializable data class ScreenState(
    val layout: String = "full",
    val sources: List<String?> = emptyList(),
    val visible: Boolean = false,
    val showOnStartup: Boolean = false,
    val labels: Boolean = false,
    val audioSlot: Int = 0,
    val audioDevice: String? = null,
    val volume: Float = 1f,
    val muted: Boolean = true,
    val fill: List<Boolean> = emptyList(),
    val names: List<String?> = emptyList(),
)

@Serializable data class Display(
    val id: String,
    val width: Int = 0,
    val height: Int = 0,
    val primary: Boolean = false,
    val state: ScreenState = ScreenState(),
    val signal: List<Signal?>? = null,
)

@Serializable data class AudioDevice(val id: String, val name: String)
@Serializable data class ScheduleEntry(val time: String, val preset: String, val days: List<Int>? = null)
@Serializable data class Settings(val name: String? = null, val port: Int = 8080, val discovery: Boolean = true, val password: Boolean = false)
@Serializable data class Peer(val name: String, val url: String)

@Serializable data class State(
    val screens: List<Display> = emptyList(),
    val sources: List<String> = emptyList(),
    val audioDevices: List<AudioDevice> = emptyList(),
    val layouts: Map<String, List<List<Float>>> = emptyMap(),
    val presets: List<String> = emptyList(),
    val schedule: List<ScheduleEntry> = emptyList(),
    val runAtStartup: Boolean = false,
    val name: String = "",
    val settings: Settings = Settings(),
    val peers: List<Peer> = emptyList(),
)

// What the app keeps on the phone.

/** An instance the user added by IP, or a discovered one they gave a password, favorite or hidden flag. */
@Serializable data class Saved(
    val url: String,
    val name: String,
    val password: String? = null,
    val manual: Boolean = false,
    val favorite: Boolean = false,
    val hidden: Boolean = false,
)

const val ALL = "*"

@Serializable enum class Kind(val title: String, val onDisplay: Boolean = true) {
    Toggle("Show / hide display"), Show("Show display"), Hide("Hide display"), Route("Route source"),
    Layout("Set layout"), Mute("Mute / unmute"), Preset("Recall preset", false), Identify("Identify displays", false),
    Restart("Restart PC", false),
}

/** A board key: one action on one instance, with its own look. */
@Serializable data class Key(
    val id: Long,
    val label: String = "",
    val color: Int = 0,
    val icon: String = "",
    val instance: String = "",
    val kind: Kind = Kind.Toggle,
    val screen: String = ALL,
    val slot: Int = 0,
    val source: String? = null,
    val layout: String = "full",
    val preset: String = "",
)

@Serializable data class Board(val id: Long, val name: String, val columns: Int = 3, val keys: List<Key> = emptyList())

@Serializable data class Prefs(
    val theme: Int = 0, // 0 system, 1 dark, 2 light
    val accent: Int = 0,
    val dynamic: Boolean = false,
    val haptics: Boolean = true,
    val keepOn: Boolean = false,
    val thumbs: Boolean = true,
    val showHidden: Boolean = false,
)

@Serializable data class Store(
    val instances: List<Saved> = emptyList(),
    val boards: List<Board> = listOf(Board(1, "Main")),
    val prefs: Prefs = Prefs(),
)

@Serializable data class Backup(val boards: List<Board>)

val layoutNames = mapOf("full" to "Full", "2up" to "2-up", "2x2" to "2×2", "3x3" to "3×3", "pip" to "PiP")
fun layoutName(l: String) = layoutNames[l] ?: l
fun feed(s: String) = s.drop(4)
fun proto(s: String) = s.take(3).uppercase()

fun describe(k: Key): String {
    val scr = if (k.screen == ALL) "all" else k.screen
    return when (k.kind) {
        Kind.Toggle -> "Toggle $scr"
        Kind.Show -> "Show $scr"
        Kind.Hide -> "Hide $scr"
        Kind.Route -> "${k.source?.let(::feed) ?: "Clear"} → $scr ${k.slot + 1}"
        Kind.Layout -> "${layoutName(k.layout)} on $scr"
        Kind.Mute -> "Mute $scr"
        Kind.Preset -> k.preset.ifEmpty { "Preset" }
        Kind.Identify -> "Identify"
        Kind.Restart -> "Restart PC"
    }
}

/** Whether a key's target is in the state it sets: the key is lit then. */
fun lit(k: Key, st: State?): Boolean {
    st ?: return false
    val d = st.screens.find { it.id == k.screen }?.state
    return when (k.kind) {
        Kind.Toggle, Kind.Show, Kind.Hide -> if (k.screen == ALL) st.screens.any { it.state.visible } else d?.visible == true
        Kind.Route -> d != null && d.sources.getOrNull(k.slot) == k.source
        Kind.Layout -> d?.layout == k.layout
        Kind.Mute -> d?.muted == true
        else -> false
    }
}
