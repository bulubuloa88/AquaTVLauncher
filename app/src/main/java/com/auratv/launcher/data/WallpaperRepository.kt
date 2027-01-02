package com.auratv.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Environment
import com.auratv.launcher.model.WallpaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class WallpaperRepository(private val context: Context) {

    companion object {
        // [v1.0.7] ID chủ đề hình nền lấy từ ảnh lưu cục bộ trong TV / USB
        const val THEME_LOCAL_CUSTOM = "local_custom"

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp")

        val THEMES = listOf(
            // [v1.0.7] Thêm mục Hình nền Local (Ảnh trong bộ nhớ TV / USB)
            WallpaperTheme(
                id = THEME_LOCAL_CUSTOM,
                name = "Ảnh từ bộ nhớ TV (Local)",
                startColor = 0xFF0F172A.toInt(),
                centerColor = 0xFF1E293B.toInt(),
                endColor = 0xFF020617.toInt()
            ),
            WallpaperTheme(
                id = "bing_daily",
                name = "Bing HD hàng ngày (Tự động)",
                startColor = 0xFF0F172A.toInt(),
                centerColor = 0xFF1E293B.toInt(),
                endColor = 0xFF020617.toInt(),
                isOnlineBing = true
            ),
            WallpaperTheme(
                id = "midnight_aurora",
                name = "Cực quang đêm (Midnight Aurora)",
                startColor = 0xFF0A192F.toInt(),
                centerColor = 0xFF112240.toInt(),
                endColor = 0xFF020C1B.toInt()
            ),
            WallpaperTheme(
                id = "deep_ocean",
                name = "Đại dương sâu (Deep Ocean)",
                startColor = 0xFF0B2545.toInt(),
                centerColor = 0xFF134074.toInt(),
                endColor = 0xFF081421.toInt()
            ),
            WallpaperTheme(
                id = "carbon_minimal",
                name = "Carbon tối giản",
                startColor = 0xFF1C1C22.toInt(),
                centerColor = 0xFF121216.toInt(),
                endColor = 0xFF09090B.toInt()
            ),
            WallpaperTheme(
                id = "violet_nebula",
                name = "Tinh vân tím (Nebula)",
                startColor = 0xFF1E1035.toInt(),
                centerColor = 0xFF2E1065.toInt(),
                endColor = 0xFF090514.toInt()
            ),
            WallpaperTheme(
                id = "emerald_forest",
                name = "Rừng đêm (Emerald)",
                startColor = 0xFF062C24.toInt(),
                centerColor = 0xFF0B3B31.toInt(),
                endColor = 0xFF041411.toInt()
            ),
            WallpaperTheme(
                id = "sunset_dusk",
                name = "Hoàng hôn trầm (Dusk)",
                startColor = 0xFF2D142C.toInt(),
                centerColor = 0xFF511845.toInt(),
                endColor = 0xFF120814.toInt()
            ),
            WallpaperTheme(
                id = "oled_black",
                name = "Đen tuyền OLED",
                startColor = 0xFF000000.toInt(),
                centerColor = 0xFF050507.toInt(),
                endColor = 0xFF000000.toInt()
            )
        )
    }

    // [v1.0.7] File lưu bản sao hình nền local (tối đa 1920x1080) trong bộ nhớ riêng của app để không bị mất khi rút USB
    private fun localWallpaperFile(): File = File(context.filesDir, "custom_wallpaper.jpg")

    fun hasLocalWallpaper(): Boolean = localWallpaperFile().exists()

    fun getThemeById(id: String): WallpaperTheme =
        THEMES.firstOrNull { it.id == id } ?: THEMES[2]

    fun createGradientDrawable(theme: WallpaperTheme): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(theme.startColor, theme.centerColor, theme.endColor)
        )
    }

    // [v1.0.7] Tải hình nền local đã lưu trên luồng nền IO
    suspend fun loadLocalWallpaper(): Bitmap? = withContext(Dispatchers.IO) {
        val file = localWallpaperFile()
        if (!file.exists()) return@withContext null
        try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    // [v1.0.7] Đọc ảnh từ content:// URI (File Picker hệ thống), nén/resize tối đa 1920x1080 và lưu vào app
    suspend fun saveLocalWallpaperFromUri(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            saveSampledWallpaperBytes(bytes)
        } catch (_: Exception) {
            null
        }
    }

    // [v1.0.7] Đọc ảnh từ file cục bộ (quét trong bộ nhớ TV / USB), resize tối đa 1920x1080 và lưu vào app
    suspend fun saveLocalWallpaperFromFile(file: File): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (!file.exists() || !file.canRead()) return@withContext null
            saveSampledWallpaperBytes(file.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    // [v1.0.7] Quét các thư mục ảnh phổ biến trên Android TV (Pictures, Download, DCIM, Wallpapers và ổ USB gắn ngoài)
    suspend fun scanLocalImages(): List<File> = withContext(Dispatchers.IO) {
        val results = mutableListOf<File>()
        val roots = mutableListOf<File>()

        val extRoot = Environment.getExternalStorageDirectory()
        if (extRoot != null && extRoot.exists()) {
            roots.add(File(extRoot, "Pictures"))
            roots.add(File(extRoot, "Download"))
            roots.add(File(extRoot, "DCIM"))
            roots.add(File(extRoot, "Wallpapers"))
            roots.add(extRoot)
        }

        // Quét thêm USB / thẻ nhớ gắn ngoài tại /storage
        val storageDir = File("/storage")
        storageDir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name != "emulated" && child.name != "self" && child.canRead()) {
                roots.add(child)
            }
        }

        val visited = HashSet<String>()
        for (dir in roots) {
            scanDirRecursive(dir, depth = 0, maxDepth = 2, visited = visited, out = results)
            if (results.size >= 80) break
        }
        results.sortedByDescending { it.lastModified() }
    }

    private fun scanDirRecursive(
        dir: File,
        depth: Int,
        maxDepth: Int,
        visited: HashSet<String>,
        out: MutableList<File>
    ) {
        if (depth > maxDepth || out.size >= 80 || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
        val canonical = try { dir.canonicalPath } catch (_: Exception) { dir.absolutePath }
        if (!visited.add(canonical)) return

        val files = dir.listFiles() ?: return
        for (f in files) {
            if (out.size >= 80) break
            if (f.name.startsWith(".")) continue
            if (f.isFile) {
                val ext = f.extension.lowercase()
                if (ext in IMAGE_EXTENSIONS && f.length() > 4096) {
                    out.add(f)
                }
            } else if (f.isDirectory && depth < maxDepth) {
                scanDirRecursive(f, depth + 1, maxDepth, visited, out)
            }
        }
    }

    private fun saveSampledWallpaperBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var inSampleSize = 1
        while ((bounds.outWidth / inSampleSize) > 1920 || (bounds.outHeight / inSampleSize) > 1080) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        FileOutputStream(localWallpaperFile()).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        return bmp
    }

    suspend fun loadBingWallpaper(index: Int = 0): Bitmap? = withContext(Dispatchers.IO) {
        val cacheFile = File(context.cacheDir, "bing_wp_${index % 8}.jpg")
        if (cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < 12 * 3600 * 1000L) {
            BitmapFactory.decodeFile(cacheFile.absolutePath)?.let { return@withContext it }
        }

        try {
            val apiUrl = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=${index % 8}&n=1&mkt=en-US"
            val jsonStr = httpGetString(apiUrl) ?: return@withContext loadFallbackCache(cacheFile)
            val images = JSONObject(jsonStr).getJSONArray("images")
            if (images.length() == 0) return@withContext loadFallbackCache(cacheFile)
            val relativeUrl = images.getJSONObject(0).getString("url")
            val fullUrl = "https://www.bing.com$relativeUrl"

            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode in 200..299) {
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                FileOutputStream(cacheFile).use { it.write(bytes) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else {
                conn.disconnect()
                loadFallbackCache(cacheFile)
            }
        } catch (_: Exception) {
            loadFallbackCache(cacheFile)
        }
    }

    private fun loadFallbackCache(file: File): Bitmap? {
        return if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    private fun httpGetString(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "AuraTVLauncher/1.0")
            }
            if (conn.responseCode in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
