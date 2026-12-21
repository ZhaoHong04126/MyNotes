package com.example.mynotes.data.local

import android.content.Context
import android.util.Log
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.engine.ocr.SimpleJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persists each page's `List<ElementBlock>` as an atomic JSON sidecar file
 * (`context.filesDir/strokes/{pageId}.elements.json`) alongside `{pageId}.ink`,
 * `{pageId}.math.json`, and `{pageId}.text.json`.
 */
class ElementBlockFileStorage(
    private val storageDir: File,
) : ElementBlockFileStore {

    constructor(context: Context) : this(File(context.filesDir, InkFileStorage.STROKES_DIR_NAME))

    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    private fun resolveFile(pageId: String): File {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return File(storageDir, "$pageId$ELEMENTS_FILE_EXTENSION")
    }

    override suspend fun loadElementBlocks(pageId: String): List<ElementBlock> = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            val file = resolveFile(pageId)
            if (!file.exists() || file.length() == 0L) {
                return@withLock emptyList()
            }
            try {
                val json = file.readText(Charsets.UTF_8)
                ElementBlockJsonCodec.decode(json)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load element blocks from ${file.absolutePath}", t)
                emptyList()
            }
        }
    }

    override suspend fun saveElementBlocks(pageId: String, blocks: List<ElementBlock>) = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(pageId) { Mutex() }
        lock.withLock {
            val file = resolveFile(pageId)
            val json = ElementBlockJsonCodec.encode(blocks)
            InkFileStorage.atomicWriteBytes(file, json.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun deleteElementBlocks(pageId: String) = withContext(Dispatchers.IO) {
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
        private const val TAG = "ElementBlockFileStorage"
        const val ELEMENTS_FILE_EXTENSION = ".elements.json"
    }
}

/**
 * Pure-Kotlin JSON serializer/deserializer for `List<ElementBlock>`.
 */
internal object ElementBlockJsonCodec {
    fun encode(blocks: List<ElementBlock>): String {
        val sb = StringBuilder(blocks.size * 128 + 32)
        sb.append("{\"version\":1,\"blocks\":[")
        blocks.forEachIndexed { index, block ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":\"").append(escapeJsonString(block.id)).append("\",")
            sb.append("\"assetId\":\"").append(escapeJsonString(block.assetId)).append("\",")
            if (block.filePath != null) {
                sb.append("\"filePath\":\"").append(escapeJsonString(block.filePath)).append("\",")
            } else {
                sb.append("\"filePath\":null,")
            }
            if (block.presetKey != null) {
                sb.append("\"presetKey\":\"").append(escapeJsonString(block.presetKey)).append("\",")
            } else {
                sb.append("\"presetKey\":null,")
            }
            sb.append("\"x\":").append(block.x).append(',')
            sb.append("\"y\":").append(block.y).append(',')
            sb.append("\"width\":").append(block.width).append(',')
            sb.append("\"height\":").append(block.height).append(',')
            sb.append("\"rotation\":").append(block.rotation)
            if (block.attachedStrokeIndices.isNotEmpty()) {
                sb.append(",\"attachedStrokeIndices\":[")
                block.attachedStrokeIndices.forEachIndexed { i, strokeIdx ->
                    if (i > 0) sb.append(',')
                    sb.append(strokeIdx)
                }
                sb.append(']')
            }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decode(jsonText: String): List<ElementBlock> {
        val root = SimpleJsonParser(jsonText).parseObject()
        val blocksAny = root["blocks"] as? List<*> ?: return emptyList()
        return blocksAny.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val id = obj["id"] as? String ?: return@mapNotNull null
            val assetId = obj["assetId"] as? String ?: return@mapNotNull null
            val filePath = (obj["filePath"] as? String)?.takeIf { it.isNotEmpty() }
            val presetKey = (obj["presetKey"] as? String)?.takeIf { it.isNotEmpty() }
            val x = (obj["x"] as? Number)?.toFloat() ?: 0f
            val y = (obj["y"] as? Number)?.toFloat() ?: 0f
            val width = (obj["width"] as? Number)?.toFloat()?.coerceAtLeast(16f) ?: 240f
            val height = (obj["height"] as? Number)?.toFloat()?.coerceAtLeast(16f) ?: 240f
            val rotation = (obj["rotation"] as? Number)?.toFloat() ?: 0f
            val attachedRaw = obj["attachedStrokeIndices"] as? List<*>
            val attachedStrokeIndices = attachedRaw?.mapNotNull { (it as? Number)?.toInt() }
                ?.filter { it >= 0 }
                ?.distinct()
                .orEmpty()
            ElementBlock(
                id = id,
                assetId = assetId,
                filePath = filePath,
                presetKey = presetKey,
                x = x,
                y = y,
                width = width,
                height = height,
                rotation = rotation,
                attachedStrokeIndices = attachedStrokeIndices,
            )
        }
    }
}

internal fun escapeJsonString(value: String): String {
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
