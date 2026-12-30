package com.volna.player

import android.app.Application
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class Ui(val tracks: List<Track> = emptyList(), val current: Track? = null, val playing: Boolean = false,
    val pos: Long = 0, val dur: Long = 0, val volume: Float = 1f, val shuffle: Boolean = false,
    val repeat: Int = 0, val fx: Int = 0)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("volna", 0)
    val ui = MutableStateFlow(Ui(volume = prefs.getFloat("vol", 1f), fx = prefs.getInt("fx", 0)))
    private var player: MediaController? = null
    private var started = false

    fun load() {
        if (started) return
        started = true
        val app = getApplication<Application>()
        val future = MediaController.Builder(app,
            SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future.addListener({
            val p = future.get()
            player = p
            viewModelScope.launch {
                val hidden = prefs.getStringSet("hidden", emptySet())!!
                val list = withContext(Dispatchers.IO) { scanTracks(app).filter { it.id.toString() !in hidden } }
                ui.value = ui.value.copy(tracks = list)
                if (p.mediaItemCount == 0 && list.isNotEmpty()) {
                    val i = list.indexOfFirst { it.id == prefs.getLong("last", -1) }.coerceAtLeast(0)
                    p.setMediaItems(list.map { it.item() }, i, 0)
                    p.volume = ui.value.volume
                    p.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
                    p.repeatMode = prefs.getInt("repeat", 0)
                    p.prepare()
                }
                p.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = sync()
                })
                while (isActive) { sync(); delay(500) }
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private fun sync() {
        val p = player ?: return
        val track = ui.value.tracks.find { it.id.toString() == p.currentMediaItem?.mediaId }
        ui.value = ui.value.copy(current = track, playing = p.isPlaying, pos = p.currentPosition,
            dur = p.duration.coerceAtLeast(0), shuffle = p.shuffleModeEnabled, repeat = p.repeatMode)
        prefs.edit().putLong("last", track?.id ?: return).putBoolean("shuffle", p.shuffleModeEnabled)
            .putInt("repeat", p.repeatMode).apply()
    }

    fun toggle() { player?.run { if (isPlaying) pause() else { if (playbackState == Player.STATE_ENDED) seekTo(0); prepare(); play() } } }
    fun next() { player?.seekToNext() }
    fun prev() { player?.seekToPrevious() }
    fun seek(ms: Long) { player?.seekTo(ms) }
    fun shuffle() { player?.run { shuffleModeEnabled = !shuffleModeEnabled } }
    fun repeat() { player?.run { repeatMode = (repeatMode + 1) % 3 } }
    fun volume(v: Float) { player?.volume = v; ui.value = ui.value.copy(volume = v); prefs.edit().putFloat("vol", v).apply() }
    fun fx() { val n = (ui.value.fx + 1) % 5; ui.value = ui.value.copy(fx = n); prefs.edit().putInt("fx", n).apply() }
    fun play(t: Track) { player?.run { seekTo(ui.value.tracks.indexOf(t), 0); prepare(); play() } }
    fun remove(t: Track) {
        val i = ui.value.tracks.indexOf(t)
        if (i < 0) return
        val hidden = prefs.getStringSet("hidden", emptySet())!! + t.id.toString()
        prefs.edit().putStringSet("hidden", hidden).apply()
        ui.value = ui.value.copy(tracks = ui.value.tracks - t)
        player?.removeMediaItem(i)
    }
    override fun onCleared() { player?.release() }
}
