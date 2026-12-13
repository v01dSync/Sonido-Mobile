package com.sonido.mobile.platform

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File

object LocalMediaScanner {

    private val SUPPORTED_EXTS = setOf("mp3", "flac", "wav", "ogg", "m4a", "aac", "opus")

    fun queryDeviceAudioPaths(context: Context): List<String> {
        val paths = mutableListOf<String>()
        val projection = arrayOf(MediaStore.Audio.Media.DATA)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (dataIdx >= 0) {
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(dataIdx) ?: continue
                        val file = File(path)
                        if (file.isFile && file.extension.lowercase() in SUPPORTED_EXTS) {
                            paths.add(path)
                        }
                    }
                }
            }
        }
        return paths
    }

    fun readTextFromUri(context: Context, uri: Uri): Pair<String?, String>? {
        val name = queryDisplayName(context, uri)
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull() ?: return null
        return name to text
    }

    fun copyAudioUriToLocalCache(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.path
        val name = queryDisplayName(context, uri) ?: "imported_${System.currentTimeMillis()}.mp3"
        val dir = File(context.filesDir, "imported_audio").apply { mkdirs() }
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dest = File(dir, safeName)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            if (dest.isFile && dest.length() > 0) dest.absolutePath else null
        }.getOrNull()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }
}
