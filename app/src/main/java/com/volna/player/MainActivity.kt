package com.volna.player

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color.TRANSPARENT
import android.os.Build
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(TRANSPARENT), SystemBarStyle.dark(TRANSPARENT))
        setContent {
            MaterialTheme(darkColorScheme(primary = Color.hsl(265f, 0.85f, 0.65f), background = Color(0xFF0B0B14),
                surface = Color(0xFF0B0B14))) { App(vm) }
        }
    }
}

@Composable
fun App(vm: PlayerViewModel) {
    val context = LocalContext.current
    val audio = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun allowed() = context.checkSelfPermission(audio) == PackageManager.PERMISSION_GRANTED
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (allowed()) vm.load() }
    fun request() = ask.launch(if (Build.VERSION.SDK_INT >= 33)
        arrayOf(audio, Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(audio, Manifest.permission.RECORD_AUDIO))
    LaunchedEffect(Unit) { request() }

    val s by vm.ui.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    val track = s.current
    val cover by produceState<ImageBitmap?>(null, track?.id) {
        value = null
        value = track?.let { withContext(Dispatchers.IO) { loadCover(context, it)?.asImageBitmap() } }
    }
    val fallback = Color.hsl((track?.hue ?: 265).toFloat(), 0.7f, 0.55f)
    // Цвет из обложки через Palette
    val target = remember(cover, fallback) {
        cover?.let { Color(Palette.from(it.asAndroidBitmap()).generate().getVibrantColor(fallback.toArgb())) } ?: fallback
    }
    val accent by animateColorAsState(target, tween(1000), label = "accent")

    Scaffold(bottomBar = {
        NavigationBar(containerColor = Color(0x10FFFFFF)) {
            listOf("Плеер" to Icons.Default.MusicNote, "Плейлист" to Icons.Default.QueueMusic).forEachIndexed { i, (name, icon) ->
                NavigationBarItem(tab == i, { tab = i }, { Icon(icon, name) }, label = { Text(name) })
            }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.35f), Color(0xFF0B0B14))))
            .padding(pad).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Волна", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                Btn(Icons.Default.AutoAwesome, "Эффект") { vm.fx() }
            }
            if (!allowed()) Button({ request() }) { Text("Разрешить доступ к музыке") }
            if (tab == 0) Player(vm, s, cover, accent) else Playlist(vm, s) { tab = 0 }
        }
    }
}

@Composable
fun Btn(icon: ImageVector, name: String, tint: Color = Color.White, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, name, Modifier.size(32.dp), tint) }
}

fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun ColumnScope.Player(vm: PlayerViewModel, s: Ui, cover: ImageBitmap?, accent: Color) {
    val sound = rememberSound(s.playing)
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(s.playing) {
        var last = 0L
        while (s.playing) withFrameNanos { if (last != 0L) angle = (angle + (it - last) / 1e9f * 12) % 360; last = it }
    }
    Box(Modifier.weight(1f).fillMaxWidth().clickable { vm.fx() }, Alignment.Center) {
        Fx(sound, s.fx, accent, Modifier.fillMaxSize())
        Box(Modifier.fillMaxWidth(0.55f).aspectRatio(1f)
            .graphicsLayer { val k = 1f + (sound.bass * 0.14f).coerceAtMost(0.07f); scaleX = k; scaleY = k }
            .clip(CircleShape).clickable { vm.toggle() }, Alignment.Center) {
            Box(Modifier.fillMaxSize().rotate(angle), Alignment.Center) {
                if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else {
                    Box(Modifier.fillMaxSize().background(Brush.sweepGradient(listOf(accent, Color(0xFF151525), accent))))
                    Text(s.current?.title?.take(1) ?: "♪", fontSize = 72.sp)
                }
            }
            Icon(if (s.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, Modifier.size(56.dp), Color(0xCCFFFFFF))
        }
    }
    Text(s.current?.title ?: "Нет треков", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 20.sp)
    Text(s.current?.artist ?: "", color = Color.Gray, maxLines = 1)
    var drag by remember { mutableStateOf<Float?>(null) }
    Slider(drag ?: s.pos.toFloat(), { drag = it }, valueRange = 0f..s.dur.coerceAtLeast(1).toFloat(),
        onValueChangeFinished = { drag?.let { vm.seek(it.toLong()) }; drag = null })
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(time(s.pos)); Text(time(s.dur)) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        Btn(Icons.Default.Shuffle, "Перемешать", if (s.shuffle) accent else Color.Gray) { vm.shuffle() }
        Btn(Icons.Default.SkipPrevious, "Назад") { vm.prev() }
        Btn(if (s.playing) Icons.Default.PauseCircle else Icons.Default.PlayCircle, "Пуск") { vm.toggle() }
        Btn(Icons.Default.SkipNext, "Вперёд") { vm.next() }
        Btn(if (s.repeat == 1) Icons.Default.RepeatOne else Icons.Default.Repeat, "Повтор",
            if (s.repeat == 0) Color.Gray else accent) { vm.repeat() }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.VolumeUp, null)
        Slider(s.volume, { vm.volume(it) }, Modifier.padding(start = 8.dp))
    }
}

@Composable
fun ColumnScope.Playlist(vm: PlayerViewModel, s: Ui, open: () -> Unit) {
    var query by remember { mutableStateOf("") }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Поиск") }, singleLine = true)
    val list = s.tracks.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
    LazyColumn(Modifier.weight(1f)) {
        items(list, key = { it.id }) { t ->
            Row(Modifier.fillMaxWidth().clickable { vm.play(t); open() }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.hsl(t.hue.toFloat(), 0.6f, 0.4f)), Alignment.Center) {
                    Text(t.title.take(1))
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.title, maxLines = 1, color = if (t == s.current) MaterialTheme.colorScheme.primary else Color.White)
                    Text(t.artist, maxLines = 1, color = Color.Gray, fontSize = 13.sp)
                }
                Btn(Icons.Default.Delete, "Убрать", Color.Gray) { vm.remove(t) }
            }
        }
    }
}
