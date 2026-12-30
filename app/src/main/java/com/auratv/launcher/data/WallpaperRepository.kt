package com.auratv.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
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
        val THEMES = listOf(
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

    fun getThemeById(id: String): WallpaperTheme =
        THEMES.firstOrNull { it.id == id } ?: THEMES[1]

    fun createGradientDrawable(theme: WallpaperTheme): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(theme.startColor, theme.centerColor, theme.endColor)
        )
    }

    suspend fun loadBingWallpaper(index: Int = 0): Bitmap? = withContext(Dispatchers.IO) {
        val cacheFile = File(context.cacheDir, "bing_wp_${index % 8}.jpg")
        // Reuse cached file if less than 12 hours old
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
