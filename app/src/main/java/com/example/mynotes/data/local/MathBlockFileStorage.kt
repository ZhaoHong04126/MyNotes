package com.example.mynotes.data.local

import android.content.Context
import android.util.Log
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.engine.ocr.SimpleJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persists each page's `List<MathBlock>` as an atomic JSON sidecar file
 * (`context.filesDir/strokes/{pageId}.math.json`) alongside `{pageId}.ink`.
 */
class MathBlockFileStorage(
    private val storageDir: File,
) : MathBlockFileStore {

    constructor(context: Context) : this(File(context.filesDir, InkFileStorage.STROKES_DIR_NAME))

    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    private fun resolveFile(pageId: String): File {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return File(storageDir, "$pageId$MATH_FILE_EXTENSION")
    }

    override suspend fun loadMathBlocks(pageId: String): List<MathBlock> = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            val file = resolveFile(pageId)
            if (!file.exists() || file.length() == 0L) {
                return@withLock emptyList()
            }
            try {
                val json = file.readText(Charsets.UTF_8)
                MathBlockJsonCodec.decode(json, fallbackPageId = pageId)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load math blocks from ${file.absolutePath}", t)
                emptyList()
            }
        }
    }

    override suspend fun saveMathBlocks(pageId: String, blocks: List<MathBlock>) = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            val file = resolveFile(pageId)
            val json = MathBlockJsonCodec.encode(blocks)
            InkFileStorage.atomicWriteBytes(file, json.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun deleteMathBlocks(pageId: String) = withContext(Dispatchers.IO) {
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
        private const val TAG = "MathBlockFileStorage"
        const val MATH_FILE_EXTENSION = ".math.json"
    }
}

/**
 * Pure-Kotlin JSON serializer/deserializer for `List<MathBlock>`, safely escaping LaTeX
 * backslashes and special characters without external JSON dependencies.
 */
internal object MathBlockJsonCodec {
    fun encode(blocks: List<MathBlock>): String {
        val sb = StringBuilder(blocks.size * 128 + 32)
        sb.append("{\"version\":1,\"blocks\":[")
        blocks.forEachIndexed { index, block ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":\"").append(escapeJson(block.id)).append("\",")
            sb.append("\"pageId\":\"").append(escapeJson(block.pageId)).append("\",")
            sb.append("\"latex\":\"").append(escapeJson(block.latex)).append("\",")
            sb.append("\"x\":").append(block.x).append(',')
            sb.append("\"y\":").append(block.y).append(',')
            sb.append("\"width\":").append(block.width).append(',')
            sb.append("\"height\":").append(block.height).append(',')
            sb.append("\"fontSize\":").append(block.fontSize).append(',')
            sb.append("\"textColorArgb\":").append(block.textColorArgb)
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decode(jsonText: String, fallbackPageId: String): List<MathBlock> {
        val root = SimpleJsonParser(jsonText).parseObject()
        val blocksAny = root["blocks"] as? List<*> ?: return emptyList()
        return blocksAny.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val id = obj["id"] as? String ?: return@mapNotNull null
            val latex = obj["latex"] as? String ?: return@mapNotNull null
            val pageId = (obj["pageId"] as? String).orEmpty().ifEmpty { fallbackPageId }
            val x = (obj["x"] as? Number)?.toFloat() ?: 0f
            val y = (obj["y"] as? Number)?.toFloat() ?: 0f
            val width = (obj["width"] as? Number)?.toFloat() ?: 160f
            val height = (obj["height"] as? Number)?.toFloat() ?: 80f
            val fontSize = (obj["fontSize"] as? Number)?.toFloat() ?: 56f
            val textColorArgb = (obj["textColorArgb"] as? Number)?.toInt()
                ?: (obj["colorArgb"] as? Number)?.toInt()
                ?: 0xFF1C1F26.toInt()
            MathBlock(
                id = id,
                pageId = pageId,
                latex = latex,
                x = x,
                y = y,
                width = width,
                height = height,
                fontSize = fontSize,
                textColorArgb = textColorArgb,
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
