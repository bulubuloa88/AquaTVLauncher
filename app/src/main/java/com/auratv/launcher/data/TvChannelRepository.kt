package com.auratv.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.auratv.launcher.model.CategoryRow
import com.auratv.launcher.model.TvChannelProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class TvChannelRepository(private val context: Context) {

    companion object {
        private val URI_CHANNELS = Uri.parse("content://android.media.tv/channel")
        private val URI_PREVIEW_PROGRAMS = Uri.parse("content://android.media.tv/preview_program")
        private val URI_WATCH_NEXT = Uri.parse("content://android.media.tv/watch_next_program")
    }

    private val posterCache = object : LruCache<String, Bitmap>(48) {}

    data class ChannelRowInfo(
        val key: String,
        val title: String,
        val programs: List<TvChannelProgram>
    )

    suspend fun loadAllChannels(): List<ChannelRowInfo> = withContext(Dispatchers.IO) {
        val result = mutableListOf<ChannelRowInfo>()

        // 1. Watch Next ("Xem tiếp")
        val watchNext = queryWatchNext()
        if (watchNext.isNotEmpty()) {
            result.add(
                ChannelRowInfo(
                    key = "watch_next",
                    title = "Xem tiếp (Watch Next)",
                    programs = watchNext
                )
            )
        }

        // 2. Preview Channels from Android TV apps (YouTube, Netflix, SmartTube, Plex, FPT Play...)
        try {
            val projection = arrayOf("_id", "display_name", "package_name", "type", "browsable")
            context.contentResolver.query(
                URI_CHANNELS,
                projection,
                "type = ?",
                arrayOf("TYPE_PREVIEW"),
                "_id ASC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex("_id")
                val idxName = cursor.getColumnIndex("display_name")
                val idxPkg = cursor.getColumnIndex("package_name")

                while (cursor.moveToNext()) {
                    val channelId = if (idxId >= 0) cursor.getLong(idxId) else continue
                    val rawName = if (idxName >= 0) cursor.getString(idxName)?.trim() ?: "" else ""
                    val pkg = if (idxPkg >= 0) cursor.getString(idxPkg) ?: "" else ""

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
        } catch (_: SecurityException) {
            // Device doesn't grant READ_EPG_DATA or isn't Android TV
        } catch (_: Exception) {
        }

        result
    }

    fun toVisibleCategoryRows(channels: List<ChannelRowInfo>, prefs: LauncherPrefs): List<CategoryRow> {
        if (!prefs.showTvChannels) return emptyList()
        return channels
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

    private fun queryWatchNext(): List<TvChannelProgram> {
        val list = mutableListOf<TvChannelProgram>()
        try {
            val projection = arrayOf(
                "_id", "package_name", "title", "short_description", "poster_art_uri", "intent_uri"
            )
            context.contentResolver.query(
                URI_WATCH_NEXT,
                projection,
                null,
                null,
                "_id DESC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex("_id")
                val idxPkg = cursor.getColumnIndex("package_name")
                val idxTitle = cursor.getColumnIndex("title")
                val idxDesc = cursor.getColumnIndex("short_description")
                val idxPoster = cursor.getColumnIndex("poster_art_uri")
                val idxIntent = cursor.getColumnIndex("intent_uri")

                while (cursor.moveToNext() && list.size < 25) {
                    val title = if (idxTitle >= 0) cursor.getString(idxTitle)?.trim() ?: "" else ""
                    val poster = if (idxPoster >= 0) cursor.getString(idxPoster) else null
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
        } catch (_: Exception) {
        }
        return list
    }

    private fun queryPreviewPrograms(channelId: Long, fallbackPkg: String): List<TvChannelProgram> {
        val list = mutableListOf<TvChannelProgram>()
        try {
            val projection = arrayOf(
                "_id", "package_name", "title", "short_description", "poster_art_uri", "intent_uri"
            )
            context.contentResolver.query(
                URI_PREVIEW_PROGRAMS,
                projection,
                "channel_id = ?",
                arrayOf(channelId.toString()),
                "weight DESC, _id ASC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex("_id")
                val idxPkg = cursor.getColumnIndex("package_name")
                val idxTitle = cursor.getColumnIndex("title")
                val idxDesc = cursor.getColumnIndex("short_description")
                val idxPoster = cursor.getColumnIndex("poster_art_uri")
                val idxIntent = cursor.getColumnIndex("intent_uri")

                while (cursor.moveToNext() && list.size < 25) {
                    val title = if (idxTitle >= 0) cursor.getString(idxTitle)?.trim() ?: "" else ""
                    val poster = if (idxPoster >= 0) cursor.getString(idxPoster) else null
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
