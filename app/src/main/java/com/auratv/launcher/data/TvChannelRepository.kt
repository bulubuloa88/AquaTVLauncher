package com.auratv.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.tv.TvContract
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.auratv.launcher.model.CategoryRow
import com.auratv.launcher.model.TvChannelProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class TvChannelRepository(private val context: Context) {

    companion object {
        // [v1.0.4] Dùng trực tiếp TvContract.Channels.CONTENT_URI chuẩn của Android TV
        private val URI_CHANNELS = TvContract.Channels.CONTENT_URI
        private val URI_WATCH_NEXT = Uri.parse("content://android.media.tv/watch_next_program")
        private val URI_PREVIEW_PROGRAMS = Uri.parse("content://android.media.tv/preview_program")

        // [v1.0.4] Khai báo tên 2 quyền đọc kênh TV để yêu cầu runtime permission & kiểm tra trạng thái
        const val PERM_READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"
        const val PERM_READ_EPG_DATA = "com.android.providers.tv.permission.READ_EPG_DATA"
    }

    private val posterCache = object : LruCache<String, Bitmap>(48) {}

    data class ChannelRowInfo(
        val key: String,
        val title: String,
        val programs: List<TvChannelProgram>
    )

    // [v1.0.4] Thêm ChannelLoadResult để trả về cả thông báo trạng thái & cờ thiếu quyền (hiển thị trong Cài đặt)
    data class ChannelLoadResult(
        val channels: List<ChannelRowInfo>,
        val statusMessage: String,
        val permissionDenied: Boolean = false
    )

    suspend fun loadAllChannels(): ChannelLoadResult = withContext(Dispatchers.IO) {
        val result = mutableListOf<ChannelRowInfo>()
        var permissionDenied = false
        var lastError: String? = null

        // 1. Watch Next ("Xem tiếp") — always pass null selection/sortOrder for TvProvider compatibility
        val watchNext = queryWatchNext { err, denied ->
            if (denied) permissionDenied = true
            if (err != null) lastError = err
        }
        if (watchNext.isNotEmpty()) {
            result.add(
                ChannelRowInfo(
                    key = "watch_next",
                    title = "Xem tiếp (Watch Next)",
                    programs = watchNext
                )
            )
        }

        // [v1.0.4] Sửa lỗi truy vấn TvProvider: truyền selection = null, sortOrder = null (bản cũ truyền "type = ?" bị TvProvider chặn)
        // Sau khi đọc cursor mới lọc type == "TYPE_PREVIEW" bằng Kotlin
        try {
            val cursor = context.contentResolver.query(
                URI_CHANNELS,
                null,
                null,
                null,
                null
            )
            cursor?.use { c ->
                val idxId = c.getColumnIndex("_id")
                val idxName = c.getColumnIndex("display_name")
                val idxPkg = c.getColumnIndex("package_name")
                val idxType = c.getColumnIndex("type")

                while (c.moveToNext()) {
                    val type = if (idxType >= 0) c.getString(idxType) ?: "" else ""
                    if (type.isNotEmpty() && type != "TYPE_PREVIEW") continue

                    val channelId = if (idxId >= 0) c.getLong(idxId) else continue
                    val rawName = if (idxName >= 0) c.getString(idxName)?.trim() ?: "" else ""
                    val pkg = if (idxPkg >= 0) c.getString(idxPkg) ?: "" else ""

                    val programs = queryPreviewPrograms(channelId, pkg)
                    if (programs.isEmpty()) continue

                    val appLabel = getAppLabel(pkg)
                    val title = when {
                        rawName.isNotEmpty() && appLabel.isNotEmpty() &&
                            !rawName.contains(appLabel, ignoreCase = true) -> "$appLabel • $rawName"
                        rawName.isNotEmpty() -> rawName
                        appLabel.isNotEmpty() -> appLabel
                        else -> "Kênh #$channelId"
                    }

                    result.add(
                        ChannelRowInfo(
                            key = "ch_$channelId",
                            title = title,
                            programs = programs
                        )
                    )
                }
            }
        } catch (se: SecurityException) {
            permissionDenied = true
            lastError = se.message
        } catch (e: Exception) {
            lastError = e.message
        }

        val status = when {
            result.isNotEmpty() -> "Tìm thấy ${result.size} kênh"
            permissionDenied -> "Chưa có quyền đọc kênh TV (cần đặt làm Launcher mặc định hoặc cấp quyền qua ADB)"
            lastError != null -> "Không đọc được kênh: $lastError"
            else -> "Thiết bị chưa có nội dung kênh nào từ các app TV"
        }

        ChannelLoadResult(
            channels = result,
            statusMessage = status,
            permissionDenied = permissionDenied
        )
    }

    // [v1.0.5] Sắp xếp danh sách kênh Android TV theo thứ tự người dùng đã tùy chỉnh
    fun sortChannelsByPrefs(channels: List<ChannelRowInfo>, prefs: LauncherPrefs): List<ChannelRowInfo> {
        val savedOrder = prefs.getTvChannelOrder()
        if (savedOrder.isEmpty()) return channels
        val orderMap = savedOrder.withIndex().associate { it.value to it.index }
        return channels.sortedWith(
            compareBy<ChannelRowInfo> { orderMap[it.key] ?: Int.MAX_VALUE }
        )
    }

    // [v1.0.5] Di chuyển vị trí một Home Screen Channel lên/xuống và lưu lại
    fun moveChannel(
        channels: List<ChannelRowInfo>,
        prefs: LauncherPrefs,
        channelKey: String,
        delta: Int
    ) {
        val sorted = sortChannelsByPrefs(channels, prefs).map { it.key }.toMutableList()
        val idx = sorted.indexOf(channelKey)
        if (idx == -1) return
        val newIdx = (idx + delta).coerceIn(0, sorted.lastIndex)
        if (idx == newIdx) return
        val item = sorted.removeAt(idx)
        sorted.add(newIdx, item)
        prefs.setTvChannelOrder(sorted)
    }

    // [v1.0.5] Đưa một Home Screen Channel lên vị trí đầu tiên
    fun moveChannelToTop(channels: List<ChannelRowInfo>, prefs: LauncherPrefs, channelKey: String) {
        val sorted = sortChannelsByPrefs(channels, prefs).map { it.key }.toMutableList()
        if (sorted.remove(channelKey)) {
            sorted.add(0, channelKey)
            prefs.setTvChannelOrder(sorted)
        }
    }

    fun toVisibleCategoryRows(channels: List<ChannelRowInfo>, prefs: LauncherPrefs): List<CategoryRow> {
        if (!prefs.showTvChannels) return emptyList()
        return sortChannelsByPrefs(channels, prefs)
            .filter { prefs.isTvChannelVisible(it.key) && it.programs.isNotEmpty() }
            .map { ch ->
                CategoryRow(
                    id = ch.key,
                    title = ch.title,
                    channelPrograms = ch.programs,
                    isTvChannel = true
                )
            }
    }

    private fun queryWatchNext(onError: (String?, Boolean) -> Unit): List<TvChannelProgram> {
        val list = mutableListOf<TvChannelProgram>()
        try {
            context.contentResolver.query(
                URI_WATCH_NEXT,
                null,
                null,
                null,
                null
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex("_id")
                val idxPkg = cursor.getColumnIndex("package_name")
                val idxTitle = cursor.getColumnIndex("title")
                val idxDesc = cursor.getColumnIndex("short_description")
                val idxPoster = cursor.getColumnIndex("poster_art_uri")
                val idxThumb = cursor.getColumnIndex("thumbnail_uri")
                val idxIntent = cursor.getColumnIndex("intent_uri")

                while (cursor.moveToNext() && list.size < 25) {
                    val title = if (idxTitle >= 0) cursor.getString(idxTitle)?.trim() ?: "" else ""
                    val poster = (if (idxPoster >= 0) cursor.getString(idxPoster) else null)
                        ?: (if (idxThumb >= 0) cursor.getString(idxThumb) else null)
                    if (title.isEmpty() && poster.isNullOrEmpty()) continue

                    list.add(
                        TvChannelProgram(
                            id = if (idxId >= 0) cursor.getLong(idxId) else 0L,
                            channelId = -1L,
                            packageName = if (idxPkg >= 0) cursor.getString(idxPkg) ?: "" else "",
                            title = title,
                            description = if (idxDesc >= 0) cursor.getString(idxDesc) ?: "" else "",
                            posterUri = poster,
                            intentUri = if (idxIntent >= 0) cursor.getString(idxIntent) else null
                        )
                    )
                }
            }
        } catch (se: SecurityException) {
            onError(se.message, true)
        } catch (e: Exception) {
            onError(e.message, false)
        }
        return list
    }

    private fun queryPreviewPrograms(channelId: Long, fallbackPkg: String): List<TvChannelProgram> {
        val list = mutableListOf<TvChannelProgram>()
        try {
            // [v1.0.4] Sửa lỗi truy vấn chương trình kênh: dùng query parameter ?channel=<id> thay vì SQL selection "channel_id = ?"
            val uri = URI_PREVIEW_PROGRAMS.buildUpon()
                .appendQueryParameter("channel", channelId.toString())
                .build()

            context.contentResolver.query(
                uri,
                null,
                null,
                null,
                null
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex("_id")
                val idxPkg = cursor.getColumnIndex("package_name")
                val idxTitle = cursor.getColumnIndex("title")
                val idxDesc = cursor.getColumnIndex("short_description")
                val idxPoster = cursor.getColumnIndex("poster_art_uri")
                val idxThumb = cursor.getColumnIndex("thumbnail_uri")
                val idxIntent = cursor.getColumnIndex("intent_uri")

                while (cursor.moveToNext() && list.size < 25) {
                    val title = if (idxTitle >= 0) cursor.getString(idxTitle)?.trim() ?: "" else ""
                    val poster = (if (idxPoster >= 0) cursor.getString(idxPoster) else null)
                        ?: (if (idxThumb >= 0) cursor.getString(idxThumb) else null)
                    if (title.isEmpty() && poster.isNullOrEmpty()) continue

                    val pkg = (if (idxPkg >= 0) cursor.getString(idxPkg) else null).orEmpty()
                        .ifEmpty { fallbackPkg }

                    list.add(
                        TvChannelProgram(
                            id = if (idxId >= 0) cursor.getLong(idxId) else 0L,
                            channelId = channelId,
                            packageName = pkg,
                            title = title,
                            description = if (idxDesc >= 0) cursor.getString(idxDesc) ?: "" else "",
                            posterUri = poster,
                            intentUri = if (idxIntent >= 0) cursor.getString(idxIntent) else null
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun getAppLabel(packageName: String): String {
        if (packageName.isEmpty()) return ""
        return try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            ""
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun loadPosterBitmap(uriStr: String): Bitmap? {
        posterCache.get(uriStr)?.let { return it }
        return withContext(Dispatchers.IO) {
            val bmp = try {
                if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                    val conn = (URL(uriStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        setRequestProperty("User-Agent", "AquaTVLauncher/1.0")
                    }
                    val bytes = if (conn.responseCode in 200..299) {
                        conn.inputStream.use { it.readBytes() }
                    } else null
                    conn.disconnect()
                    bytes?.let { decodeSampledBytes(it, 480, 270) }
                } else {
                    val uri = Uri.parse(uriStr)
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        decodeSampledBytes(bytes, 480, 270)
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (bmp != null) {
                posterCache.put(uriStr, bmp)
            }
            bmp
        }
    }

    private fun decodeSampledBytes(bytes: ByteArray, reqWidth: Int, reqHeight: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var inSampleSize = 1
        val height = opts.outHeight
        val width = opts.outWidth
        if (height > reqHeight || width > reqWidth) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }
}
