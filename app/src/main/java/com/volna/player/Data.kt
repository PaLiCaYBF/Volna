package com.volna.player

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Track(val id: Long, val title: String, val artist: String, val album: String, val albumId: Long) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val hue get() = (title.hashCode() and 0x7fffffff) % 360
    // Метаданные нужны для уведомления, локскрина и AOD
    fun item() = MediaItem.Builder().setMediaId(id.toString()).setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
            .setArtworkUri(ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId))
            .build()).build()
}

// Все аудиофайлы из MediaStore (все папки)
fun scanTracks(c: Context): List<Track> {
    val list = mutableListOf<Track>()
    val cols = arrayOf("_id", "title", "artist", "album", "album_id")
    c.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
        "duration > 5000", null, "title COLLATE NOCASE")?.use {
        while (it.moveToNext()) list += Track(it.getLong(0), it.getString(1) ?: "Без названия",
            it.getString(2) ?: "Неизвестен", it.getString(3) ?: "", it.getLong(4))
    }
    return list
}

// Встроенная обложка из тегов
fun loadCover(c: Context, t: Track): Bitmap? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(c, t.uri)
        r.embeddedPicture?.let {
            BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = 2 })
        }
    } catch (e: Exception) { null } finally { r.release() }
}
