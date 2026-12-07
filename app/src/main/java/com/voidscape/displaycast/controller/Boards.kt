package com.voidscape.displaycast.controller

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun Boards() {
    val hub = LocalHub.current
    val boards = hub.store.collectAsState().value.boards
    val instances by hub.instances.collectAsState()
    var sel by rememberSaveable { mutableIntStateOf(0) }
    val board = boards.getOrElse(sel) { boards.first() }
    var edit by rememberSaveable { mutableStateOf(false) }
    var key by remember { mutableStateOf<Key?>(null) }
    var options by remember { mutableStateOf(false) }
    Column {
        Bar(board.name) {
            IconButton({ options = true }) { Icon(Icons.Default.Tune, "Board options") }
            IconButton({ edit = !edit }) { Icon(if (edit) Icons.Default.Check else Icons.Default.Edit, if (edit) "Done" else "Edit keys") }
        }
        if (boards.size > 1) PrimaryScrollableTabRow(boards.indexOf(board), edgePadding = 8.dp) {
            boards.forEachIndexed { i, b -> Tab(b == board, { sel = i }, text = { Text(b.name) }) }
        }
        LazyVerticalGrid(
            GridCells.Fixed(board.columns), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(board.keys, key = { it.id }) { k ->
                KeyTile(k, instances.find { it.url == k.instance }, edit, onClick = { if (edit) key = k else hub.press(k) }, onLongClick = { key = k })
            }
            if (edit || board.keys.isEmpty()) item {
                OutlinedCard({ key = Key(System.currentTimeMillis(), color = board.keys.size % Palette.size) }, Modifier.aspectRatio(1f)) {
                    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Add, null)
                        Text("Add key", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    key?.let { KeyEditor(it, board, instances) { key = null } }
    if (options) BoardOptions(board, boards.size > 1, onNew = { sel = boards.size }) { options = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeyTile(k: Key, inst: Instance?, edit: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptics = LocalHub.current.store.collectAsState().value.prefs.haptics
    val feedback = LocalHapticFeedback.current
    val st = inst?.state
    val on = lit(k, st)
    val color = Palette[k.color.coerceIn(Palette.indices)]
    val shape = RoundedCornerShape(16.dp)
    val ink = if (on) Color.White else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.aspectRatio(1f).alpha(if (st == null) .45f else 1f).clip(shape)
            .background(if (on) color else color.copy(alpha = .22f))
            .border(if (on) 2.dp else 1.dp, if (on) Color.White.copy(alpha = .8f) else color.copy(alpha = .6f), shape)
            .combinedClickable(onLongClick = onLongClick) { if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }
            .padding(8.dp)
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(iconFor(k), null, Modifier.size(30.dp), if (on) Color.White else color)
            Text(k.label.ifBlank { describe(k) }, color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(inst?.name ?: "Not found", color = ink.copy(alpha = .7f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (edit) Icon(Icons.Default.Edit, null, Modifier.align(Alignment.TopEnd).size(14.dp), ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyEditor(initial: Key, board: Board, instances: List<Instance>, onClose: () -> Unit) {
    val hub = LocalHub.current
    val isNew = board.keys.none { it.id == initial.id }
    var k by remember { mutableStateOf(initial.copy(instance = initial.instance.ifEmpty { instances.firstOrNull()?.url ?: "" })) }
    val st = instances.find { it.url == k.instance }?.state
    val all = k.kind in listOf(Kind.Toggle, Kind.Show, Kind.Hide)
    val screens = st?.screens?.map { it.id }.orEmpty()
    AlertDialog(
        onClose,
        title = { Text(if (isNew) "New key" else "Edit key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(k.label, { k = k.copy(label = it) }, Modifier.fillMaxWidth(), label = { Text("Label") }, placeholder = { Text(describe(k)) }, singleLine = true)
                Pick("DisplayCast", (instances.map { it.url to it.name } + (k.instance to k.instance)).distinctBy { it.first }.filter { it.first.isNotEmpty() }, k.instance) { k = k.copy(instance = it) }
                Pick("Action", Kind.entries.map { it to it.title }, k.kind) { kind ->
                    val needsOne = kind.onDisplay && kind !in listOf(Kind.Toggle, Kind.Show, Kind.Hide)
                    k = k.copy(kind = kind, screen = if (needsOne && k.screen == ALL) screens.firstOrNull() ?: "" else k.screen)
                }
                if (k.kind.onDisplay) Pick(
                    "Display", (if (all) listOf(ALL to "All displays") else emptyList()) + (screens + k.screen).distinct().filter { it != ALL && it.isNotEmpty() }.map { it to it }, k.screen,
                ) { k = k.copy(screen = it) }
                if (k.kind == Kind.Route) {
                    val layout = st?.screens?.find { it.id == k.screen }?.state?.layout
                    val n = maxOf(st?.layouts?.get(layout)?.size ?: 16, k.slot + 1)
                    Pick("Slot", (0 until n).map { it to "Slot ${it + 1}" }, k.slot) { k = k.copy(slot = it) }
                    Pick("Source", listOf<Pair<String?, String>>(null to "None (clear the slot)") + (st?.sources.orEmpty() + listOfNotNull(k.source)).distinct().map { it to "${proto(it)} · ${feed(it)}" }, k.source) { k = k.copy(source = it) }
                }
                if (k.kind == Kind.Layout) Pick("Layout", (st?.layouts?.keys.orEmpty() + k.layout).distinct().map { it to layoutName(it) }, k.layout) { k = k.copy(layout = it) }
                if (k.kind == Kind.Preset) Pick("Preset", (st?.presets.orEmpty() + k.preset).filter { it.isNotEmpty() }.distinct().map { it to it }, k.preset) { k = k.copy(preset = it) }
                Dim("Color")
                Swatches(k.color) { k = k.copy(color = it) }
                Dim("Icon")
                FlowRow {
                    (listOf("") + keyIcons.keys).forEach { name ->
                        val selected = k.icon == name
                        IconButton({ k = k.copy(icon = name) }, Modifier.background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .3f) else Color.Transparent, RoundedCornerShape(8.dp))) {
                            Icon(keyIcons[name] ?: Icons.Default.AutoAwesome, if (name.isEmpty()) "Automatic" else name)
                        }
                    }
                }
                if (!isNew) Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ hub.moveKey(board.id, k.id, -1) }) { Icon(Icons.Default.ChevronLeft, "Move earlier") }
                    IconButton({ hub.moveKey(board.id, k.id, 1) }) { Icon(Icons.Default.ChevronRight, "Move later") }
                    Spacer(Modifier.weight(1f))
                    TextButton({ hub.deleteKey(board.id, k.id); onClose() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton({ hub.saveKey(board.id, k); onClose() }, enabled = k.instance.isNotEmpty() && (!k.kind.onDisplay || k.screen.isNotEmpty()) && (k.kind != Kind.Preset || k.preset.isNotEmpty())) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
fun BoardOptions(board: Board, canDelete: Boolean, onNew: () -> Unit, onClose: () -> Unit) {
    val hub = LocalHub.current
    var name by remember { mutableStateOf(board.name) }
    var columns by remember { mutableIntStateOf(board.columns) }
    AlertDialog(
        onClose,
        title = { Text("Board") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
                Dim("$columns keys per row")
                Slider(columns.toFloat(), { columns = it.toInt() }, valueRange = 2f..6f, steps = 3)
                Row {
                    TextButton({ hub.boards { it + Board(System.currentTimeMillis(), "Board ${it.size + 1}") }; onNew(); onClose() }) { Text("New board") }
                    Spacer(Modifier.weight(1f))
                    if (canDelete) TextButton({ hub.boards { bs -> bs.filter { it.id != board.id } }; onClose() }) { Text("Delete board", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton({ hub.board(board.id) { it.copy(name = name.trim().ifEmpty { it.name }, columns = columns) }; onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}
