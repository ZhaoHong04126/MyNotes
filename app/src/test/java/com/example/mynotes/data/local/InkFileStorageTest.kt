package com.example.mynotes.data.local

import com.example.mynotes.domain.model.PageTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

class InkFileStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun binaryFrameCodecRoundTripsStrokeRecordsAccurately() {
        val original = listOf(
            StrokeBinaryRecord(
                brushFamilyId = InkFileStorage.FAMILY_PRESSURE_PEN,
                colorIntArgb = 0xFF1C1F26.toInt(),
                size = 4.0f,
                epsilon = 0.05f,
                encodedInputs = byteArrayOf(1, 2, 3, 4, 5, 6),
            ),
            StrokeBinaryRecord(
                brushFamilyId = InkFileStorage.FAMILY_HIGHLIGHTER,
                colorIntArgb = 0x59F9A825,
                size = 26f,
                epsilon = 0.05f,
                encodedInputs = byteArrayOf(10, 20, 30, 40),
            ),
            StrokeBinaryRecord(
                brushFamilyId = InkFileStorage.FAMILY_MARKER,
                colorIntArgb = 0xFF1565C0.toInt(),
                size = 3.0f,
                epsilon = 0.05f,
                encodedInputs = byteArrayOf(7, 8, 9),
            ),
            StrokeBinaryRecord(
                brushFamilyId = InkFileStorage.FAMILY_CALLIGRAPHY,
                colorIntArgb = 0xFF1A1C1E.toInt(),
                size = 6.0f,
                epsilon = 0.05f,
                encodedInputs = byteArrayOf(11, 12, 13, 14),
            ),
            StrokeBinaryRecord(
                brushFamilyId = InkFileStorage.FAMILY_PENCIL,
                colorIntArgb = 0xB81A1C1E.toInt(),
                size = 5.0f,
                epsilon = 0.05f,
                encodedInputs = byteArrayOf(21, 22, 23),
            ),
            StrokeBinaryRecord(
                brushFamilyId = InkFileStorage.FAMILY_BRUSH,
                colorIntArgb = 0xFFC62828.toInt(),
                size = 10.0f,
                epsilon = 0.05f,
                encodedInputs = byteArrayOf(31, 32, 33, 34, 35),
            ),
        )

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { dos ->
                InkBinaryFrameCodec.writeRecords(dos, original)
            }
            baos.toByteArray()
        }

        val decoded = DataInputStream(ByteArrayInputStream(bytes)).use { dis ->
            InkBinaryFrameCodec.readRecords(dis)
        }

        assertEquals(original, decoded)
    }

    @Test
    fun binaryFrameCodecHandlesEmptyStrokeList() {
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { dos ->
                InkBinaryFrameCodec.writeRecords(dos, emptyList())
            }
            baos.toByteArray()
        }

        val decoded = DataInputStream(ByteArrayInputStream(bytes)).use { dis ->
            InkBinaryFrameCodec.readRecords(dis)
        }

        assertTrue(decoded.isEmpty())
    }

    @Test
    fun atomicWriteReplacesTargetWithoutLeavingTempFiles() {
        val dir = tempFolder.newFolder("strokes")
        val target = File(dir, "page-1.ink")
        val firstPayload = "v1-stroke-data".toByteArray()
        val secondPayload = "v2-updated-stroke-data".toByteArray()

        InkFileStorage.atomicWriteBytes(target, firstPayload)
        assertTrue(target.exists())
        assertEquals("v1-stroke-data", target.readText())
        assertFalse(File(dir, "page-1.ink.tmp").exists())

        InkFileStorage.atomicWriteBytes(target, secondPayload)
        assertEquals("v2-updated-stroke-data", target.readText())
        assertFalse(File(dir, "page-1.ink.tmp").exists())
    }

    @Test
    fun roomConvertersRoundTripPageTemplatesAndFallbackSafely() {
        val converters = AppDatabaseConverters()
        for (template in PageTemplate.entries) {
            val raw = converters.fromPageTemplate(template)
            assertEquals(template, converters.toPageTemplate(raw))
        }
        assertEquals(PageTemplate.BLANK, converters.toPageTemplate("UNKNOWN_FUTURE_VALUE"))
    }
}
