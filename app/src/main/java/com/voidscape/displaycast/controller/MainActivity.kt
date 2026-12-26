package com.voidscape.displaycast.controller

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalHub = staticCompositionLocalOf<Hub> { error("No hub") }
val Palette = listOf(0xFF5B8CFF, 0xFF3FCF8E, 0xFFF2555A, 0xFFF5A524, 0xFF9B7BFF, 0xFFF06AB0, 0xFF2EC4C4, 0xFF7C83FF, 0xFFE8C547, 0xFF9AA1AC).map(::Color)
val On = Color(0xFF3FCF8E)
val Mono = FontFamily.Monospace
private val Shape = Shapes(RoundedCornerShape(10.dp), RoundedCornerShape(10.dp), RoundedCornerShape(14.dp), RoundedCornerShape(18.dp), RoundedCornerShape(24.dp))

/** The "quiet console" palette: a flat ground, groups set off by hairlines rather than elevation. */
private fun scheme(dark: Boolean, accent: Color) = if (dark) darkColorScheme(
    primary = accent, onPrimary = Color.White, background = Color(0xFF0B0C0E), surface = Color(0xFF0B0C0E), onSurface = Color(0xFFEDEEF0),
    onBackground = Color(0xFFEDEEF0), onSurfaceVariant = Color(0xFF8B9099), surfaceContainerLowest = Color(0xFF050506), surfaceContainerLow = Color(0xFF111215),
    surfaceContainer = Color(0xFF121317), surfaceContainerHigh = Color(0xFF17191D), surfaceContainerHighest = Color(0xFF24272D), outline = Color(0xFF2A2D33),
    outlineVariant = Color(0xFF1F2227), secondaryContainer = Color(0xFF24272D), onSecondaryContainer = Color(0xFFEDEEF0), error = Color(0xFFF2555A),
) else lightColorScheme(
    primary = accent, onPrimary = Color.White, background = Color(0xFFF6F6F7), surface = Color(0xFFF6F6F7), onSurface = Color(0xFF111215),
    onBackground = Color(0xFF111215), onSurfaceVariant = Color(0xFF63676F), surfaceContainerLowest = Color(0xFFE9EAEC), surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFECEDF0), outline = Color(0xFFD5D7DC),
    outlineVariant = Color(0xFFE4E5E9), secondaryContainer = Color(0xFFECEDF0), onSecondaryContainer = Color(0xFF111215), error = Color(0xFFD93036),
)

class MainActivity : ComponentActivity() {
    private val hub: Hub by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { hub.run() } }
        setContent { CompositionLocalProvider(LocalHub provides hub) { Root() } }
    }
}

@Composable
fun Root() {
    val prefs = LocalHub.current.store.collectAsState().value.prefs
    val dark = when (prefs.theme) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val base = scheme(dark, Palette[prefs.accent.coerceIn(Palette.indices)])
    val colors = if (prefs.dynamic && Build.VERSION.SDK_INT >= 31) base.copy(primary = (if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)).primary) else base
    val view = LocalView.current
    SideEffect { view.keepScreenOn = prefs.keepOn }
    MaterialTheme(colors, Shape) { Surface { Main() } }
}

@Composable
fun Main() {
    val hub = LocalHub.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { hub.messages.collect { snack.showSnackbar(it) } }
    BackHandler(open != null) { open = null }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            val c = MaterialTheme.colorScheme
            val pill = RoundedCornerShape(22.dp)
            if (open == null) Row(
                Modifier.navigationBarsPadding().padding(24.dp, 4.dp, 24.dp, 16.dp).fillMaxWidth().height(64.dp).shadow(16.dp, pill)
                    .background(c.surfaceContainer, pill).border(1.dp, c.outlineVariant, pill).padding(horizontal = 8.dp),
                Arrangement.SpaceAround, Alignment.CenterVertically,
            ) {
                listOf("Boards" to Icons.Default.GridView, "DisplayCasts" to Icons.Default.Tv, "Settings" to Icons.Default.Tune).forEachIndexed { i, (t, icon) ->
                    Row(
                        Modifier.height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (tab == i) c.surfaceContainerHighest else Color.Transparent)
                            .selectable(tab == i) { tab = i }.padding(horizontal = 16.dp).animateContentSize(),
                        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                    ) {
                        Icon(icon, t, Modifier.size(20.dp), if (tab == i) c.primary else c.onSurfaceVariant)
                        if (tab == i) Text(t, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).consumeWindowInsets(pad)) {
            when {
                open != null -> InstanceScreen(open!!, onBack = { open = null }, onMove = { open = it })
                tab == 0 -> Boards()
                tab == 1 -> Instances { open = it }
                else -> AppSettings()
            }
        }
    }
}

// Shared pieces

/** A screen's header: a large title, or with [onBack] a smaller one over [sub]; [over] is a small caption above. */
@Composable
fun Bar(title: String, onBack: (() -> Unit)? = null, sub: String? = null, over: String? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = if (onBack != null) 8.dp else 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    onBack?.let { IconButton(it) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", Modifier.size(28.dp)) } }
    Column(Modifier.weight(1f)) {
        over?.let { Caps(it) }
        Text(title, fontSize = if (onBack != null) 22.sp else 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        sub?.let { Meta(it) }
    }
    actions()
}

/** A flat button: neutral and outlined, or [solid] in the text color. */
@Composable
fun Btn(text: String, icon: ImageVector? = null, solid: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.height(40.dp).alpha(if (enabled) 1f else .4f).clip(shape).background(if (solid) c.onSurface else c.surfaceContainer)
            .border(1.dp, if (solid) c.onSurface else c.outline, shape).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        val ink = if (solid) c.background else c.onSurface
        icon?.let { Icon(it, null, Modifier.size(17.dp), ink) }
        Text(text, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.size(40.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) { Icon(icon, label, Modifier.size(19.dp)) }
}

/** A pill that is filled in the text color while [selected]. */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.height(38.dp).clip(shape).background(if (selected) c.onSurface else Color.Transparent).border(1.dp, if (selected) c.onSurface else c.outline, shape)
            .selectable(selected, onClick = onClick).padding(horizontal = 14.dp),
        Alignment.CenterStart,
    ) { Text(text, color = if (selected) c.background else c.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** Options side by side in a recessed track, the selected one raised. */
@Composable
fun Segments(options: List<String>, selected: Int, onPick: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background, RoundedCornerShape(12.dp)).padding(3.dp), Arrangement.spacedBy(4.dp),
) {
    options.forEachIndexed { i, t ->
        Box(
            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(9.dp)).background(if (i == selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                .selectable(i == selected) { onPick(i) },
            Alignment.Center,
        ) { Text(t, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (i == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A raised group set off by a hairline, in place of a card. */
@Composable
fun Group(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(), content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).padding(padding), content = content)
}

@Composable
fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun Sw(on: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (on) 18.dp else 0.dp)
    Box(Modifier.size(44.dp, 26.dp).clip(CircleShape).background(if (on) On else MaterialTheme.colorScheme.outline).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(3.dp)) {
        Box(Modifier.offset(x).size(20.dp).background(Color.White, CircleShape))
    }
}

@Composable
fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { onChange(!value) }, verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), fontSize = 15.sp)
    Sw(value, onChange)
}

/** A read-only field that picks one of [options] from a menu. */
@Composable
fun <T> Pick(label: String, options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.background).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .clickable { open = true }.padding(12.dp, 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Dim(label)
                Text(options.firstOrNull { it.first == selected }?.second ?: selected?.toString() ?: "", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.UnfoldMore, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (v, t) -> DropdownMenuItem({ Text(t) }, { open = false; onPick(v) }) }
        }
    }
}

/** A small monospaced, uppercase caption over a section. */
@Composable
fun Caps(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, fontFamily = Mono, fontSize = 11.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Heading(text: String) = Caps(text, Modifier.padding(start = 4.dp, top = 16.dp))

/** Technical detail (addresses, resolutions) in a monospaced face. */
@Composable
fun Meta(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier, fontFamily = Mono, fontSize = 11.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun Dim(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Tag(source: String) {
    val omt = proto(source) == "OMT"
    Text(
        proto(source), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (omt) Color(0xFFF5C27A) else Color(0xFF9EC1FF),
        modifier = Modifier.background(if (omt) Color(0xFF3A2A12) else Color(0xFF1C2A44), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** A source's thumbnail, refreshed while shown; nothing when thumbnails are turned off. */
@Composable
fun Thumb(url: String, source: String, modifier: Modifier = Modifier, fill: Boolean = true) {
    val hub = LocalHub.current
    if (!hub.store.collectAsState().value.prefs.thumbs) return
    val img by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, url, source) {
        while (true) { value = hub.thumb(url, source) ?: value; delay(15_000) }
    }
    img?.let { Image(it, null, modifier, contentScale = if (fill) ContentScale.Crop else ContentScale.Fit) }
}

@Composable
fun Swatches(selected: Int, onPick: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Palette.forEachIndexed { i, c ->
        Box(
            Modifier.size(40.dp).clip(CircleShape).border(2.dp, if (i == selected) c else Color.Transparent, CircleShape)
                .selectable(i == selected) { onPick(i) }.padding(5.dp).background(c, CircleShape)
        )
    }
}

// DisplayCasts

@Composable
fun Instances(onOpen: (String) -> Unit) {
    val hub = LocalHub.current
    val all by hub.instances.collectAsState()
    val prefs = hub.store.collectAsState().value.prefs
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Instance?>(null) }
    val list = all.filter { prefs.showHidden || it.saved?.hidden != true }
    Column {
        Bar("DisplayCasts") { Btn("Add by IP", Icons.Default.Add) { adding = true } }
        if (list.isEmpty()) Dim("Looking for DisplayCasts on this network… Make sure this phone is on the same network, or add one by IP.", Modifier.padding(24.dp))
        LazyColumn(contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.groupBy { it.saved?.favorite == true }.toSortedMap(reverseOrder()).forEach { (fav, group) ->
                if (list.any { it.saved?.favorite == true }) item { Heading(if (fav) "Favorites" else "Others") }
                item {
                    Group {
                        group.forEachIndexed { n, i ->
                            if (n > 0) Line()
                            InstanceRow(i, onOpen = { if (i.conn?.error == "Wrong password") editing = i else onOpen(i.url) }, onEdit = { editing = i })
                        }
                    }
                }
            }
        }
    }
    if (adding) AddDialog { adding = false }
    editing?.let { EditDialog(it) { editing = null } }
}

@Composable
fun Dot(color: Color, glow: Boolean = true, size: Dp = 8.dp) = Box(
    Modifier.size(size).drawBehind { if (glow) drawCircle(color.copy(alpha = .3f), this.size.minDimension) }.background(color, CircleShape)
)

@Composable
fun InstanceRow(i: Instance, onOpen: () -> Unit, onEdit: () -> Unit) {
    val st = i.state
    val locked = i.conn?.error == "Wrong password"
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Dot(when { st != null -> On; locked -> Color(0xFFF5A524); i.conn?.error != null -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.outline }, st != null)
        Column(Modifier.weight(1f)) {
            Text(i.name + if (i.saved?.hidden == true) " (hidden)" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Meta(
                when {
                    st != null -> "${st.screens.count { it.state.visible }}/${st.screens.size} live"
                    locked -> "Password needed"
                    else -> i.conn?.error ?: "Connecting…"
                } + " · " + i.url.removePrefix("http://").removeSuffix(":8080"),
                color = if (locked) Color(0xFFD48A0C) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        st?.screens?.take(6)?.let { Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { it.forEach { d -> Screen(d.state.visible) } } }
        IconButton(onEdit) { Icon(Icons.Default.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** One display as a tiny screen: filled while live. */
@Composable
fun Screen(live: Boolean) = Box(
    Modifier.size(14.dp, 10.dp).clip(RoundedCornerShape(2.dp)).background(if (live) On else Color.Transparent)
        .border(1.dp, if (live) On else MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp))
)

@Composable
fun AddDialog(onClose: () -> Unit) {
    val hub = LocalHub.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onClose,
        title = { Text("Add by IP") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(address, { address = it }, label = { Text("Address") }, placeholder = { Text("192.168.1.20 or host:port") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(password, { password = it }, label = { Text("Password (if set)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({ busy = true; scope.launch { error = hub.add(address, password); busy = false; if (error == null) onClose() } }, enabled = !busy && address.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
fun EditDialog(i: Instance, onClose: () -> Unit) {
    val hub = LocalHub.current
    var password by remember { mutableStateOf(i.saved?.password ?: "") }
    var favorite by remember { mutableStateOf(i.saved?.favorite == true) }
    var hidden by remember { mutableStateOf(i.saved?.hidden == true) }
    AlertDialog(
        onClose,
        title = { Text(i.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Dim(i.url)
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Toggle("Favorite", favorite) { favorite = it }
                Toggle("Hide from the list", hidden) { hidden = it }
                if (i.saved != null) TextButton({ hub.forget(i.url); onClose() }) { Text(if (i.saved.manual) "Remove" else "Forget password and options", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                hub.save(i.url) { it.copy(password = password.ifEmpty { null }, favorite = favorite, hidden = hidden) }
                hub.reconnect(i.url)
                onClose()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

/** Asks before force restarting an instance's PC, from its settings or a board key. */
@Composable
fun RestartDialog(url: String, onClose: () -> Unit) {
    val hub = LocalHub.current
    AlertDialog(
        onClose,
        title = { Text("Force restart ${hub.name(url)}?") },
        text = { Text("Everything open on the PC closes without saving.") },
        confirmButton = { TextButton({ hub.act(url, "restart"); onClose() }) { Text("Restart", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

// App settings

@Composable
fun AppSettings() {
    val hub = LocalHub.current
    val store by hub.store.collectAsState()
    val p = store.prefs
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { hub.export(it) { json.encodeToString(Backup(hub.store.value.boards)) } }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { hub.import(it, hub::importBoards) } }
    val rows = PaddingValues(14.dp, 4.dp)
    Column {
        Bar("Settings")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("Appearance")
            Group(padding = rows) {
                Box(Modifier.padding(vertical = 10.dp)) { Segments(listOf("System", "Dark", "Light"), p.theme) { i -> hub.prefs { it.copy(theme = i) } } }
                if (!p.dynamic || Build.VERSION.SDK_INT < 31) {
                    Line()
                    Text("Accent", Modifier.padding(top = 14.dp, bottom = 8.dp), fontSize = 15.sp)
                    Box(Modifier.padding(bottom = 10.dp)) { Swatches(p.accent) { i -> hub.prefs { it.copy(accent = i) } } }
                }
                if (Build.VERSION.SDK_INT >= 31) { Line(); Toggle("Use wallpaper colors", p.dynamic) { v -> hub.prefs { it.copy(dynamic = v) } } }
            }
            Heading("Display")
            Group(padding = rows) {
                Toggle("Source thumbnails", p.thumbs) { v -> hub.prefs { it.copy(thumbs = v) } }
                Line(); Toggle("Show hidden DisplayCasts", p.showHidden) { v -> hub.prefs { it.copy(showHidden = v) } }
                Line(); Toggle("Vibrate on key press", p.haptics) { v -> hub.prefs { it.copy(haptics = v) } }
                Line(); Toggle("Keep the screen on", p.keepOn) { v -> hub.prefs { it.copy(keepOn = v) } }
            }
            Heading("Boards")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Export", Icons.Default.Upload) { exporter.launch("displaycast-boards.json") }
                Btn("Import", Icons.Default.Download) { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            }
            Dim("Back up your boards, or move them to another phone. Importing replaces boards with the same name.")
            Meta("DisplayCast Controller ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 16.dp))
        }
    }
}

val keyIcons: Map<String, ImageVector> = mapOf(
    "tv" to Icons.Default.Tv, "monitor" to Icons.Default.Monitor, "visibility" to Icons.Default.Visibility,
    "visibility_off" to Icons.Default.VisibilityOff, "input" to Icons.Default.Input, "grid" to Icons.Default.GridView,
    "pip" to Icons.Default.PictureInPicture, "volume" to Icons.Default.VolumeUp, "volume_off" to Icons.Default.VolumeOff,
    "play" to Icons.Default.PlayArrow, "stop" to Icons.Default.Stop, "info" to Icons.Default.Info, "videocam" to Icons.Default.Videocam,
    "camera" to Icons.Default.CameraAlt, "cast" to Icons.Default.Cast, "slideshow" to Icons.Default.Slideshow, "mic" to Icons.Default.Mic,
    "music" to Icons.Default.MusicNote, "person" to Icons.Default.Person, "groups" to Icons.Default.Groups, "star" to Icons.Default.Star,
    "favorite" to Icons.Default.Favorite, "lightbulb" to Icons.Default.Lightbulb, "bolt" to Icons.Default.Bolt, "home" to Icons.Default.Home,
    "church" to Icons.Default.Church, "schedule" to Icons.Default.Schedule,
)

fun iconFor(k: Key) = keyIcons[k.icon] ?: when (k.kind) {
    Kind.Toggle -> Icons.Default.Tv
    Kind.Show -> Icons.Default.Visibility
    Kind.Hide -> Icons.Default.VisibilityOff
    Kind.Route -> Icons.Default.Input
    Kind.Layout -> Icons.Default.GridView
    Kind.Mute -> Icons.Default.VolumeUp
    Kind.Preset -> Icons.Default.PlayArrow
    Kind.Identify -> Icons.Default.Info
    Kind.Restart -> Icons.Default.RestartAlt
}
