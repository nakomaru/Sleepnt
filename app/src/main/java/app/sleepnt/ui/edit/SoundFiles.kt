package app.sleepnt.ui.edit

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.sleepnt.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Alarm sounds are *copied* into app-private storage when picked, instead of keeping a pointer to
 * the user's file. A content:// URI can silently lose permission (SD card removed, cloud file
 * evicted, file moved); a private copy always plays at 6 a.m.
 */
object SoundFiles {
    private const val MAX_BYTES = 60L * 1024 * 1024

    suspend fun import(ctx: Context, source: Uri): Result<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val name = ctx.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "Sound"
            val ext = name.substringAfterLast('.', "mp3").take(5)
            val dir = File(ctx.filesDir, "sounds").apply { mkdirs() }
            val out = File(dir, "${UUID.randomUUID()}.$ext")
            ctx.contentResolver.openInputStream(source)!!.use { input ->
                out.outputStream().use { o ->
                    val copied = input.copyTo(o)
                    if (copied > MAX_BYTES) { out.delete(); error("File is larger than 60 MB") }
                }
            }
            Track(uri = Uri.fromFile(out).toString(), title = name.substringBeforeLast('.'))
        }
    }

    /** Delete our private copy of a track (no-op for system ringtones). */
    fun deleteCopy(ctx: Context, track: Track) {
        val uri = Uri.parse(track.uri)
        if (uri.scheme == "file" && uri.path?.startsWith(ctx.filesDir.path) == true) File(uri.path!!).delete()
    }
}
