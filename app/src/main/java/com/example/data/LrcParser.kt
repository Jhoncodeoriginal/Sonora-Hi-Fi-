package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.AudioTrack
import com.example.model.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Automatic local .lrc file resolver and synchronized timestamp parser.
 * Supports [mm:ss.xx], [mm:ss.xxx], [mm:ss], and multi-timestamp lines like [00:12.00][01:02.00]Chorus.
 */
object LrcParser {

    private val TIME_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    suspend fun loadLyricsForTrack(context: Context, track: AudioTrack): List<LyricLine> =
        withContext(Dispatchers.IO) {
            // 1. Check user-linked custom LRC URI first
            track.customLrcUri?.let { uriStr ->
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uriStr))?.bufferedReader()?.use {
                        parse(it.readText())
                    }
                }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
            }

            // 2. Automatically search for a sidecar .lrc file next to the local audio file
            if (track.filePath.isNotBlank()) {
                val audioFile = File(track.filePath)
                val parent = audioFile.parentFile
                val baseName = audioFile.nameWithoutExtension
                if (parent != null && baseName.isNotBlank()) {
                    val candidates = listOf(
                        File(parent, "$baseName.lrc"),
                        File(parent, "$baseName.LRC"),
                        File(parent, "${track.title}.lrc")
                    )
                    for (candidate in candidates) {
                        if (candidate.exists() && candidate.canRead()) {
                            val parsed = runCatching { parse(candidate.readText()) }.getOrNull()
                            if (!parsed.isNullOrEmpty()) return@withContext parsed
                        }
                    }
                }
            }

            emptyList()
        }

    fun parse(rawContent: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        var offsetMs = 0L

        rawContent.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            // Check [offset:+/-ms] tag
            if (line.startsWith("[offset:", ignoreCase = true) && line.endsWith("]")) {
                offsetMs = line.substring(8, line.length - 1).trim().toLongOrNull() ?: 0L
                return@forEach
            }

            val matches = TIME_TAG_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val text = line.replace(TIME_TAG_REGEX, "").trim()
            if (text.isEmpty()) return@forEach

            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fractionRaw = match.groupValues[3]
                val fractionMs = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fractionRaw.take(3).toLongOrNull() ?: 0L
                }
                val timestampMs = (minutes * 60_000L + seconds * 1_000L + fractionMs + offsetMs)
                    .coerceAtLeast(0L)
                result.add(LyricLine(timeMs = timestampMs, text = text))
            }
        }

        return result.sortedBy { it.timeMs }
    }

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var activeIdx = -1
        for (i in lines.indices) {
            if (positionMs >= lines[i].timeMs) {
                activeIdx = i
            } else {
                break
            }
        }
        return activeIdx
    }
}
