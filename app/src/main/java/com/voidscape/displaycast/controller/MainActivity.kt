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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalHub = staticCompositionLocalOf<Hub> { error("No hub") }
val Palette = listOf(0xFF2563EB, 0xFF10B981, 0xFFEF4444, 0xFFF59E0B, 0xFF8B5CF6, 0xFFEC4899, 0xFF14B8A6, 0xFF6366F1, 0xFFEAB308, 0xFF475569).map(::Color)
val On = Color(0xFF10B981)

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
    val accent = Palette[prefs.accent]
    val scheme = when {
        prefs.dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(
            primary = accent, onPrimary = Color.White, background = Color(0xFF0E1013), surface = Color(0xFF0E1013),
            surfaceContainerLowest = Color(0xFF0B0D10), surfaceContainerLow = Color(0xFF13161A), surfaceContainer = Color(0xFF171A1F),
            surfaceContainerHigh = Color(0xFF1C2026), surfaceContainerHighest = Color(0xFF22262D), outlineVariant = Color(0xFF2F343D),
        )
        else -> lightColorScheme(primary = accent, onPrimary = Color.White)
    }
    val view = LocalView.current
    SideEffect { view.keepScreenOn = prefs.keepOn }
    MaterialTheme(scheme) { Surface { Main() } }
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
            if (open == null) NavigationBar {
                listOf("Boards" to Icons.Default.GridView, "DisplayCasts" to Icons.Default.Tv, "Settings" to Icons.Default.Settings)
                    .forEachIndexed { i, (t, icon) -> NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(t) }) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { onBack?.let { IconButton(it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } } },
    actions = actions,
    windowInsets = WindowInsets(0),
)

@Composable
fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f))
    Switch(value, onChange)
}

/** A read-only field that picks one of [options] from a menu. */
@Composable
fun <T> Pick(label: String, options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            options.firstOrNull { it.first == selected }?.second ?: selected?.toString() ?: "", {}, Modifier.fillMaxWidth(),
            readOnly = true, singleLine = true, label = { Text(label) }, trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        Box(Modifier.matchParentSize().clickable { open = true })
        DropdownMenu(open, { open = false }) {
            options.forEach { (v, t) -> DropdownMenuItem({ Text(t) }, { open = false; onPick(v) }) }
        }
    }
}

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))

@Composable
fun Dim(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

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
fun Swatches(selected: Int, onPick: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Palette.forEachIndexed { i, c ->
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(c)
                .border(if (i == selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape).clickable { onPick(i) }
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
        Bar("DisplayCasts") { IconButton({ adding = true }) { Icon(Icons.Default.Add, "Add by IP") } }
        if (list.isEmpty()) Dim("Looking for DisplayCasts on this network… Make sure this phone is on the same network, or add one by IP with +.", Modifier.padding(24.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.url }) { i ->
                InstanceRow(i, onOpen = { if (i.conn?.error == "Wrong password") editing = i else onOpen(i.url) }, onEdit = { editing = i })
            }
        }
    }
    if (adding) AddDialog { adding = false }
    editing?.let { EditDialog(it) { editing = null } }
}

@Composable
fun InstanceRow(i: Instance, onOpen: () -> Unit, onEdit: () -> Unit) {
    val hub = LocalHub.current
    val st = i.state
    Card(onOpen, Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(if (st != null) On else if (i.conn?.error != null) Color(0xFFEF4444) else Color.Gray, CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(i.name + if (i.saved?.hidden == true) " (hidden)" else "", style = MaterialTheme.typography.titleMedium)
                Dim(
                    when {
                        st != null -> "${st.screens.count { it.state.visible }} of ${st.screens.size} displays live"
                        i.conn?.error != null -> i.conn.error
                        else -> "Connecting…"
                    } + " · " + i.url.removePrefix("http://")
                )
            }
            IconButton({ hub.save(i.url) { it.copy(favorite = !it.favorite) } }) {
                Icon(if (i.saved?.favorite == true) Icons.Default.Star else Icons.Default.StarBorder, "Favorite")
            }
            IconButton(onEdit) { Icon(Icons.Default.MoreVert, "Options") }
        }
    }
}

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
    Column {
        Bar("Settings")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("Appearance")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("System", "Dark", "Light").forEachIndexed { i, t ->
                    SegmentedButton(p.theme == i, { hub.prefs { it.copy(theme = i) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(t) }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) Toggle("Use wallpaper colors", p.dynamic) { v -> hub.prefs { it.copy(dynamic = v) } }
            if (!p.dynamic || Build.VERSION.SDK_INT < 31) {
                Dim("Accent color")
                Swatches(p.accent) { i -> hub.prefs { it.copy(accent = i) } }
            }
            Toggle("Show source thumbnails", p.thumbs) { v -> hub.prefs { it.copy(thumbs = v) } }
            Toggle("Show hidden DisplayCasts", p.showHidden) { v -> hub.prefs { it.copy(showHidden = v) } }
            Heading("Behavior")
            Toggle("Vibrate on key press", p.haptics) { v -> hub.prefs { it.copy(haptics = v) } }
            Toggle("Keep the screen on", p.keepOn) { v -> hub.prefs { it.copy(keepOn = v) } }
            Heading("Boards")
            Dim("Back up your boards, or move them to another phone. Importing replaces boards with the same name.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ exporter.launch("displaycast-boards.json") }) { Text("Export") }
                OutlinedButton({ importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Import") }
            }
            Dim("DisplayCast Controller ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 16.dp))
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
}
