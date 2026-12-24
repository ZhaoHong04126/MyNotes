package com.example.mynotes.data.local

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class LocalBackupManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun manifestCodecRoundTripsAccurately() {
        val original = BackupManifest(
            schemaVersion = AppDatabase.SCHEMA_VERSION,
            appVersion = "0.36.0",
            createdAtMillis = 1_798_097_154_000L,
        )

        val encoded = BackupManifestCodec.encode(original)
        val decoded = BackupManifestCodec.decode(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun manifestCodecRejectsMissingOrInvalidFields() {
        val invalidPayloads = listOf(
            "{}",
            """{"schemaVersion":0,"appVersion":"0.36.0","createdAtMillis":123}""",
            """{"schemaVersion":4,"appVersion":"","createdAtMillis":123}""",
            """{"schemaVersion":4,"appVersion":"0.36.0"}""",
            """{"schemaVersion":4,"appVersion":"0.36.0","createdAtMillis":-1}""",
        )

        for (payload in invalidPayloads) {
            try {
                BackupManifestCodec.decode(payload)
                fail("Expected exception for invalid manifest payload: $payload")
            } catch (_: Exception) {
                // Expected validation failure
            }
        }
    }

    @Test
    fun suggestBackupFileNameMatchesExpectedPattern() {
        val manager = createManager(tempFolder.newFolder("naming"))
        val fileName = manager.suggestBackupFileName(1_798_097_154_000L)

        assertTrue(
            "Unexpected backup filename: $fileName",
            Regex("""^MyNotes_Backup_\d{8}_\d{4}\.zip$""").matches(fileName),
        )
    }

    @Test
    fun createBackupPacksExpectedFilesInvokesCheckpointAndExcludesThumbnails() = runTest {
        val envRoot = tempFolder.newFolder("backup_create")
        val filesDir = File(envRoot, "files").apply { mkdirs() }
        val dbDir = File(envRoot, "databases").apply { mkdirs() }
        val dbFile = File(dbDir, AppDatabase.DATABASE_NAME).apply {
            writeText("sqlite-main-db-content")
        }

        // Strokes (all sidecar types + a stray .tmp that should be ignored)
        val strokesDir = File(filesDir, "strokes").apply { mkdirs() }
        File(strokesDir, "p1.ink").writeText("ink-bytes")
        File(strokesDir, "p1.math.json").writeText("[]")
        File(strokesDir, "p1.text.json").writeText("[]")
        File(strokesDir, "p1.elements.json").writeText("[]")
        File(strokesDir, "p1.ink.tmp").writeText("temp")

        // Elements
        val elementsDir = File(filesDir, "elements").apply { mkdirs() }
        File(elementsDir, "custom_elements.json").writeText("{}")
        File(elementsDir, "sticker.png").writeText("png-bytes")

        // PDFs
        val pdfsDir = File(filesDir, "pdfs").apply { mkdirs() }
        File(pdfsDir, "lecture1.pdf").writeText("pdf-bytes")

        // Thumbnails (MUST be excluded)
        val thumbnailsDir = File(filesDir, "thumbnails").apply { mkdirs() }
        File(thumbnailsDir, "notebook_n1.png").writeText("thumb-bytes")

        var checkpointCount = 0
        val manager = createManager(
            root = envRoot,
            onCheckpoint = { checkpointCount++ },
        )

        val zipBytes = ByteArrayOutputStream().use { baos ->
            val manifest = manager.createBackupToStream(baos)
            assertEquals(AppDatabase.SCHEMA_VERSION, manifest.schemaVersion)
            assertEquals("0.36.0", manifest.appVersion)
            baos.toByteArray()
        }

        assertEquals(1, checkpointCount)

        val entryNames = readZipEntryNames(zipBytes)
        assertTrue("backup_manifest.json" in entryNames)
        assertTrue("database/mynotes.db" in entryNames)
        assertTrue("files/strokes/p1.ink" in entryNames)
        assertTrue("files/strokes/p1.math.json" in entryNames)
        assertTrue("files/strokes/p1.text.json" in entryNames)
        assertTrue("files/strokes/p1.elements.json" in entryNames)
        assertTrue("files/elements/custom_elements.json" in entryNames)
        assertTrue("files/elements/sticker.png" in entryNames)
        assertTrue("files/pdfs/lecture1.pdf" in entryNames)

        assertFalse(entryNames.any { it.contains("thumbnails") })
        assertFalse(entryNames.any { it.endsWith(".tmp") })
        assertTrue(dbFile.exists())
    }

    @Test
    fun restoreBackupReplacesDatabaseAndFilesAndClearsThumbnails() = runTest {
        val sourceRoot = tempFolder.newFolder("restore_source")
        val sourceFiles = File(sourceRoot, "files").apply { mkdirs() }
        File(sourceRoot, "databases/${AppDatabase.DATABASE_NAME}").apply {
            parentFile?.mkdirs()
            writeText("restored-db")
        }
        File(sourceFiles, "strokes/restored.ink").apply {
            parentFile?.mkdirs()
            writeText("restored-ink")
        }
        File(sourceFiles, "elements/custom_1.png").apply {
            parentFile?.mkdirs()
            writeText("restored-element")
        }
        File(sourceFiles, "pdfs/handout.pdf").apply {
            parentFile?.mkdirs()
            writeText("restored-pdf")
        }

        val sourceManager = createManager(sourceRoot)
        val backupZip = ByteArrayOutputStream().use { baos ->
            sourceManager.createBackupToStream(baos)
            baos.toByteArray()
        }

        // Prepare target environment with existing data & stale WAL/SHM/thumbnails
        val targetRoot = tempFolder.newFolder("restore_target")
        val targetFiles = File(targetRoot, "files").apply { mkdirs() }
        val targetDb = File(targetRoot, "databases/${AppDatabase.DATABASE_NAME}").apply {
            parentFile?.mkdirs()
            writeText("old-db")
        }
        val targetWal = File("${targetDb.absolutePath}-wal").apply { writeText("old-wal") }
        val targetShm = File("${targetDb.absolutePath}-shm").apply { writeText("old-shm") }
        val oldStroke = File(targetFiles, "strokes/old.ink").apply {
            parentFile?.mkdirs()
            writeText("old-ink")
        }
        val oldThumb = File(targetFiles, "thumbnails/notebook_old.png").apply {
            parentFile?.mkdirs()
            writeText("old-thumb")
        }

        var closedCount = 0
        val touchedTimestamps = mutableListOf<Long>()
        val targetManager = createManager(
            root = targetRoot,
            onClose = { closedCount++ },
            onTouchRestoredTimestamps = { touchedTimestamps.add(it) },
        )

        val restoredManifest = targetManager.restoreBackupFromStream(ByteArrayInputStream(backupZip))

        assertEquals(AppDatabase.SCHEMA_VERSION, restoredManifest.schemaVersion)
        assertEquals(1, closedCount)
        assertEquals(listOf(FIXED_NOW_MILLIS), touchedTimestamps)
        assertEquals("restored-db", targetDb.readText())
        assertFalse(targetWal.exists())
        assertFalse(targetShm.exists())
        assertFalse(oldStroke.exists())
        assertEquals("restored-ink", File(targetFiles, "strokes/restored.ink").readText())
        assertEquals("restored-element", File(targetFiles, "elements/custom_1.png").readText())
        assertEquals("restored-pdf", File(targetFiles, "pdfs/handout.pdf").readText())
        assertFalse(oldThumb.exists())
        assertFalse(File(targetRoot, "cache/${LocalBackupManager.RESTORE_STAGING_DIR_NAME}").exists())
    }

    @Test
    fun restoreBackupRejectsMissingDatabaseAndPreservesOriginalFiles() = runTest {
        val targetRoot = tempFolder.newFolder("missing_db_target")
        val [dbFile, strokeFile] = seedTargetData(targetRoot)
        var closedCount = 0
        var touchCount = 0
        val manager = createManager(
            root = targetRoot,
            onClose = { closedCount++ },
            onTouchRestoredTimestamps = { touchCount++ },
        )

        val badZip = buildZip(
            "backup_manifest.json" to BackupManifestCodec.encode(
                BackupManifest(schemaVersion = 4, appVersion = "0.36.0", createdAtMillis = 100L),
            ),
            "files/strokes/other.ink" to "other",
        )

        try {
            manager.restoreBackupFromStream(ByteArrayInputStream(badZip))
            fail("Expected BackupException when database/mynotes.db is missing")
        } catch (_: BackupException) {
            // Expected
        }

        assertEquals(0, closedCount)
        assertEquals(0, touchCount)
        assertEquals("original-db", dbFile.readText())
        assertEquals("original-ink", strokeFile.readText())
        assertFalse(File(targetRoot, "cache/${LocalBackupManager.RESTORE_STAGING_DIR_NAME}").exists())
    }

    @Test
    fun restoreBackupRejectsZipSlipTraversalAndPreservesOriginalFiles() = runTest {
        val targetRoot = tempFolder.newFolder("zip_slip_target")
        val [dbFile, strokeFile] = seedTargetData(targetRoot)
        val escapedTarget = File(targetRoot, "escaped.txt")
        var closedCount = 0
        val manager = createManager(targetRoot, onClose = { closedCount++ })

        val maliciousZip = buildZip(
            "backup_manifest.json" to BackupManifestCodec.encode(
                BackupManifest(schemaVersion = 4, appVersion = "0.36.0", createdAtMillis = 100L),
            ),
            "database/mynotes.db" to "malicious-db",
            "../../escaped.txt" to "pwned",
        )

        try {
            manager.restoreBackupFromStream(ByteArrayInputStream(maliciousZip))
            fail("Expected BackupException on Zip Slip traversal entry")
        } catch (_: BackupException) {
            // Expected
        }

        assertEquals(0, closedCount)
        assertFalse(escapedTarget.exists())
        assertEquals("original-db", dbFile.readText())
        assertEquals("original-ink", strokeFile.readText())
        assertFalse(File(targetRoot, "cache/${LocalBackupManager.RESTORE_STAGING_DIR_NAME}").exists())
    }

    @Test
    fun restoreBackupRejectsNewerSchemaVersionAndPreservesOriginalFiles() = runTest {
        val targetRoot = tempFolder.newFolder("newer_schema_target")
        val [dbFile, strokeFile] = seedTargetData(targetRoot)
        var closedCount = 0
        val manager = createManager(targetRoot, onClose = { closedCount++ })

        val futureZip = buildZip(
            "backup_manifest.json" to BackupManifestCodec.encode(
                BackupManifest(
                    schemaVersion = AppDatabase.SCHEMA_VERSION + 1,
                    appVersion = "1.0.0",
                    createdAtMillis = 100L,
                ),
            ),
            "database/mynotes.db" to "future-db",
        )

        try {
            manager.restoreBackupFromStream(ByteArrayInputStream(futureZip))
            fail("Expected BackupException for newer schemaVersion")
        } catch (_: BackupException) {
            // Expected
        }

        assertEquals(0, closedCount)
        assertEquals("original-db", dbFile.readText())
        assertEquals("original-ink", strokeFile.readText())
    }

    private fun createManager(
        root: File,
        onCheckpoint: suspend () -> Unit = {},
        onClose: () -> Unit = {},
        onTouchRestoredTimestamps: (Long) -> Unit = {},
    ): LocalBackupManager = LocalBackupManager(
        filesDir = File(root, "files").apply { mkdirs() },
        cacheDir = File(root, "cache").apply { mkdirs() },
        databaseFile = File(root, "databases/${AppDatabase.DATABASE_NAME}"),
        appVersion = "0.36.0",
        checkpointDatabase = onCheckpoint,
        closeDatabase = onClose,
        nowMillis = { FIXED_NOW_MILLIS },
        touchRestoredTimestamps = onTouchRestoredTimestamps,
    )

    private fun seedTargetData(root: File): Pair<File, File> {
        val dbFile = File(root, "databases/${AppDatabase.DATABASE_NAME}").apply {
            parentFile?.mkdirs()
            writeText("original-db")
        }
        val strokeFile = File(root, "files/strokes/original.ink").apply {
            parentFile?.mkdirs()
            writeText("original-ink")
        }
        return dbFile to strokeFile
    }

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray =
        ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zipOut ->
                for ([name, content] in entries) {
                    zipOut.putNextEntry(ZipEntry(name))
                    zipOut.write(content.toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()
                }
                zipOut.finish()
            }
            baos.toByteArray()
        }

    private fun readZipEntryNames(zipBytes: ByteArray): Set<String> {
        val names = LinkedHashSet<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                names.add(entry.name)
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
        return names
    }

    private companion object {
        const val FIXED_NOW_MILLIS = 1_798_097_154_000L
    }
}
