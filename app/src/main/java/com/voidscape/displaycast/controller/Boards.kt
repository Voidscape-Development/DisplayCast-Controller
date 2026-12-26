package com.voidscape.displaycast.controller

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    var restart by remember { mutableStateOf<String?>(null) }
    Column {
        Bar(board.name, over = "Board") {
            IconBtn(Icons.Default.Tune, "Board options") { options = true }
            IconBtn(if (edit) Icons.Default.Check else Icons.Default.Edit, if (edit) "Done" else "Edit keys") { edit = !edit }
        }
        if (boards.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) {
            boards.forEachIndexed { i, b -> Chip(b.name, b == board) { sel = i } }
        }
        Row(Modifier.padding(22.dp, 16.dp, 20.dp, 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val live = instances.count { it.state != null }
            Dot(if (live > 0) On else MaterialTheme.colorScheme.outline, live > 0, 6.dp)
            Dim("$live DisplayCast${if (live == 1) "" else "s"} live · ${board.keys.count { k -> lit(k, instances.find { it.url == k.instance }?.state) }} keys on")
        }
        LazyVerticalGrid(
            GridCells.Fixed(board.columns), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(board.keys, key = { it.id }) { k ->
                KeyTile(k, instances.find { it.url == k.instance }, edit, compact = board.columns > 3, onClick = { if (edit) key = k else if (k.kind == Kind.Restart) restart = k.instance else hub.press(k) }, onLongClick = { key = k })
            }
            if (edit || board.keys.isEmpty()) item {
                val shape = RoundedCornerShape(20.dp)
                Column(
                    Modifier.aspectRatio(1f).clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape)
                        .clickable { key = Key(System.currentTimeMillis(), color = board.keys.size % Palette.size) },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Dim("Add key")
                }
            }
        }
    }
    key?.let { KeyEditor(it, board, instances) { key = null } }
    restart?.let { RestartDialog(it) { restart = null } }
    if (options) BoardOptions(board, boards.size > 1, onNew = { sel = boards.size }) { options = false }
}

/** A key: a dark tile that, while its target is in the state it sets, takes on its color and lights its dot. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeyTile(
    k: Key, inst: Instance?, edit: Boolean, modifier: Modifier = Modifier, compact: Boolean = false, on: Boolean = lit(k, inst?.state),
    onClick: () -> Unit = {}, onLongClick: () -> Unit = {},
) {
    val haptics = LocalHub.current.store.collectAsState().value.prefs.haptics
    val feedback = LocalHapticFeedback.current
    val c = MaterialTheme.colorScheme
    val color = Palette[k.color.coerceIn(Palette.indices)]
    val shape = RoundedCornerShape(if (compact) 14.dp else 20.dp)
    Column(
        modifier.aspectRatio(1f).alpha(if (inst?.state == null) .5f else 1f).clip(shape)
            .background(if (on) lerp(c.surfaceContainer, color, .13f) else c.surfaceContainer)
            .border(1.dp, if (on) color.copy(alpha = .55f) else c.outlineVariant, shape)
            .combinedClickable(onLongClick = onLongClick) { if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }
            .padding(if (compact) 9.dp else 14.dp),
        Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Icon(iconFor(k), null, Modifier.size(if (compact) 18.dp else 22.dp), if (on) color else c.onSurface.copy(alpha = .8f))
            if (edit) Icon(Icons.Default.Edit, "Edit", Modifier.size(14.dp), c.onSurfaceVariant) else Dot(if (on) color else c.outline, on)
        }
        Column {
            Text(k.label.ifBlank { describe(k) }, fontSize = if (compact) 11.sp else 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp,
                maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (!compact) Meta(inst?.name ?: "Not found", Modifier.padding(top = 2.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun KeyEditor(initial: Key, board: Board, instances: List<Instance>, onClose: () -> Unit) {
    val hub = LocalHub.current
    val isNew = board.keys.none { it.id == initial.id }
    var k by remember { mutableStateOf(initial.copy(instance = initial.instance.ifEmpty { instances.firstOrNull()?.url ?: "" })) }
    val st = instances.find { it.url == k.instance }?.state
    val all = k.kind in listOf(Kind.Toggle, Kind.Show, Kind.Hide)
    val screens = st?.screens?.map { it.id }.orEmpty()
    val valid = k.instance.isNotEmpty() && (!k.kind.onDisplay || k.screen.isNotEmpty()) && (k.kind != Kind.Preset || k.preset.isNotEmpty())
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClose) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(if (isNew) "New key" else "Edit key", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Btn("Save", solid = true, enabled = valid) { hub.saveKey(board.id, k); onClose() }
            }
            Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                KeyTile(k, instances.find { it.url == k.instance }, false, Modifier.size(88.dp), compact = true, on = true)
                OutlinedTextField(k.label, { k = k.copy(label = it) }, Modifier.weight(1f), label = { Text("Label") }, placeholder = { Text(describe(k)) }, singleLine = true)
            }
            Heading("Action")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 2) {
                Kind.entries.forEach { kind ->
                    Chip(kind.title, k.kind == kind, Modifier.weight(1f)) {
                        val needsOne = kind.onDisplay && kind !in listOf(Kind.Toggle, Kind.Show, Kind.Hide)
                        k = k.copy(kind = kind, screen = if (needsOne && k.screen == ALL) screens.firstOrNull() ?: "" else k.screen)
                    }
                }
            }
            Heading("Target")
            Pick("DisplayCast", (instances.map { it.url to it.name } + (k.instance to k.instance)).distinctBy { it.first }.filter { it.first.isNotEmpty() }, k.instance) { k = k.copy(instance = it) }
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
            Heading("Color")
            Swatches(k.color) { k = k.copy(color = it) }
            Heading("Icon")
            FlowRow {
                (listOf("") + keyIcons.keys).forEach { name ->
                    val selected = k.icon == name
                    IconButton({ k = k.copy(icon = name) }, Modifier.background(if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent, RoundedCornerShape(10.dp))) {
                        Icon(keyIcons[name] ?: Icons.Default.AutoAwesome, if (name.isEmpty()) "Automatic" else name, tint = if (selected) Palette[k.color.coerceIn(Palette.indices)] else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (!isNew) Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Btn("Earlier", Icons.Default.ChevronLeft) { hub.moveKey(board.id, k.id, -1) }
                Btn("Later", Icons.Default.ChevronRight) { hub.moveKey(board.id, k.id, 1) }
                Spacer(Modifier.weight(1f))
                TextButton({ hub.deleteKey(board.id, k.id); onClose() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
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
