package com.example.mynotes.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.util.LruCache
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementAssetType
import com.example.mynotes.domain.model.ElementCollection
import com.example.mynotes.engine.elements.BuiltinElementPresets
import com.example.mynotes.engine.ocr.SimpleJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Offline store for the reusable GoodNotes-style Elements library:
 * - Custom user-imported PNG/JPG images and lasso-saved drawings saved under `context.filesDir/elements/`
 * - Metadata persisted atomically in `custom_elements.json` and `recent_elements.json`
 * - Bounded in-memory [LruCache] for decoded element bitmaps so UI rendering stays 60fps
 */
class ElementLibraryStorage(
    private val context: Context,
    private val elementsDir: File = File(context.filesDir, ELEMENTS_DIR_NAME),
) {
    private val mutex = Mutex()
    private val bitmapCache = object : LruCache<String, Bitmap>(BITMAP_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val _customAssets = MutableStateFlow<List<ElementAsset>>(emptyList())
    val customAssets: StateFlow<List<ElementAsset>> = _customAssets.asStateFlow()

    private val _recentAssetIds = MutableStateFlow<List<String>>(emptyList())
    val recentAssetIds: StateFlow<List<String>> = _recentAssetIds.asStateFlow()

    private val _customCollections = MutableStateFlow<List<ElementCollection>>(emptyList())
    val customCollections: StateFlow<List<ElementCollection>> = _customCollections.asStateFlow()

    @Volatile
    private var loaded = false

    private fun ensureDir(): File {
        if (!elementsDir.exists()) {
            elementsDir.mkdirs()
        }
        return elementsDir
    }

    private fun customMetaFile(): File = File(ensureDir(), CUSTOM_META_FILE)
    private fun recentsMetaFile(): File = File(ensureDir(), RECENTS_META_FILE)
    private fun collectionsMetaFile(): File = File(ensureDir(), COLLECTIONS_META_FILE)

    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        if (loaded) return@withContext
        mutex.withLock {
            if (loaded) return@withLock
            val collections = loadCollectionsInternal()
            val custom = loadCustomAssetsInternal()
            val recents = loadRecentIdsInternal()
            _customCollections.value = collections
            _customAssets.value = custom
            _recentAssetIds.value = recents
            loaded = true
        }
    }

    fun resolveRecentAssets(
        customList: List<ElementAsset> = _customAssets.value,
        recentIds: List<String> = _recentAssetIds.value,
    ): List<ElementAsset> {
        val byId = (BuiltinElementPresets.all + customList).associateBy { it.id }
        return recentIds.mapNotNull { byId[it] }
    }

    suspend fun recordRecent(assetId: String) = withContext(Dispatchers.IO) {
        ensureLoaded()
        mutex.withLock {
            val next = buildList {
                add(assetId)
                _recentAssetIds.value.forEach { id ->
                    if (id != assetId && size < MAX_RECENTS) {
                        add(id)
                    }
                }
            }
            _recentAssetIds.value = next
            val json = ElementLibraryJsonCodec.encodeStringList(next)
            InkFileStorage.atomicWriteBytes(recentsMetaFile(), json.toByteArray(Charsets.UTF_8))
        }
    }

    suspend fun createCollection(
        name: String,
        parentId: String? = null,
    ): ElementCollection? = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return@withContext null
        ensureLoaded()
        mutex.withLock {
            val resolvedParent = parentId?.takeIf { candidate ->
                _customCollections.value.any { it.id == candidate }
            }
            val collection = ElementCollection(
                id = "col_${UUID.randomUUID()}",
                name = cleanName,
                parentId = resolvedParent,
            )
            val updated = _customCollections.value + collection
            _customCollections.value = updated
            InkFileStorage.atomicWriteBytes(
                collectionsMetaFile(),
                ElementLibraryJsonCodec.encodeCollections(updated).toByteArray(Charsets.UTF_8),
            )
            collection
        }
    }

    suspend fun renameCollection(collectionId: String, newName: String) = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@withContext
        ensureLoaded()
        mutex.withLock {
            var changed = false
            val updated = _customCollections.value.map { col ->
                if (col.id == collectionId && col.name != cleanName) {
                    changed = true
                    col.copy(name = cleanName)
                } else {
                    col
                }
            }
            if (changed) {
                _customCollections.value = updated
                InkFileStorage.atomicWriteBytes(
                    collectionsMetaFile(),
                    ElementLibraryJsonCodec.encodeCollections(updated).toByteArray(Charsets.UTF_8),
                )
            }
        }
    }

    /**
     * Deletes a user-created collection, reparenting any direct child subcategories up to
     * `target.parentId` and moving any assets directly inside it safely to
     * `target.parentId ?: 自訂` so no imported images or drawings are ever lost.
     */
    suspend fun deleteCollection(collectionId: String) = withContext(Dispatchers.IO) {
        ensureLoaded()
        mutex.withLock {
            val target = _customCollections.value.firstOrNull { it.id == collectionId } ?: return@withLock
            val fallbackParent = target.parentId
            val updatedCols = _customCollections.value
                .filterNot { it.id == collectionId }
                .map { col ->
                    if (col.parentId == collectionId) col.copy(parentId = fallbackParent) else col
                }
            _customCollections.value = updatedCols
            InkFileStorage.atomicWriteBytes(
                collectionsMetaFile(),
                ElementLibraryJsonCodec.encodeCollections(updatedCols).toByteArray(Charsets.UTF_8),
            )
            val assetFallback = fallbackParent ?: ElementAsset.COLLECTION_CUSTOM
            var assetsChanged = false
            val updatedAssets = _customAssets.value.map { asset ->
                if (asset.collectionId == collectionId) {
                    assetsChanged = true
                    asset.copy(collectionId = assetFallback)
                } else {
                    asset
                }
            }
            if (assetsChanged) {
                _customAssets.value = updatedAssets
                InkFileStorage.atomicWriteBytes(
                    customMetaFile(),
                    ElementLibraryJsonCodec.encodeAssets(updatedAssets).toByteArray(Charsets.UTF_8),
                )
            }
        }
    }

    suspend fun moveAssetToCollection(assetId: String, targetCollectionId: String) = withContext(Dispatchers.IO) {
        val safeTarget = targetCollectionId.takeIf { it.isNotBlank() } ?: ElementAsset.COLLECTION_CUSTOM
        ensureLoaded()
        mutex.withLock {
            var changed = false
            val updated = _customAssets.value.map { asset ->
                if (asset.id == assetId && asset.collectionId != safeTarget) {
                    changed = true
                    asset.copy(collectionId = safeTarget)
                } else {
                    asset
                }
            }
            if (changed) {
                _customAssets.value = updated
                InkFileStorage.atomicWriteBytes(
                    customMetaFile(),
                    ElementLibraryJsonCodec.encodeAssets(updated).toByteArray(Charsets.UTF_8),
                )
            }
        }
    }

    /**
     * Copies a user-selected image [uri] into `context.filesDir/elements/` off the main thread,
     * downsampling oversized photos cleanly so memory stays bounded while keeping crisp detail.
     */
    suspend fun importImageFromUri(
        uri: Uri,
        displayName: String = "自訂圖片",
        collectionId: String = ElementAsset.COLLECTION_CUSTOM,
    ): ElementAsset? = withContext(Dispatchers.IO) {
        ensureLoaded()
        val id = "custom_${UUID.randomUUID()}"
        val destFile = File(ensureDir(), "$id.png")
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return@withContext null
            }

            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, MAX_IMPORT_DIM_PX)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@withContext null

            val finalBitmap = scaleDownIfNeeded(decoded, MAX_IMPORT_DIM_PX)
            if (finalBitmap !== decoded) {
                decoded.recycle()
            }

            val aspect = (finalBitmap.width.toFloat() / finalBitmap.height.coerceAtLeast(1)).coerceIn(0.25f, 4f)
            val (defaultW, defaultH) = computeDefaultWorldSize(aspect)

            writePngAtomically(destFile, finalBitmap)
            bitmapCache.put(destFile.absolutePath, finalBitmap)

            val resolvedCollectionId = when (collectionId) {
                ElementAsset.COLLECTION_CUSTOM,
                ElementAsset.COLLECTION_SYSTEM,
                ElementAsset.COLLECTION_STICKERS,
                ElementAsset.COLLECTION_RECENTS,
                -> ElementAsset.COLLECTION_CUSTOM
                else -> collectionId
            }
            val asset = ElementAsset(
                id = id,
                name = displayName,
                collectionId = resolvedCollectionId,
                type = ElementAssetType.IMAGE_FILE,
                filePath = destFile.absolutePath,
                presetKey = null,
                defaultWidth = defaultW,
                defaultHeight = defaultH,
            )

            mutex.withLock {
                val updated = listOf(asset) + _customAssets.value
                _customAssets.value = updated
                val json = ElementLibraryJsonCodec.encodeAssets(updated)
                InkFileStorage.atomicWriteBytes(customMetaFile(), json.toByteArray(Charsets.UTF_8))
            }
            asset
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to import element image from $uri", t)
            runCatching { destFile.delete() }
            null
        }
    }

    /**
     * Saves a transparent rendered [Bitmap] (e.g., from a Lasso selection) into `filesDir/elements/`
     * and adds it to the `自訂` collection.
     */
    suspend fun saveBitmapAsCustomElement(
        bitmap: Bitmap,
        displayName: String = "手繪素材",
        preferredAspectRatio: Float? = null,
        collectionId: String = ElementAsset.COLLECTION_CUSTOM,
    ): ElementAsset? = withContext(Dispatchers.IO) {
        ensureLoaded()
        val id = "custom_${UUID.randomUUID()}"
        val destFile = File(ensureDir(), "$id.png")
        try {
            val aspect = (preferredAspectRatio
                ?: (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1))).coerceIn(0.2f, 5f)
            val (defaultW, defaultH) = computeDefaultWorldSize(aspect)
            writePngAtomically(destFile, bitmap)
            bitmapCache.put(destFile.absolutePath, bitmap)

            val resolvedCollectionId = when (collectionId) {
                ElementAsset.COLLECTION_CUSTOM,
                ElementAsset.COLLECTION_SYSTEM,
                ElementAsset.COLLECTION_STICKERS,
                ElementAsset.COLLECTION_RECENTS,
                -> ElementAsset.COLLECTION_CUSTOM
                else -> collectionId
            }
            val asset = ElementAsset(
                id = id,
                name = displayName,
                collectionId = resolvedCollectionId,
                type = ElementAssetType.IMAGE_FILE,
                filePath = destFile.absolutePath,
                presetKey = null,
                defaultWidth = defaultW,
                defaultHeight = defaultH,
            )
            mutex.withLock {
                val updated = listOf(asset) + _customAssets.value
                _customAssets.value = updated
                val json = ElementLibraryJsonCodec.encodeAssets(updated)
                InkFileStorage.atomicWriteBytes(customMetaFile(), json.toByteArray(Charsets.UTF_8))
            }
            asset
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to save custom bitmap element", t)
            runCatching { destFile.delete() }
            null
        }
    }

    suspend fun renameCustomAsset(assetId: String, newName: String) = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@withContext
        ensureLoaded()
        mutex.withLock {
            var changed = false
            val updated = _customAssets.value.map { asset ->
                if (asset.id == assetId && asset.name != cleanName) {
                    changed = true
                    asset.copy(name = cleanName)
                } else {
                    asset
                }
            }
            if (changed) {
                _customAssets.value = updated
                InkFileStorage.atomicWriteBytes(
                    customMetaFile(),
                    ElementLibraryJsonCodec.encodeAssets(updated).toByteArray(Charsets.UTF_8),
                )
            }
        }
    }

    suspend fun deleteCustomAsset(assetId: String) = withContext(Dispatchers.IO) {
        ensureLoaded()
        mutex.withLock {
            val target = _customAssets.value.firstOrNull { it.id == assetId } ?: return@withLock
            val updated = _customAssets.value.filterNot { it.id == assetId }
            _customAssets.value = updated
            InkFileStorage.atomicWriteBytes(
                customMetaFile(),
                ElementLibraryJsonCodec.encodeAssets(updated).toByteArray(Charsets.UTF_8),
            )
            val updatedRecents = _recentAssetIds.value.filterNot { it == assetId }
            if (updatedRecents != _recentAssetIds.value) {
                _recentAssetIds.value = updatedRecents
                InkFileStorage.atomicWriteBytes(
                    recentsMetaFile(),
                    ElementLibraryJsonCodec.encodeStringList(updatedRecents).toByteArray(Charsets.UTF_8),
                )
            }
            target.filePath?.let { path ->
                bitmapCache.remove(path)
                runCatching { File(path).delete() }
            }
        }
    }

    /**
     * Synchronous LRU memory lookup for frame-0 rendering (no disk I/O).
     */
    fun getCachedBitmap(filePath: String?): Bitmap? {
        if (filePath.isNullOrBlank()) return null
        val bmp = bitmapCache.get(filePath)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    /**
     * Decodes [filePath] off the main UI thread on [Dispatchers.IO] and caches it in memory.
     */
    suspend fun loadBitmap(filePath: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (filePath.isNullOrBlank()) return@withContext null
        getCachedBitmap(filePath)?.let { return@withContext it }
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) return@withContext null
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        if (decoded != null) {
            bitmapCache.put(filePath, decoded)
        }
        decoded
    }

    /**
     * Blocking helper intended ONLY for background thumbnail rendering on [Dispatchers.Default]/[Dispatchers.IO].
     */
    fun loadBitmapBlockingForBackground(filePath: String?): Bitmap? {
        if (filePath.isNullOrBlank()) return null
        getCachedBitmap(filePath)?.let { return it }
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) return null
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        if (decoded != null) {
            bitmapCache.put(filePath, decoded)
        }
        return decoded
    }

    private fun loadCollectionsInternal(): List<ElementCollection> {
        val file = collectionsMetaFile()
        if (!file.exists() || file.length() == 0L) return emptyList()
        return try {
            ElementLibraryJsonCodec.decodeCollections(file.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read element collections metadata", t)
            emptyList()
        }
    }

    private fun loadCustomAssetsInternal(): List<ElementAsset> {
        val file = customMetaFile()
        if (!file.exists() || file.length() == 0L) return emptyList()
        return try {
            ElementLibraryJsonCodec.decodeAssets(file.readText(Charsets.UTF_8))
                .filter { asset ->
                    asset.filePath != null && File(asset.filePath).exists()
                }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read custom elements metadata", t)
            emptyList()
        }
    }

    private fun loadRecentIdsInternal(): List<String> {
        val file = recentsMetaFile()
        if (!file.exists() || file.length() == 0L) return emptyList()
        return try {
            ElementLibraryJsonCodec.decodeStringList(file.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read recent elements metadata", t)
            emptyList()
        }
    }

    private fun writePngAtomically(targetFile: File, bitmap: Bitmap) {
        val parent = targetFile.parentFile ?: ensureDir()
        if (!parent.exists()) parent.mkdirs()
        val tmpFile = File(parent, "${targetFile.name}${InkFileStorage.TMP_SUFFIX}")
        FileOutputStream(tmpFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            fos.flush()
            fos.fd.sync()
        }
        if (targetFile.exists() && !tmpFile.renameTo(targetFile)) {
            targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
        } else if (!targetFile.exists()) {
            tmpFile.renameTo(targetFile)
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while (width / inSampleSize > maxDim * 2 || height / inSampleSize > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun computeDefaultWorldSize(aspect: Float): Pair<Float, Float> {
        val maxSpan = 280f
        return if (aspect >= 1f) {
            maxSpan to (maxSpan / aspect).coerceAtLeast(48f)
        } else {
            (maxSpan * aspect).coerceAtLeast(48f) to maxSpan
        }
    }

    companion object {
        private const val TAG = "ElementLibraryStorage"
        const val ELEMENTS_DIR_NAME = "elements"
        private const val CUSTOM_META_FILE = "custom_elements.json"
        private const val RECENTS_META_FILE = "recent_elements.json"
        private const val COLLECTIONS_META_FILE = "element_collections.json"
        private const val MAX_RECENTS = 20
        private const val MAX_IMPORT_DIM_PX = 1024
        private const val BITMAP_CACHE_KB = 16 * 1024 // 16 MB
    }
}

internal object ElementLibraryJsonCodec {
    fun encodeAssets(assets: List<ElementAsset>): String {
        val sb = StringBuilder(assets.size * 128 + 32)
        sb.append("{\"version\":1,\"assets\":[")
        assets.forEachIndexed { index, asset ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":\"").append(escapeJsonString(asset.id)).append("\",")
            sb.append("\"name\":\"").append(escapeJsonString(asset.name)).append("\",")
            sb.append("\"collectionId\":\"").append(escapeJsonString(asset.collectionId)).append("\",")
            sb.append("\"type\":\"").append(asset.type.name).append("\",")
            if (asset.filePath != null) {
                sb.append("\"filePath\":\"").append(escapeJsonString(asset.filePath)).append("\",")
            } else {
                sb.append("\"filePath\":null,")
            }
            if (asset.presetKey != null) {
                sb.append("\"presetKey\":\"").append(escapeJsonString(asset.presetKey)).append("\",")
            } else {
                sb.append("\"presetKey\":null,")
            }
            sb.append("\"defaultWidth\":").append(asset.defaultWidth).append(',')
            sb.append("\"defaultHeight\":").append(asset.defaultHeight)
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decodeAssets(jsonText: String): List<ElementAsset> {
        val root = SimpleJsonParser(jsonText).parseObject()
        val listAny = root["assets"] as? List<*> ?: return emptyList()
        return listAny.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val id = obj["id"] as? String ?: return@mapNotNull null
            val name = (obj["name"] as? String).orEmpty().ifEmpty { "自訂素材" }
            val collectionId = (obj["collectionId"] as? String).orEmpty().ifEmpty { ElementAsset.COLLECTION_CUSTOM }
            val typeStr = obj["type"] as? String ?: ElementAssetType.IMAGE_FILE.name
            val type = runCatching { ElementAssetType.valueOf(typeStr) }.getOrDefault(ElementAssetType.IMAGE_FILE)
            val filePath = (obj["filePath"] as? String)?.takeIf { it.isNotEmpty() }
            val presetKey = (obj["presetKey"] as? String)?.takeIf { it.isNotEmpty() }
            val defaultWidth = (obj["defaultWidth"] as? Number)?.toFloat()?.coerceAtLeast(32f) ?: 260f
            val defaultHeight = (obj["defaultHeight"] as? Number)?.toFloat()?.coerceAtLeast(32f) ?: 260f
            ElementAsset(
                id = id,
                name = name,
                collectionId = collectionId,
                type = type,
                filePath = filePath,
                presetKey = presetKey,
                defaultWidth = defaultWidth,
                defaultHeight = defaultHeight,
            )
        }
    }

    fun encodeStringList(items: List<String>): String {
        val sb = StringBuilder(items.size * 24 + 24)
        sb.append("{\"version\":1,\"ids\":[")
        items.forEachIndexed { index, id ->
            if (index > 0) sb.append(',')
            sb.append('"').append(escapeJsonString(id)).append('"')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decodeStringList(jsonText: String): List<String> {
        val root = SimpleJsonParser(jsonText).parseObject()
        val listAny = root["ids"] as? List<*> ?: return emptyList()
        return listAny.mapNotNull { it as? String }
    }

    fun encodeCollections(collections: List<ElementCollection>): String {
        val sb = StringBuilder(collections.size * 64 + 32)
        sb.append("{\"version\":1,\"collections\":[")
        collections.forEachIndexed { index, col ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":\"").append(escapeJsonString(col.id)).append("\",")
            sb.append("\"name\":\"").append(escapeJsonString(col.name)).append('"')
            if (!col.parentId.isNullOrBlank()) {
                sb.append(",\"parentId\":\"").append(escapeJsonString(col.parentId)).append('"')
            }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decodeCollections(jsonText: String): List<ElementCollection> {
        val root = SimpleJsonParser(jsonText).parseObject()
        val listAny = root["collections"] as? List<*> ?: return emptyList()
        return listAny.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val id = (obj["id"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = (obj["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val parentId = (obj["parentId"] as? String)?.takeIf { it.isNotBlank() }
            ElementCollection(id = id, name = name, parentId = parentId)
        }
    }
}
