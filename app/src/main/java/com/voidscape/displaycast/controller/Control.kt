package com.voidscape.displaycast.controller

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.encodeToJsonElement
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private val tints = listOf(0xFF1C2A3F, 0xFF2A2140, 0xFF13302A, 0xFF3A2A1A, 0xFF1F2E36, 0xFF33202A, 0xFF252A1A, 0xFF1A2538, 0xFF2E2433).map(::Color)
private fun tint(s: String) = tints[s.sumOf { it.code } % tints.size]
private val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
private fun dayText(d: List<Int>?) = when {
    d.isNullOrEmpty() || d.size == 7 -> "Every day"
    d == listOf(1, 2, 3, 4, 5) -> "Weekdays"
    d == listOf(0, 6) -> "Weekends"
    else -> d.joinToString(" ") { dayNames[it] }
}
private val list = PaddingValues(16.dp)

@Composable
fun InstanceScreen(url: String, onBack: () -> Unit, onMove: (String) -> Unit) {
    val hub = LocalHub.current
    val inst = hub.instances.collectAsState().value.find { it.url == url }
    val st = inst?.state
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val accent = MaterialTheme.colorScheme.primary
    Column {
        Bar(inst?.name ?: url, onBack, url.removePrefix("http://")) {
            if (st != null) Row(Modifier.background(On.copy(alpha = .12f), CircleShape).padding(10.dp, 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Dot(On, false, 6.dp); Text("Live", color = On, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (st == null) {
            Dim(inst?.conn?.error ?: "Connecting…", Modifier.padding(24.dp))
            return
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(20.dp)) {
            listOf("Displays", "Presets", "Schedule", "Layouts", "Feeds", "Settings").forEachIndexed { i, t ->
                Text(t, Modifier.selectable(tab == i) { tab = i }.drawBehind { if (tab == i) drawRect(accent, Offset(0f, size.height - 2.dp.toPx())) }.padding(vertical = 12.dp),
                    color = if (tab == i) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (tab == i) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        Line()
        LazyColumn(contentPadding = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (tab) {
                0 -> displays(url, st)
                1 -> item { Presets(url, st) }
                2 -> item { Schedule(url, st) }
                3 -> item { Layouts(url, st) }
                4 -> feeds(url, st)
                else -> item { ServerSettings(url, st, onMove) }
            }
        }
    }
}

private fun LazyListScope.displays(url: String, s: State) {
    item {
        val hub = LocalHub.current
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Btn("Show all") { hub.act(url, "show") }
            Btn("Hide all") { hub.act(url, "hide") }
            Spacer(Modifier.weight(1f))
            Btn("Identify", Icons.Outlined.Info) { hub.act(url, "identify") }
        }
    }
    items(s.screens, key = { it.id }) { DisplayCard(url, s, it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisplayCard(url: String, s: State, d: Display) {
    val hub = LocalHub.current
    val st = d.state
    val rects = s.layouts[st.layout] ?: listOf(listOf(0f, 0f, 1f, 1f))
    var slot by remember { mutableStateOf<Int?>(null) }
    val put = { field: String, v: Any? -> hub.putScreen(url, d.id, field to v) }
    val c = MaterialTheme.colorScheme
    Group(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).background(c.surfaceContainerHighest, RoundedCornerShape(9.dp)), Alignment.Center) { Meta("D${s.screens.indexOf(d) + 1}", color = c.onSurface) }
                Column(Modifier.weight(1f)) {
                    Text(d.id, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Meta("${d.width}×${d.height}${if (d.primary) " · PRIMARY" else ""}")
                }
                Sw(st.visible) { hub.act(url, "screens/${enc(d.id)}/${if (it) "show" else "hide"}") }
            }
            Preview(url, d, rects) { slot = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                s.layouts.forEach { (l, r) -> LayoutIcon(r, st.layout == l, layoutName(l)) { put("layout", l) } }
                Dim(layoutName(st.layout), Modifier.padding(start = 4.dp))
            }
            Line()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.surfaceContainerHighest).clickable(onClickLabel = if (st.muted) "Unmute" else "Mute") { put("muted", !st.muted) }, Alignment.Center) {
                    Icon(if (st.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(18.dp), if (st.muted) c.error else c.onSurface)
                }
                var vol by remember(st.volume) { mutableFloatStateOf(st.volume) }
                Slider(vol, { vol = it }, Modifier.weight(1f), onValueChangeFinished = { put("volume", vol) },
                    colors = SliderDefaults.colors(thumbColor = c.onSurface, activeTrackColor = c.onSurface, inactiveTrackColor = c.outline))
                Meta("${(vol * 100).roundToInt()}%", Modifier.width(36.dp), c.onSurface)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pick("Audio from", rects.indices.map { i -> i to "Slot ${i + 1}" + (st.sources.getOrNull(i)?.let { " · ${feed(it)}" } ?: "") }, st.audioSlot, Modifier.weight(1f)) { put("audioSlot", it) }
                Pick("Output", listOf<Pair<String?, String>>(null to "Windows default") + s.audioDevices.map { it.id to it.name }, st.audioDevice, Modifier.weight(1f)) { put("audioDevice", it) }
            }
            Toggle("Source labels", st.labels) { put("labels", it) }
            Toggle("Show on startup", st.showOnStartup) { put("showOnStartup", it) }
        }
    }
    slot?.let { SlotSheet(url, s, d, it) { slot = null } }
}

/** A layout drawn as a tiny screen of its slots. */
@Composable
fun LayoutIcon(rects: List<List<Float>>, selected: Boolean, label: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ink = if (selected) c.primary else c.outline
    BoxWithConstraints(
        Modifier.size(44.dp, 30.dp).clip(RoundedCornerShape(7.dp)).background(c.background).border(1.dp, if (selected) c.primary else c.outlineVariant, RoundedCornerShape(7.dp))
            .selectable(selected, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = label }.padding(3.dp)
    ) {
        rects.forEach { (x, y, w, h) -> Box(Modifier.offset(maxWidth * x, maxHeight * y).size(maxWidth * w, maxHeight * h).padding(1.dp).background(ink, RoundedCornerShape(2.dp))) }
    }
}

/** The display's layout with each slot's source, thumbnail and signal; tapping a slot opens its options. */
@Composable
fun Preview(url: String, d: Display, rects: List<List<Float>>, onSlot: (Int) -> Unit) {
    val st = d.state
    val shadow = TextStyle(color = Color.White, fontSize = 11.sp, shadow = Shadow(Color.Black, blurRadius = 4f))
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF050506)).padding(3.dp)) {
        rects.forEachIndexed { i, (x, y, w, h) ->
            val src = st.sources.getOrNull(i)
            val sig = d.signal?.getOrNull(i)
            val shape = RoundedCornerShape(6.dp)
            Box(
                Modifier.offset(maxWidth * x, maxHeight * y).size(maxWidth * w, maxHeight * h).padding(2.dp).clip(shape)
                    .background(if (src != null) tint(src) else Color(0xFF121317))
                    .border(1.dp, if (i == st.audioSlot && !st.muted) MaterialTheme.colorScheme.primary else Color(0xFF2A2D33), shape).clickable { onSlot(i) }
            ) {
                if (src == null) Text("+ ${i + 1}", Modifier.align(Alignment.Center), color = Color(0xFF8A93A0), fontSize = 12.sp)
                else {
                    Thumb(url, src, Modifier.fillMaxSize(), st.fill.getOrElse(i) { false })
                    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", style = shadow, fontWeight = FontWeight.Bold)
                            if (i == st.audioSlot) Icon(if (st.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, null, Modifier.padding(start = 4.dp).size(12.dp), Color.White)
                            Spacer(Modifier.weight(1f))
                            if (sig != null) Text(
                                if (sig.live) "${sig.width}×${sig.height}${sig.fps?.let { " · %.2f".format(it).trimEnd('0').trimEnd('.') } ?: ""}" else "No signal",
                                style = shadow.copy(color = if (sig.live) Color.White else Color(0xFFFCA5A5)), maxLines = 1,
                            )
                        }
                        Text(st.names.getOrNull(i) ?: feed(src), style = shadow.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlotSheet(url: String, s: State, d: Display, i: Int, onClose: () -> Unit) {
    val hub = LocalHub.current
    val st = d.state
    val src = st.sources.getOrNull(i)
    ModalBottomSheet(onClose) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${d.id} · Slot ${i + 1}", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    var label by remember { mutableStateOf(st.names.getOrNull(i) ?: "") }
                    OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("Label") }, singleLine = true,
                        placeholder = { Text(src?.let(::feed) ?: "Shown instead of the source name") },
                        trailingIcon = { IconButton({ hub.setSlot(url, d, "names", i, label.trim().ifEmpty { null }) }) { Icon(Icons.Default.Check, "Save label") } })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val fill = st.fill.getOrElse(i) { false }
                        Box(Modifier.weight(1f)) { Segments(listOf("Fit", "Fill"), if (fill) 1 else 0) { n -> hub.setSlot(url, d, "fill", i, n == 1) } }
                        if (i != st.audioSlot) TextButton({ hub.putScreen(url, d.id, "audioSlot" to i) }) { Text("Use its audio", color = MaterialTheme.colorScheme.onSurface) }
                    }
                    Heading("Source")
                }
            }
            items(listOf<String?>(null) + (s.sources + listOfNotNull(src)).distinct()) { f ->
                ListItem(
                    headlineContent = { Text(f?.let(::feed) ?: "None", maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { if (f != null && f !in s.sources) Text("Offline") },
                    leadingContent = { Box(Modifier.size(64.dp, 36.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF0B0D10))) { f?.let { Thumb(url, it, Modifier.fillMaxSize()) } } },
                    trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) { f?.let { Tag(it) }; if (f == src) Icon(Icons.Default.Check, "Current", Modifier.padding(start = 8.dp)) } },
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { hub.setSlot(url, d, "sources", i, f); onClose() },
                )
            }
        }
    }
}

@Composable
fun Presets(url: String, s: State) {
    val hub = LocalHub.current
    var name by remember { mutableStateOf("") }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { hub.export(it) { raw(url, hub.pw(url), "presets") } }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { hub.import(it) { text -> hub.act(url, "presets", "POST", json.parseToJsonElement(text)) } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Dim("Switch every display at once.")
        if (s.presets.isEmpty()) Dim("No presets saved yet.")
        s.presets.forEach { p ->
            Group {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p, Modifier.weight(1f))
                    Btn("Apply", solid = true) { hub.act(url, "presets/${enc(p)}/apply") }
                    IconButton({ hub.act(url, "presets/${enc(p)}", "DELETE") }) { Icon(Icons.Default.Delete, "Delete $p") }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.weight(1f), placeholder = { Text("Name this setup…") }, singleLine = true)
            Btn("Save current", enabled = name.isNotBlank()) { hub.act(url, "presets/${enc(name.trim())}") { name = "" } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Export", Icons.Default.Upload) { exporter.launch("displaycast-presets.json") }
            Btn("Import", Icons.Default.Download) { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            Dim("Presets and custom layouts")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Schedule(url: String, s: State) {
    val hub = LocalHub.current
    val h24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val show = { t: String -> if (h24) t else LocalTime.parse(t).format(DateTimeFormatter.ofPattern("h:mm a")) }
    val set = { list: List<ScheduleEntry> -> hub.act(url, "schedule", "PUT", json.encodeToJsonElement(list.sortedBy { it.time })) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Dim("Recall presets automatically.")
        s.schedule.forEachIndexed { i, e ->
            Group {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(show(e.time), fontFamily = Mono, fontWeight = FontWeight.Medium)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(e.preset + if (e.preset in s.presets) "" else " (missing)")
                        Dim(dayText(e.days))
                    }
                    IconButton({ set(s.schedule.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }
        }
        if (s.presets.isEmpty()) { Dim("Save a preset to schedule it."); return }
        var time by remember { mutableStateOf("09:00") }
        var preset by remember { mutableStateOf(s.presets.first()) }
        var days by remember { mutableStateOf(setOf<Int>()) }
        var picking by remember { mutableStateOf(false) }
        Heading("Add")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn(show(time), Icons.Default.Schedule) { picking = true }
            Pick("Preset", s.presets.map { it to it }, preset, Modifier.weight(1f)) { preset = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            dayNames.forEachIndexed { i, n -> Chip(n.take(2), i in days, Modifier.weight(1f)) { days = if (i in days) days - i else days + i } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dim("No days selected means every day.", Modifier.weight(1f))
            Btn("Add", solid = true) { set(s.schedule + ScheduleEntry(time, preset.takeIf { it in s.presets } ?: s.presets.first(), days.sorted())) }
        }
        if (picking) {
            val tp = rememberTimePickerState(time.take(2).toInt(), time.takeLast(2).toInt(), h24)
            AlertDialog({ picking = false },
                confirmButton = { TextButton({ time = "%02d:%02d".format(tp.hour, tp.minute); picking = false }) { Text("OK") } },
                dismissButton = { TextButton({ picking = false }) { Text("Cancel") } },
                text = { TimePicker(tp) })
        }
    }
}

@Composable
fun Layouts(url: String, s: State) {
    val hub = LocalHub.current
    var draft by remember { mutableStateOf(listOf<List<Float>>()) }
    var name by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Dim("Your own slot arrangements.")
        s.layouts.filterKeys { it !in layoutNames }.forEach { (l, rects) ->
            Group {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l, Modifier.weight(1f))
                    Dim("${rects.size} slots")
                    TextButton({ draft = rects; name = l }) { Text("Edit") }
                    IconButton({ hub.act(url, "layouts/${enc(l)}", "DELETE") }) { Icon(Icons.Default.Delete, "Delete $l") }
                }
            }
        }
        Heading(if (name in s.layouts) "Edit $name" else "Draw a layout")
        LayoutBoard(draft) { draft = it }
        Dim("Drag to draw slots in order; tap a slot to remove it. Up to 16 slots.")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.weight(1f), placeholder = { Text("Layout name…") }, singleLine = true)
            TextButton({ draft = emptyList(); name = "" }) { Text("Clear") }
            Btn("Save", solid = true, enabled = name.isNotBlank() && draft.isNotEmpty() && name.trim() !in layoutNames) {
                hub.act(url, "layouts/${enc(name.trim())}", "PUT", j(draft)) { draft = emptyList(); name = "" }
            }
        }
    }
}

/** Draws slots on a 12×12 grid: drag to add one, tap one to remove it. */
@Composable
fun LayoutBoard(rects: List<List<Float>>, onChange: (List<List<Float>>) -> Unit) {
    var drag by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    val cur by rememberUpdatedState(rects)
    val change by rememberUpdatedState(onChange)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val accent = MaterialTheme.colorScheme.primary
    fun box(a: Offset, b: Offset) = listOf(min(a.x, b.x), min(a.y, b.y), abs(b.x - a.x), abs(b.y - a.y)).map { (it * 10000).roundToInt() / 10000f }
    BoxWithConstraints(
        Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.background).border(1.dp, grid, RoundedCornerShape(8.dp))
            .drawBehind {
                for (n in 1 until 12) {
                    drawLine(grid, Offset(size.width * n / 12, 0f), Offset(size.width * n / 12, size.height))
                    drawLine(grid, Offset(0f, size.height * n / 12), Offset(size.width, size.height * n / 12))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val (x, y) = p.x / size.width to p.y / size.height
                    val i = cur.indexOfLast { (rx, ry, rw, rh) -> x in rx..rx + rw && y in ry..ry + rh }
                    if (i >= 0) change(cur.filterIndexed { n, _ -> n != i })
                }
            }
            .pointerInput(Unit) {
                fun snap(p: Offset) = Offset((p.x / size.width * 12).roundToInt().coerceIn(0, 12) / 12f, (p.y / size.height * 12).roundToInt().coerceIn(0, 12) / 12f)
                detectDragGestures(
                    onDragStart = { drag = snap(it) to snap(it) },
                    onDrag = { c, _ -> drag = drag?.copy(second = snap(c.position)) },
                    onDragEnd = {
                        drag?.let { (a, b) -> box(a, b).takeIf { it[2] > 0 && it[3] > 0 && cur.size < 16 }?.let { change(cur + listOf(it)) } }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                )
            }
    ) {
        (rects + listOfNotNull(drag?.let { box(it.first, it.second) })).forEachIndexed { i, (x, y, w, h) ->
            Box(
                Modifier.offset(maxWidth * x, maxHeight * y).size(maxWidth * w, maxHeight * h).padding(1.dp)
                    .background(accent.copy(alpha = .2f), RoundedCornerShape(4.dp)).border(2.dp, accent, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("${i + 1}", fontFamily = Mono, fontWeight = FontWeight.Bold, color = accent) }
        }
    }
}

private fun LazyListScope.feeds(url: String, s: State) {
    if (s.sources.isEmpty()) item { Dim("No NDI or OMT feeds found yet.") }
    items(s.sources) { f ->
        val users = s.screens.filter { d -> f in d.state.sources.take(s.layouts[d.state.layout]?.size ?: 1) }.map { it.id }
        ListItem(
            headlineContent = { Text(feed(f)) },
            supportingContent = { Text(if (users.size > 1) "On ${users.size} displays" else users.firstOrNull() ?: "Unused") },
            leadingContent = { Box(Modifier.size(80.dp, 45.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF0B0D10))) { Thumb(url, f, Modifier.fillMaxSize()) } },
            trailingContent = { Tag(f) },
        )
    }
}

@Composable
fun ServerSettings(url: String, s: State, onMove: (String) -> Unit) {
    val hub = LocalHub.current
    val set = s.settings
    var name by remember(set.name) { mutableStateOf(set.name ?: "") }
    var port by remember(set.port) { mutableStateOf(set.port.toString()) }
    var password by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    var discovery by remember(set.discovery) { mutableStateOf(set.discovery) }
    var restart by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, placeholder = { Text(s.name) }, singleLine = true)
        OutlinedTextField(port, { port = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Port") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
            placeholder = { Text(if (set.password) "Set — leave blank to keep it" else "None") }, visualTransformation = PasswordVisualTransformation())
        if (set.password) Toggle("Remove the password", clear) { clear = it }
        Toggle("Discoverable on the local network", discovery) { discovery = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dim("A new port or password takes effect straight away; this app follows it.", Modifier.weight(1f))
            Btn("Save", solid = true, enabled = port.toIntOrNull() in 1..65535) { hub.saveSettings(url, name, port.toInt(), password, clear, discovery) { onMove(it) }; password = "" }
        }
        Line()
        Toggle("Run at Windows startup", s.runAtStartup) { hub.act(url, "settings", "PUT", obj("runAtStartup" to it)) }
        Line()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dim("Force restart closes everything on the PC without saving.", Modifier.weight(1f))
            Btn("Restart PC", Icons.Default.RestartAlt) { restart = true }
        }
    }
    if (restart) RestartDialog(url) { restart = false }
}
