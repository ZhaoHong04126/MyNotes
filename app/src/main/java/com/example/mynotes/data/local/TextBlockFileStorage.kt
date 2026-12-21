package com.example.mynotes.data.local

import android.content.Context
import android.util.Log
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ocr.SimpleJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persists each page's `List<TextBlock>` as an atomic JSON sidecar file
 * (`context.filesDir/strokes/{pageId}.text.json`) alongside `{pageId}.ink` and `{pageId}.math.json`.
 */
class TextBlockFileStorage(
    private val storageDir: File,
) : TextBlockFileStore {

    constructor(context: Context) : this(File(context.filesDir, InkFileStorage.STROKES_DIR_NAME))

    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    private fun resolveFile(pageId: String): File {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return File(storageDir, "$pageId$TEXT_FILE_EXTENSION")
    }

    override suspend fun loadTextBlocks(pageId: String): List<TextBlock> = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            val file = resolveFile(pageId)
            if (!file.exists() || file.length() == 0L) {
                return@withLock emptyList()
            }
            try {
                val json = file.readText(Charsets.UTF_8)
                TextBlockJsonCodec.decode(json, fallbackPageId = pageId)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load text blocks from ${file.absolutePath}", t)
                emptyList()
            }
        }
    }

    override suspend fun saveTextBlocks(pageId: String, blocks: List<TextBlock>) = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            val file = resolveFile(pageId)
            val json = TextBlockJsonCodec.encode(blocks)
            InkFileStorage.atomicWriteBytes(file, json.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun deleteTextBlocks(pageId: String) = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            runCatching {
                val file = resolveFile(pageId)
                file.delete()
                File("${file.absolutePath}${InkFileStorage.TMP_SUFFIX}").delete()
            }
        }
        Unit
    }

    companion object {
        private const val TAG = "TextBlockFileStorage"
        const val TEXT_FILE_EXTENSION = ".text.json"
    }
}

/**
 * Pure-Kotlin JSON serializer/deserializer for `List<TextBlock>`, safely escaping Unicode,
 * newlines, quotes, and backslashes without external JSON dependencies.
 */
internal object TextBlockJsonCodec {
    fun encode(blocks: List<TextBlock>): String {
        val sb = StringBuilder(blocks.size * 128 + 32)
        sb.append("{\"version\":1,\"blocks\":[")
        blocks.forEachIndexed { index, block ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":\"").append(escapeJson(block.id)).append("\",")
            sb.append("\"pageId\":\"").append(escapeJson(block.pageId)).append("\",")
            sb.append("\"text\":\"").append(escapeJson(block.text)).append("\",")
            sb.append("\"x\":").append(block.x).append(',')
            sb.append("\"y\":").append(block.y).append(',')
            sb.append("\"width\":").append(block.width).append(',')
            sb.append("\"height\":").append(block.height).append(',')
            sb.append("\"fontSize\":").append(block.fontSize).append(',')
            sb.append("\"color\":").append(block.color)
            if (block.colorSpans.isNotEmpty()) {
                sb.append(",\"colorSpans\":[")
                block.colorSpans.forEachIndexed { spanIndex, span ->
                    if (spanIndex > 0) sb.append(',')
                    sb.append("{\"s\":").append(span.start)
                        .append(",\"e\":").append(span.end)
                        .append(",\"c\":").append(span.colorArgb)
                        .append('}')
                }
                sb.append(']')
            }
            if (!block.groupId.isNullOrEmpty()) {
                sb.append(",\"groupId\":\"").append(escapeJson(block.groupId)).append('"')
            }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decode(jsonText: String, fallbackPageId: String): List<TextBlock> {
        val root = SimpleJsonParser(jsonText).parseObject()
        val blocksAny = root["blocks"] as? List<*> ?: return emptyList()
        return blocksAny.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val id = obj["id"] as? String ?: return@mapNotNull null
            val text = obj["text"] as? String ?: return@mapNotNull null
            val pageId = (obj["pageId"] as? String).orEmpty().ifEmpty { fallbackPageId }
            val x = (obj["x"] as? Number)?.toFloat() ?: 0f
            val y = (obj["y"] as? Number)?.toFloat() ?: 0f
            val width = (obj["width"] as? Number)?.toFloat() ?: 160f
            val height = (obj["height"] as? Number)?.toFloat() ?: 56f
            val fontSize = (obj["fontSize"] as? Number)?.toFloat() ?: 42f
            val color = (obj["color"] as? Number)?.toInt() ?: 0xFF1C1F26.toInt()
            val spansAny = obj["colorSpans"] as? List<*>
            val colorSpans = spansAny?.mapNotNull { spanEntry ->
                val spanObj = spanEntry as? Map<*, *> ?: return@mapNotNull null
                val start = (spanObj["s"] as? Number)?.toInt() ?: return@mapNotNull null
                val end = (spanObj["e"] as? Number)?.toInt() ?: return@mapNotNull null
                val spanColor = (spanObj["c"] as? Number)?.toInt() ?: return@mapNotNull null
                if (end > start) ColoredTextSpan(start, end, spanColor) else null
            }.orEmpty()
            val groupId = (obj["groupId"] as? String)?.takeIf { it.isNotEmpty() }
            TextBlock(
                id = id,
                pageId = pageId,
                text = text,
                x = x,
                y = y,
                width = width,
                height = height,
                fontSize = fontSize,
                color = color,
                colorSpans = colorSpans,
                groupId = groupId,
            )
        }
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
