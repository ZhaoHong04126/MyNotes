package com.example.mynotes.data.local

import android.content.Context
import android.net.Uri
import com.example.mynotes.BuildConfig
import com.example.mynotes.engine.ocr.SimpleJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Metadata embedded in `backup_manifest.json` inside every MyNotes ZIP archive.
 */
data class BackupManifest(
    val schemaVersion: Int,
    val appVersion: String,
    val createdAtMillis: Long,
)

/**
 * Pure-Kotlin JSON codec for `backup_manifest.json`, reusable in local JVM unit tests.
 */
internal object BackupManifestCodec {
    fun encode(manifest: BackupManifest): String {
        val sb = StringBuilder(128)
        sb.append('{')
        sb.append("\"schemaVersion\":").append(manifest.schemaVersion).append(',')
        sb.append("\"appVersion\":\"").append(escapeJsonString(manifest.appVersion)).append("\",")
        sb.append("\"createdAtMillis\":").append(manifest.createdAtMillis)
        sb.append('}')
        return sb.toString()
    }

    fun decode(jsonText: String): BackupManifest {
        val obj = SimpleJsonParser(jsonText).parseObject()
        val schemaVersionNum = obj["schemaVersion"] as? Number
            ?: throw BackupException("備份清單缺少 schemaVersion")
        val schemaVersion = schemaVersionNum.toInt()
        require(schemaVersion > 0) { "無效的 schemaVersion：$schemaVersion" }
        val appVersion = (obj["appVersion"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw BackupException("備份清單缺少 appVersion")
        val createdAtNum = obj["createdAtMillis"] as? Number
            ?: throw BackupException("備份清單缺少 createdAtMillis")
        val createdAtMillis = createdAtNum.toLong()
        require(createdAtMillis >= 0L) { "無效的 createdAtMillis：$createdAtMillis" }
        return BackupManifest(
            schemaVersion = schemaVersion,
            appVersion = appVersion,
            createdAtMillis = createdAtMillis,
        )
    }
}

/**
 * Exception raised when a backup archive fails validation, security checks, or I/O.
 */
class BackupException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * One-click offline local ZIP backup & restore manager operating strictly on [Dispatchers.IO]
 * with Android Storage Access Framework (no extra storage permissions required).
 *
 * Archive layout:
 * - `backup_manifest.json` (`schemaVersion`, `appVersion`, `createdAtMillis`)
 * - `database/mynotes.db` (flushed via `PRAGMA wal_checkpoint(FULL)` prior to packing)
 * - `files/strokes/` (`.ink`, `.math.json`, `.text.json`, `.elements.json`)
 * - `files/elements/` (custom element images & category configs)
 * - `files/pdfs/` (included when directory exists)
 * - `thumbnails/` is deliberately excluded because previews regenerate automatically.
 */
class LocalBackupManager internal constructor(
    private val filesDir: File,
    private val cacheDir: File,
    private val databaseFile: File,
    private val appVersion: String,
    private val checkpointDatabase: suspend () -> Unit,
    private val closeDatabase: () -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val touchRestoredTimestamps: (Long) -> Unit = {},
) {
    constructor(
        context: Context,
        databaseProvider: () -> AppDatabase,
        appVersion: String = BuildConfig.VERSION_NAME,
    ) : this(
        filesDir = context.applicationContext.filesDir,
        cacheDir = context.applicationContext.cacheDir,
        databaseFile = context.applicationContext.getDatabasePath(AppDatabase.DATABASE_NAME),
        appVersion = appVersion,
        checkpointDatabase = { databaseProvider().checkpointWal() },
        closeDatabase = { AppDatabase.closeInstance() },
        touchRestoredTimestamps = { restoredAtMillis ->
            updateRestoredTimestamps(
                context = context.applicationContext,
                restoredAtMillis = restoredAtMillis,
            )
        },
    )

    /**
     * Builds the default archive name `MyNotes_Backup_yyyyMMdd_HHmm.zip`.
     */
    fun suggestBackupFileName(timestampMillis: Long = nowMillis()): String {
        val formatter = SimpleDateFormat(BACKUP_TIMESTAMP_PATTERN, Locale.US)
        return "MyNotes_Backup_${formatter.format(Date(timestampMillis))}.zip"
    }

    /**
     * Creates a local ZIP backup written to the user-chosen SAF [destinationUri].
     */
    suspend fun createBackup(context: Context, destinationUri: Uri): BackupManifest =
        withContext(Dispatchers.IO) {
            val outputStream = context.contentResolver.openOutputStream(destinationUri, "w")
                ?: throw BackupException("無法開啟目標備份檔案進行寫入")
            outputStream.use { stream ->
                createBackupToStream(stream)
            }
        }

    /**
     * Restores a local ZIP backup from the user-chosen SAF [sourceUri] after staging and
     * validating archive integrity and entry paths.
     */
    suspend fun restoreBackup(context: Context, sourceUri: Uri): BackupManifest =
        withContext(Dispatchers.IO) {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw BackupException("無法讀取所選的備份檔案")
            inputStream.use { stream ->
                restoreBackupFromStream(stream)
            }
        }

    /**
     * Checkpoints the Room WAL log and writes a complete backup archive to [outputStream].
     * Callable directly from local JVM unit tests.
     */
    internal suspend fun createBackupToStream(outputStream: OutputStream): BackupManifest =
        withContext(Dispatchers.IO) {
            checkpointDatabase()
            if (!databaseFile.exists() || !databaseFile.isFile) {
                throw BackupException("找不到主資料庫檔案 mynotes.db")
            }

            val manifest = BackupManifest(
                schemaVersion = AppDatabase.SCHEMA_VERSION,
                appVersion = appVersion,
                createdAtMillis = nowMillis(),
            )

            ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
                zipOut.putNextEntry(ZipEntry(MANIFEST_ENTRY_NAME))
                zipOut.write(BackupManifestCodec.encode(manifest).toByteArray(Charsets.UTF_8))
                zipOut.closeEntry()
                writeFileEntry(
                    zipOut = zipOut,
                    entryName = DATABASE_ENTRY_NAME,
                    sourceFile = databaseFile,
                )

                for (dirName in BACKED_UP_FILES_DIRS) {
                    val dir = File(filesDir, dirName)
                    if (dir.exists() && dir.isDirectory) {
                        addDirectoryRecursively(
                            zipOut = zipOut,
                            baseDir = dir,
                            entryPrefix = "$FILES_ENTRY_PREFIX$dirName/",
                        )
                    }
                }
                zipOut.finish()
            }

            manifest
        }

    /**
     * Extracts and validates [inputStream] inside `cacheDir/restore_staging/` before closing the
     * database and atomically replacing `mynotes.db` and `filesDir` content directories.
     * Callable directly from local JVM unit tests.
     */
    internal suspend fun restoreBackupFromStream(inputStream: InputStream): BackupManifest =
        withContext(Dispatchers.IO) {
            val stagingDir = File(cacheDir, RESTORE_STAGING_DIR_NAME)
            recreateEmptyDirectory(stagingDir)

            try {
                extractSafely(inputStream, stagingDir)

                val manifestFile = File(stagingDir, MANIFEST_ENTRY_NAME)
                if (!manifestFile.exists() || !manifestFile.isFile) {
                    throw BackupException("備份檔缺少 backup_manifest.json")
                }
                val manifest = try {
                    BackupManifestCodec.decode(manifestFile.readText(Charsets.UTF_8))
                } catch (e: BackupException) {
                    throw e
                } catch (t: Throwable) {
                    throw BackupException("備份清單 backup_manifest.json 格式錯誤", t)
                }
                if (manifest.schemaVersion > AppDatabase.SCHEMA_VERSION) {
                    throw BackupException(
                        "備份資料庫版本 (${manifest.schemaVersion}) 高於目前應用程式支援版本 (${AppDatabase.SCHEMA_VERSION})",
                    )
                }

                val stagedDbFile = File(stagingDir, DATABASE_ENTRY_NAME)
                if (!stagedDbFile.exists() || !stagedDbFile.isFile || stagedDbFile.length() == 0L) {
                    throw BackupException("備份檔缺少有效的 database/mynotes.db")
                }

                // Validation passed: close Room and overwrite disk state cleanly.
                closeDatabase()
                deleteResidualSqliteFiles(databaseFile)
                replaceFileAtomically(source = stagedDbFile, target = databaseFile)

                for (dirName in BACKED_UP_FILES_DIRS) {
                    val stagedSubDir = File(stagingDir, "$FILES_ENTRY_PREFIX$dirName")
                    if (stagedSubDir.exists() && stagedSubDir.isDirectory) {
                        replaceDirectoryAtomically(
                            sourceDir = stagedSubDir,
                            targetDir = File(filesDir, dirName),
                        )
                    }
                }

                // Clear cached thumbnails so previews regenerate cleanly from restored notes.
                File(filesDir, THUMBNAILS_DIR_NAME).deleteRecursively()

                // Stamp restored notebooks & pages with the import time so UI shows when restored.
                touchRestoredTimestamps(nowMillis())

                manifest
            } finally {
                stagingDir.deleteRecursively()
            }
        }

    private fun extractSafely(inputStream: InputStream, stagingDir: File) {
        val canonicalRoot = stagingDir.canonicalPath
        val canonicalRootPrefix = if (canonicalRoot.endsWith(File.separator)) {
            canonicalRoot
        } else {
            canonicalRoot + File.separator
        }

        ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
            var entry: ZipEntry? = zipIn.nextEntry
            while (entry != null) {
                val normalizedName = validateAndNormalizeEntryName(entry.name)
                if (isExcludedThumbnailEntry(normalizedName)) {
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                    continue
                }

                val outputFile = File(stagingDir, normalizedName)
                val canonicalTarget = outputFile.canonicalPath
                if (canonicalTarget != canonicalRoot && !canonicalTarget.startsWith(canonicalRootPrefix)) {
                    throw BackupException("偵測到不安全的備份路徑：${entry.name}")
                }

                if (entry.isDirectory) {
                    if (!outputFile.exists() && !outputFile.mkdirs()) {
                        throw BackupException("無法建立還原暫存目錄：${outputFile.name}")
                    }
                } else {
                    val parent = outputFile.parentFile
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw BackupException("無法建立還原暫存目錄：${parent.name}")
                    }
                    FileOutputStream(outputFile).use { fos ->
                        zipIn.copyTo(fos)
                        fos.flush()
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    }

    private fun validateAndNormalizeEntryName(rawName: String): String {
        if (rawName.isBlank()) {
            throw BackupException("備份檔包含空白項目名稱")
        }
        if (rawName.contains('\u0000')) {
            throw BackupException("備份檔包含無效字元")
        }
        val normalized = rawName.replace('\\', '/')
        if (normalized.startsWith("/") || WINDOWS_DRIVE_PREFIX.containsMatchIn(normalized)) {
            throw BackupException("偵測到不安全的絕對路徑：$rawName")
        }
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) {
            throw BackupException("偵測到不安全的路徑穿越：$rawName")
        }
        return normalized
    }

    private fun isExcludedThumbnailEntry(normalizedName: String): Boolean =
        normalizedName == "$THUMBNAILS_DIR_NAME/" ||
            normalizedName.startsWith("$THUMBNAILS_DIR_NAME/") ||
            normalizedName == "$FILES_ENTRY_PREFIX$THUMBNAILS_DIR_NAME/" ||
            normalizedName.startsWith("$FILES_ENTRY_PREFIX$THUMBNAILS_DIR_NAME/")

    private fun addDirectoryRecursively(
        zipOut: ZipOutputStream,
        baseDir: File,
        entryPrefix: String,
    ) {
        val children = baseDir.listFiles()?.sortedBy { it.name } ?: return
        if (children.isEmpty()) {
            zipOut.putNextEntry(ZipEntry(entryPrefix))
            zipOut.closeEntry()
            return
        }
        for (child in children) {
            if (child.isDirectory) {
                if (child.name == THUMBNAILS_DIR_NAME) continue
                addDirectoryRecursively(
                    zipOut = zipOut,
                    baseDir = child,
                    entryPrefix = "$entryPrefix${child.name}/",
                )
            } else if (child.isFile && !child.name.endsWith(InkFileStorage.TMP_SUFFIX)) {
                writeFileEntry(
                    zipOut = zipOut,
                    entryName = "$entryPrefix${child.name}",
                    sourceFile = child,
                )
            }
        }
    }

    private fun writeFileEntry(zipOut: ZipOutputStream, entryName: String, sourceFile: File) {
        zipOut.putNextEntry(ZipEntry(entryName))
        BufferedInputStream(FileInputStream(sourceFile)).use { bis ->
            bis.copyTo(zipOut)
        }
        zipOut.closeEntry()
    }

    private fun deleteResidualSqliteFiles(dbFile: File) {
        val basePath = dbFile.absolutePath
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            val sidecar = File("$basePath$suffix")
            if (sidecar.exists()) {
                sidecar.delete()
            }
        }
    }

    private fun replaceFileAtomically(source: File, target: File) {
        val parent = target.parentFile ?: throw BackupException("無效的資料庫目標目錄")
        if (!parent.exists() && !parent.mkdirs()) {
            throw BackupException("無法建立資料庫目錄")
        }
        val tempFile = File(parent, "${target.name}.restore.tmp")
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                    output.fd.sync()
                }
            }
            moveReplacing(tempFile, target)
        } catch (t: Throwable) {
            tempFile.delete()
            throw BackupException("覆蓋資料庫檔案失敗", t)
        }
    }

    private fun replaceDirectoryAtomically(sourceDir: File, targetDir: File) {
        val parent = targetDir.parentFile ?: throw BackupException("無效的還原目標目錄")
        if (!parent.exists() && !parent.mkdirs()) {
            throw BackupException("無法建立還原目標目錄")
        }
        val nextDir = File(parent, ".${targetDir.name}.restore.new")
        val backupDir = File(parent, ".${targetDir.name}.restore.bak")
        nextDir.deleteRecursively()
        backupDir.deleteRecursively()

        if (!sourceDir.copyRecursively(nextDir, overwrite = true)) {
            nextDir.deleteRecursively()
            throw BackupException("複製還原資料夾失敗：${targetDir.name}")
        }

        val hadExisting = targetDir.exists()
        if (hadExisting && !targetDir.renameTo(backupDir)) {
            nextDir.deleteRecursively()
            throw BackupException("無法備份既有資料夾：${targetDir.name}")
        }

        if (!nextDir.renameTo(targetDir)) {
            if (hadExisting) {
                backupDir.renameTo(targetDir)
            }
            nextDir.deleteRecursively()
            throw BackupException("無法替換資料夾：${targetDir.name}")
        }

        if (backupDir.exists()) {
            backupDir.deleteRecursively()
        }
    }

    private fun moveReplacing(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun recreateEmptyDirectory(dir: File) {
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        if (!dir.mkdirs()) {
            throw BackupException("無法建立還原暫存目錄")
        }
    }

    companion object {
        const val MANIFEST_ENTRY_NAME = "backup_manifest.json"
        const val DATABASE_ENTRY_NAME = "database/${AppDatabase.DATABASE_NAME}"
        const val FILES_ENTRY_PREFIX = "files/"
        const val STROKES_DIR_NAME = InkFileStorage.STROKES_DIR_NAME
        const val ELEMENTS_DIR_NAME = ElementLibraryStorage.ELEMENTS_DIR_NAME
        const val PDFS_DIR_NAME = "pdfs"
        const val THUMBNAILS_DIR_NAME = "thumbnails"
        const val RESTORE_STAGING_DIR_NAME = "restore_staging"

        private const val BACKUP_TIMESTAMP_PATTERN = "yyyyMMdd_HHmm"
        private val BACKED_UP_FILES_DIRS = listOf(
            STROKES_DIR_NAME,
            ELEMENTS_DIR_NAME,
            PDFS_DIR_NAME,
        )
        private val WINDOWS_DRIVE_PREFIX = Regex("^[A-Za-z]:")

        private fun updateRestoredTimestamps(context: Context, restoredAtMillis: Long) {
            val restoredDb = AppDatabase.getInstance(context)
            try {
                val sqliteDb = restoredDb.openHelper.writableDatabase
                sqliteDb.beginTransaction()
                try {
                    sqliteDb.execSQL(
                        "UPDATE notebooks SET updated_at = ?",
                        arrayOf(restoredAtMillis),
                    )
                    sqliteDb.execSQL(
                        "UPDATE pages SET updated_at = ?",
                        arrayOf(restoredAtMillis),
                    )
                    sqliteDb.setTransactionSuccessful()
                } finally {
                    sqliteDb.endTransaction()
                }
                restoredDb.checkpointWal()
            } finally {
                AppDatabase.closeInstance()
            }
        }
    }
}
