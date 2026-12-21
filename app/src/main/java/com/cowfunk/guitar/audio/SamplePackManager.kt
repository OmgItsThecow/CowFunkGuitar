package com.cowfunk.guitar.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

object SamplePackManager {
    val expectedFilenames: Set<String> = buildSet {
        for (midi in listOf(50, 53, 56, 59, 62, 65, 68, 71, 74)) add("note_$midi.wav")
        for (i in 0..3) {
            add("chuck_down_$i.wav")
            add("chuck_up_$i.wav")
        }
        for (i in 0..1) add("slide_$i.wav")
    }

    fun getCustomSamplesDir(context: Context): File =
        File(context.filesDir, "custom_samples").apply { mkdirs() }

    fun countCustomSamples(context: Context): Int =
        getCustomSamplesDir(context)
            .listFiles()
            ?.count { it.isFile && it.name in expectedFilenames }
            ?: 0

    fun importWavUris(context: Context, uris: List<Uri>): Pair<Int, Int> {
        val dir = getCustomSamplesDir(context)
        var imported = 0
        var ignored = 0
        for (uri in uris) {
            val rawName = resolveDisplayName(context, uri)?.lowercase() ?: ""
            if (rawName !in expectedFilenames) {
                ignored++
                continue
            }
            val dest = File(dir, rawName)
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } != null
            }.getOrDefault(false)
            if (ok) imported++ else ignored++
        }
        return imported to ignored
    }

    fun clearCustomSamples(context: Context) {
        getCustomSamplesDir(context).listFiles()?.forEach { it.delete() }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
