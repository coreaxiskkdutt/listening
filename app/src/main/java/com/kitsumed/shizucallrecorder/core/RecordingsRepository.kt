package com.kitsumed.shizucallrecorder.core

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RecordingsRepository {

    data class Recording(
        val file: File,
        val label: String,
        val timestampMillis: Long,
        val durationMillis: Long
    )

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private val stampFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
    private val stampRegex = Regex("_(\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2})\\.(ogg|wav|m4a|mp3|aac)$", RegexOption.IGNORE_CASE)

    fun notifyChanged() {
        _version.value++
    }

    fun directory(): File {
        val music = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        val dir = File(music, "CallRecordings")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun list(): List<Recording> {
        val files = directory().listFiles { f ->
            f.isFile && (f.name.endsWith(".ogg", true) || f.name.endsWith(".wav", true) ||
                f.name.endsWith(".m4a", true) || f.name.endsWith(".mp3", true) || f.name.endsWith(".aac", true))
        }
            ?: return emptyList()
        return files.map { file ->
            val stamp = stampRegex.find(file.name)?.groupValues?.getOrNull(1)
            Recording(
                file = file,
                label = stamp?.let { file.name.replace(stampRegex, "") }
                    ?: file.nameWithoutExtension,
                timestampMillis = stamp?.let { runCatching { stampFormat.parse(it)?.time }.getOrNull() }
                    ?: file.lastModified(),
                durationMillis = durationOf(file)
            )
        }.sortedByDescending { it.timestampMillis }
    }

    /** Deletes through MediaStore first, falling back to a direct File delete. */
    fun delete(context: Context, file: File): Boolean {
        val relativePath = "${Environment.DIRECTORY_MUSIC}/CallRecordings/"
        val selection =
            "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.RELATIVE_PATH}=?"
        val args = arrayOf(file.name, relativePath)
        val deleted = try {
            context.contentResolver.delete(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, selection, args)
        } catch (t: Throwable) {
            0
        }
        if (deleted == 0) runCatching { file.delete() }
        return deleted > 0 || !file.exists()
    }

    private fun durationOf(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (t: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun formatDate(millis: Long): String =
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(millis))

    fun formatTime(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

    fun formatDuration(millis: Long): String {
        val total = millis / 1000
        return "%02d:%02d".format(total / 60, total % 60)
    }
}
