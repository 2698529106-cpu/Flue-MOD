package com.flue.launcher.applist.iconstore

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** 自定义图标与索引文件所在的子目录名（相对 `filesDir`）。 */
internal const val CUSTOM_ICON_DIRECTORY = "custom_icons"

private const val INDEX_FILE = "index.json"
private const val INDEX_VERSION = 1
private const val INDEX_ICONS = "icons"

/**
 * 落盘时位图的最长边。
 *
 * 裁出来的原图是 [com.flue.launcher.watchface.editor.WatchEditorImageCropper.OUTPUT_MAX_DIMENSION]
 * （1024），而桌面图标最大也就一百多像素；按 1024 存，几十个应用就是几十 MB 的
 * `filesDir`，而多出来的细节一个都跑不到屏幕上。256 足够覆盖高倍屏和后续缩放。
 */
private const val MAX_STORED_EDGE = 256

/**
 * 桌面图标的自定义覆盖层：`componentKey -> 图片文件`。
 *
 * 单独一层而不是塞进 DataStore 的原因：这里的值是**文件**，图标管线
 * （`AppRepository.createIconSet`）每次重建图标都要同步查一次，而 DataStore 是流、异步、
 * 值也存不下几十张图。索引本身很小，整份读进内存；写只发生在用户选图那一刻。
 *
 * 一致性约定：
 * - 只有 [save] 成功写盘后索引才会指向新文件，写索引晚于写图片，所以索引里的路径
 *   要么指向上一张好图、要么指向新写的图，不会出现指向半张图的中间态。
 * - [iconFile] 每次都确认文件真实存在；文件被外部清掉（清缓存、备份还原）时自动当作
 *   「没有自定义图标」，不会让图标管线抛异常。
 */
object CustomIconStore {

    private val monitor = Any()

    /** 进程内索引快照。同一进程里 UI 写入、后台线程读取，靠 [monitor] 串起来。 */
    private var cachedIndex: Map<String, String>? = null

    private fun directory(context: Context): File = File(context.filesDir, CUSTOM_ICON_DIRECTORY)

    private fun indexFile(context: Context): File = File(directory(context), INDEX_FILE)

    /** 当前应用的自定义图标文件；没有、或文件已被清掉时返回 `null`。 */
    fun iconFile(context: Context, componentKey: String): File? {
        val fileName = index(context)[componentKey] ?: return null
        return File(directory(context), fileName).takeIf { it.isFile }
    }

    fun has(context: Context, componentKey: String): Boolean = index(context).containsKey(componentKey)

    /** 已设置自定义图标的组件键集合，供设置页回显。 */
    fun keys(context: Context): Set<String> = index(context).keys.toSet()

    /**
     * 写入 / 覆盖一个应用的自定义图标。
     *
     * 先写临时文件、再改名替换、最后写索引：任何一步失败都返回 `false`，
     * 已生效的旧图标保持原样。中途改名不会出现「图标管线正读到半张 PNG」的窗口 ——
     * 重扫图标和写盘可能同时发生。
     */
    fun save(context: Context, componentKey: String, bitmap: Bitmap): Boolean = synchronized(monitor) {
        try {
            val dir = directory(context)
            if (!dir.isDirectory && !dir.mkdirs()) return@synchronized false
            val storeBitmap = scaleDown(bitmap, MAX_STORED_EDGE)
            val target = File(dir, customIconFileName(componentKey))
            val staging = File(dir, "${target.name}.tmp")
            val written = staging.outputStream().use { output ->
                storeBitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            if (!written) {
                staging.takeIf { it.isFile }?.delete()
                return@synchronized false
            }
            if (target.exists() && !target.delete()) {
                staging.delete()
                return@synchronized false
            }
            if (!staging.renameTo(target)) {
                staging.delete()
                return@synchronized false
            }
            val previousFileName = index(context)[componentKey]
            writeIndex(context, index(context) + (componentKey to target.name))
            if (previousFileName != null && previousFileName != target.name) {
                File(dir, previousFileName).takeIf { it.isFile }?.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** 清掉一个应用的自定义图标。没有设置过时返回 `false`。 */
    fun remove(context: Context, componentKey: String): Boolean = synchronized(monitor) {
        val entries = index(context)
        val fileName = entries[componentKey]
        if (fileName == null) {
            false
        } else {
            File(directory(context), fileName).takeIf { it.isFile }?.delete()
            try {
                writeIndex(context, entries - componentKey)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    /** 清掉所有自定义图标。 */
    fun clear(context: Context): Boolean = synchronized(monitor) {
        try {
            val dir = directory(context)
            index(context).values.forEach { fileName ->
                File(dir, fileName).takeIf { it.isFile }?.delete()
            }
            indexFile(context).takeIf { it.isFile }?.delete()
            cachedIndex = emptyMap()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 把当前的自定义图标打成一个 zip 导出（index.json + icons 目录下的 png）。
     *
     * 返回写进压缩包的图标数量。导出后可以在另一台设备 / 卸载重装后导入还原。
     */
    fun exportArchive(context: Context, output: java.io.OutputStream): Int = synchronized(monitor) {
        val entries = index(context)
        val dir = directory(context)
        val zip = java.util.zip.ZipOutputStream(output)
        var written = 0
        try {
            entries.forEach { (componentKey, fileName) ->
                val file = File(dir, fileName)
                if (file.isFile) {
                    zip.putNextEntry(java.util.zip.ZipEntry("icons/$fileName"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    written++
                }
            }
            zip.putNextEntry(java.util.zip.ZipEntry("index.json"))
            zip.write(encodeCustomIconIndex(entries).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        } finally {
            zip.finish()
            zip.flush()
        }
        written
    }

    /**
     * 从 [exportArchive] 导出的 zip 还原自定义图标。
     *
     * 只接受 index.json 里登记过的文件名（不允许带路径），已存在的同名键会被
     * 导入的图覆盖；其余键保持不动。返回实际恢复的图标数量。
     */
    fun importArchive(context: Context, input: java.io.InputStream): Int = synchronized(monitor) {
        val dir = directory(context)
        if (!dir.isDirectory && !dir.mkdirs()) return@synchronized 0
        var indexBytes: ByteArray? = null
        val blobs = LinkedHashMap<String, ByteArray>()
        val zip = java.util.zip.ZipInputStream(input)
        while (true) {
            val entry = zip.nextEntry ?: break
            when {
                entry.name == "index.json" -> indexBytes = zip.readBytes()
                entry.name.startsWith("icons/") && entry.name.endsWith(".png") ->
                    blobs[entry.name.removePrefix("icons/")] = zip.readBytes()
            }
            zip.closeEntry()
        }
        val rawIndex = indexBytes ?: return@synchronized 0
        val imported = decodeCustomIconIndex(String(rawIndex, Charsets.UTF_8))
        val current = index(context).toMutableMap()
        var restored = 0
        imported.forEach { (componentKey, fileName) ->
            if (fileName.contains('/') || fileName.contains("\\") || fileName.contains("..")) {
                return@forEach
            }
            val bytes = blobs[fileName] ?: return@forEach
            try {
                File(dir, fileName).writeBytes(bytes)
                current[componentKey] = fileName
                restored++
            } catch (_: Exception) {
                // 单张失败不影响其它图标。
            }
        }
        if (restored > 0) {
            try {
                writeIndex(context, current)
            } catch (_: Exception) {
                return@synchronized 0
            }
        }
        restored
    }

    private fun index(context: Context): Map<String, String> {
        synchronized(monitor) {
            cachedIndex?.let { return it }
            val loaded = try {
                decodeCustomIconIndex(indexFile(context).readText(Charsets.UTF_8))
            } catch (_: Exception) {
                emptyMap()
            }
            cachedIndex = loaded
            return loaded
        }
    }

    private fun writeIndex(context: Context, entries: Map<String, String>) {
        val dir = directory(context)
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw IllegalStateException("cannot create $CUSTOM_ICON_DIRECTORY")
        }
        val target = indexFile(context)
        val temp = File(dir, "$INDEX_FILE.tmp")
        temp.writeText(encodeCustomIconIndex(entries), Charsets.UTF_8)
        if (!temp.renameTo(target)) {
            // 部分文件系统上 renameTo 不能覆盖已存在的目标，先删再换。
            target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                throw IllegalStateException("cannot replace $INDEX_FILE")
            }
        }
        cachedIndex = entries
    }

    /** 只缩不放：本来就比 [maxEdge] 小的图保持原样，避免无意义的重采样。 */
    private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
        val longestEdge = maxOf(source.width, source.height)
        if (longestEdge <= maxEdge) return source
        val scale = maxEdge.toFloat() / longestEdge
        return Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }
}

/**
 * 组件键对应的落盘文件名。
 *
 * 用哈希而不是 `packageName/activityName`：组件名里带 `/` 和 `.`，直接当文件名在
 * 部分 ROM 上会写失败；哈希同时保证同一个应用每次更新都覆盖同一张图。
 */
internal fun customIconFileName(componentKey: String): String =
    "icon_${sha256Hex(componentKey).take(32)}.png"

/** 索引文件的 JSON 文本。按键排序，便于人工核对与测试断言。 */
internal fun encodeCustomIconIndex(entries: Map<String, String>): String {
    val icons = JSONObject()
    entries.toSortedMap().forEach { (componentKey, fileName) ->
        icons.put(componentKey, fileName)
    }
    return JSONObject()
        .put("version", INDEX_VERSION)
        .put(INDEX_ICONS, icons)
        .toString()
}

/**
 * 解析索引文件。
 *
 * 任何解析失败都退化成空索引而不是抛异常：这个文件是启动路径上的旁路数据，
 * 一份坏掉的 JSON 不该让整个桌面图标都起不来。
 */
internal fun decodeCustomIconIndex(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val root = try {
        JSONObject(raw)
    } catch (_: Exception) {
        return emptyMap()
    }
    val icons = root.optJSONObject(INDEX_ICONS) ?: return emptyMap()
    val names = icons.names() ?: return emptyMap()
    val decoded = LinkedHashMap<String, String>(names.length())
    for (index in 0 until names.length()) {
        val componentKey = names.optString(index)
        val fileName = icons.optString(componentKey)
        if (componentKey.isNotBlank() && fileName.isNotBlank()) {
            decoded[componentKey] = fileName
        }
    }
    return decoded
}

private fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
