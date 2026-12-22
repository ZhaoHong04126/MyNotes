package com.example.mynotes.data.local

import android.content.Context
import android.util.Log
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.StockBrushes
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInputBatch
import com.example.mynotes.engine.ink.PenBrushFamilies
import com.example.mynotes.engine.ink.PenStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

/**
 * Binary per-page stroke persistence powered by `androidx.ink.storage`.
 *
 * Stores each page's `List<Stroke>` in `context.filesDir/strokes/{pageId}.ink` using a versioned
 * container around `StrokeInputBatch.encode` / `StrokeInputBatch.decode`, written atomically on
 * [Dispatchers.IO] via a `.tmp` file + fsync + atomic rename.
 */
class InkFileStorage(
    private val strokesDir: File,
) : StrokeFileStore {

    constructor(context: Context) : this(File(context.filesDir, STROKES_DIR_NAME))

    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    override fun resolveStrokeFilePath(pageId: String): String {
        if (!strokesDir.exists()) {
            strokesDir.mkdirs()
        }
        return File(strokesDir, "$pageId$FILE_EXTENSION").absolutePath
    }

    override suspend fun loadStrokes(strokeFilePath: String): List<Stroke> = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(strokeFilePath) { Mutex() }
        lock.withLock {
            val file = File(strokeFilePath)
            if (!file.exists() || file.length() == 0L) {
                return@withLock emptyList()
            }
            try {
                BufferedInputStream(FileInputStream(file)).use { bis ->
                    DataInputStream(bis).use { dis ->
                        val records = InkBinaryFrameCodec.readRecords(dis)
                        records.map { record ->
                            val family = brushFamilyFromId(record.brushFamilyId)
                            val brush = Brush.createWithColorIntArgb(
                                family = family,
                                colorIntArgb = record.colorIntArgb,
                                size = record.size,
                                epsilon = record.epsilon,
                            )
                            val inputs = StrokeInputBatch.decode(ByteArrayInputStream(record.encodedInputs))
                            Stroke(brush = brush, inputs = inputs)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to deserialize ink file: $strokeFilePath", t)
                emptyList()
            }
        }
    }

    override suspend fun saveStrokes(strokeFilePath: String, strokes: List<Stroke>) = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(strokeFilePath) { Mutex() }
        lock.withLock {
            val targetFile = File(strokeFilePath)
            targetFile.parentFile?.mkdirs()

            val records = strokes.map { stroke ->
                val encodedInputs = ByteArrayOutputStream().use { outputStream ->
                    stroke.inputs.encode(outputStream)
                    outputStream.toByteArray()
                }
                StrokeBinaryRecord(
                    brushFamilyId = brushFamilyToId(stroke.brush.family),
                    colorIntArgb = stroke.brush.colorIntArgb,
                    size = stroke.brush.size,
                    epsilon = stroke.brush.epsilon,
                    encodedInputs = encodedInputs,
                )
            }

            val payload = ByteArrayOutputStream().use { outputStream ->
                DataOutputStream(outputStream).use { dos ->
                    InkBinaryFrameCodec.writeRecords(dos, records)
                }
                outputStream.toByteArray()
            }

            atomicWriteBytes(targetFile, payload)
        }
    }

    override suspend fun deleteStrokes(strokeFilePath: String) = withContext(Dispatchers.IO) {
        val lock = fileLocks.computeIfAbsent(strokeFilePath) { Mutex() }
        lock.withLock {
            runCatching {
                File(strokeFilePath).delete()
                File("$strokeFilePath$TMP_SUFFIX").delete()
            }
        }
        Unit
    }

    companion object {
        private const val TAG = "InkFileStorage"
        const val STROKES_DIR_NAME = "strokes"
        const val FILE_EXTENSION = ".ink"
        const val TMP_SUFFIX = ".tmp"

        const val FAMILY_PRESSURE_PEN: Byte = PenStyle.STORAGE_ID_FOUNTAIN
        const val FAMILY_HIGHLIGHTER: Byte = 1
        const val FAMILY_MARKER: Byte = PenStyle.STORAGE_ID_BALLPOINT
        const val FAMILY_CALLIGRAPHY: Byte = PenStyle.STORAGE_ID_CALLIGRAPHY
        const val FAMILY_PENCIL: Byte = PenStyle.STORAGE_ID_PENCIL
        const val FAMILY_BRUSH: Byte = PenStyle.STORAGE_ID_BRUSH

        internal fun brushFamilyToId(family: BrushFamily): Byte = when {
            family == StockBrushes.highlighter() -> FAMILY_HIGHLIGHTER
            else -> PenBrushFamilies.styleForFamily(family)?.storageFamilyId ?: FAMILY_PRESSURE_PEN
        }

        internal fun brushFamilyFromId(id: Byte): BrushFamily = when (id) {
            FAMILY_HIGHLIGHTER -> StockBrushes.highlighter()
            else -> {
                val style = PenStyle.fromStorageFamilyId(id) ?: PenStyle.FOUNTAIN
                PenBrushFamilies.familyFor(style)
            }
        }

        /**
         * Writes [bytes] to a sibling `.tmp` file, calls `fd.sync()`, and atomically replaces
         * [targetFile] so power loss or process death cannot corrupt persisted stroke files.
         */
        internal fun atomicWriteBytes(targetFile: File, bytes: ByteArray) {
            targetFile.parentFile?.mkdirs()
            val tempFile = File(targetFile.parentFile, "${targetFile.name}$TMP_SUFFIX")
            try {
                FileOutputStream(tempFile).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    fos.fd.sync()
                }
                try {
                    Files.move(
                        tempFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        tempFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                throw t
            }
        }
    }
}

/**
 * Pure-Kotlin binary record representation for framing encoded `StrokeInputBatch` payloads
 * alongside brush metadata.
 */
internal data class StrokeBinaryRecord(
    val brushFamilyId: Byte,
    val colorIntArgb: Int,
    val size: Float,
    val epsilon: Float,
    val encodedInputs: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StrokeBinaryRecord) return false
        return brushFamilyId == other.brushFamilyId &&
            colorIntArgb == other.colorIntArgb &&
            size == other.size &&
            epsilon == other.epsilon &&
            encodedInputs.contentEquals(other.encodedInputs)
    }

    override fun hashCode(): Int {
        var result = brushFamilyId.toInt()
        result = 31 * result + colorIntArgb
        result = 31 * result + size.hashCode()
        result = 31 * result + epsilon.hashCode()
        result = 31 * result + encodedInputs.contentHashCode()
        return result
    }
}

/**
 * Versioned binary framing codec (`"MYNK"` magic + format version + count + stroke records).
 * Pure JVM-testable without native Android dependencies.
 */
internal object InkBinaryFrameCodec {
    private const val MAGIC = 0x4D594E4B // "MYNK"
    private const val FORMAT_VERSION = 1

    fun writeRecords(dos: DataOutputStream, records: List<StrokeBinaryRecord>) {
        dos.writeInt(MAGIC)
        dos.writeInt(FORMAT_VERSION)
        dos.writeInt(records.size)
        for ([brushFamilyId, colorIntArgb, size, epsilon, encodedInputs] in records) {
            dos.writeByte(brushFamilyId.toInt())
            dos.writeInt(colorIntArgb)
            dos.writeFloat(size)
            dos.writeFloat(epsilon)
            dos.writeInt(encodedInputs.size)
            dos.write(encodedInputs)
        }
        dos.flush()
    }

    fun readRecords(dis: DataInputStream): List<StrokeBinaryRecord> {
        val magic = dis.readInt()
        require(magic == MAGIC) { "Invalid ink file magic: 0x${magic.toString(16)}" }
        val version = dis.readInt()
        require(version == FORMAT_VERSION) { "Unsupported ink file version: $version" }
        val count = dis.readInt()
        require(count >= 0) { "Invalid stroke count: $count" }

        val records = ArrayList<StrokeBinaryRecord>(count)
        repeat(count) {
            val familyId = dis.readByte()
            val colorArgb = dis.readInt()
            val size = dis.readFloat()
            val epsilon = dis.readFloat()
            val payloadLength = dis.readInt()
            require(payloadLength >= 0) { "Invalid stroke payload length: $payloadLength" }
            val payload = ByteArray(payloadLength)
            dis.readFully(payload)
            records.add(
                StrokeBinaryRecord(
                    brushFamilyId = familyId,
                    colorIntArgb = colorArgb,
                    size = size,
                    epsilon = epsilon,
                    encodedInputs = payload,
                ),
            )
        }
        return records
    }
}
