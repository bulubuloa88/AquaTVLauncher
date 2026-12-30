package com.auratv.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import com.auratv.launcher.model.AppItem
import com.auratv.launcher.model.CategoryRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppRepository(private val context: Context, private val prefs: LauncherPrefs) {

    private val pm: PackageManager = context.packageManager

    // Lightweight in-memory cache for fast scrolling without lag
    private val bannerCache = object : LruCache<String, Drawable>(64) {}
    private val iconCache = object : LruCache<String, Drawable>(96) {}

    suspend fun loadAllApps(): List<AppItem> = withContext(Dispatchers.IO) {
        val ownPackage = context.packageName
        val appMap = LinkedHashMap<String, AppItem>()

        // 1. Query Android TV Leanback apps first
        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val tvResolveInfos = pm.queryIntentActivities(tvIntent, 0)
        for (ri in tvResolveInfos) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ownPackage) continue
            val launchIntent = pm.getLeanbackLaunchIntentForPackage(pkg)
                ?: pm.getLaunchIntentForPackage(pkg)
                ?: continue
            val appInfo = ri.activityInfo.applicationInfo
            val hasBanner = ri.activityInfo.banner != 0 || appInfo.banner != 0
            val isGame = isGameApp(appInfo)
            val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg

            appMap[pkg] = AppItem(
                packageName = pkg,
                activityName = ri.activityInfo.name,
                label = label,
                isTvApp = true,
                isGame = isGame,
                hasBanner = hasBanner,
                launchIntent = launchIntent
            )
        }

        // 2. Query standard Launcher apps (sideloaded / mobile apps)
        val mobileIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val mobileResolveInfos = pm.queryIntentActivities(mobileIntent, 0)
        for (ri in mobileResolveInfos) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ownPackage || appMap.containsKey(pkg)) continue
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: continue
            val appInfo = ri.activityInfo.applicationInfo
            val hasBanner = ri.activityInfo.banner != 0 || appInfo.banner != 0
            val isGame = isGameApp(appInfo)
            val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg

            appMap[pkg] = AppItem(
                packageName = pkg,
                activityName = ri.activityInfo.name,
                label = label,
                isTvApp = false,
                isGame = isGame,
                hasBanner = hasBanner,
                launchIntent = launchIntent
            )
        }

        appMap.values.sortedBy { it.label.lowercase() }
    }

    fun buildCategories(allApps: List<AppItem>): List<CategoryRow> {
        val hidden = prefs.getHiddenApps()
        val visibleApps = allApps.filterNot { hidden.contains(it.packageName) }
        val appByPkg = visibleApps.associateBy { it.packageName }

        val rows = mutableListOf<CategoryRow>()

        // 1. Favorites
        if (prefs.isCategoryVisible(LauncherPrefs.CAT_FAVORITES)) {
            val favPackages = prefs.getFavorites()
            val favApps = favPackages.mapNotNull { appByPkg[it] }
            if (favApps.isNotEmpty()) {
                rows.add(
                    CategoryRow(
                        id = LauncherPrefs.CAT_FAVORITES,
                        title = "Yêu thích",
                        apps = favApps
                    )
                )
            }
        }

        // 2. Custom Categories
        for ((catId, catTitle) in prefs.getCustomCategories()) {
            if (!prefs.isCategoryVisible(catId)) continue
            val catPkgs = prefs.getCustomCategoryApps(catId)
            val catApps = applyCustomOrder(catId, catPkgs.mapNotNull { appByPkg[it] })
            if (catApps.isNotEmpty()) {
                rows.add(CategoryRow(id = catId, title = catTitle, apps = catApps, isCustom = true))
            }
        }

        // 3. TV Apps (non-games)
        if (prefs.isCategoryVisible(LauncherPrefs.CAT_TV_APPS)) {
            val tvApps = applyCustomOrder(
                LauncherPrefs.CAT_TV_APPS,
                visibleApps.filter { it.isTvApp && !it.isGame }
            )
            if (tvApps.isNotEmpty()) {
                rows.add(CategoryRow(id = LauncherPrefs.CAT_TV_APPS, title = "Ứng dụng TV", apps = tvApps))
            }
        }

        // 4. Games
        if (prefs.isCategoryVisible(LauncherPrefs.CAT_GAMES)) {
            val games = applyCustomOrder(
                LauncherPrefs.CAT_GAMES,
                visibleApps.filter { it.isGame }
            )
            if (games.isNotEmpty()) {
                rows.add(CategoryRow(id = LauncherPrefs.CAT_GAMES, title = "Trò chơi", apps = games))
            }
        }

        // 5. Mobile / Sideloaded Apps
        if (prefs.isCategoryVisible(LauncherPrefs.CAT_MOBILE_APPS)) {
            val mobileApps = applyCustomOrder(
                LauncherPrefs.CAT_MOBILE_APPS,
                visibleApps.filter { !it.isTvApp && !it.isGame }
            )
            if (mobileApps.isNotEmpty()) {
                rows.add(
                    CategoryRow(
                        id = LauncherPrefs.CAT_MOBILE_APPS,
                        title = "Ứng dụng cài ngoài",
                        apps = mobileApps
                    )
                )
            }
        }

        // Fallback if everything was empty/hidden except apps exist
        if (rows.isEmpty() && visibleApps.isNotEmpty()) {
            rows.add(CategoryRow(id = "all", title = "Tất cả ứng dụng", apps = visibleApps))
        }

        return rows
    }

    private fun applyCustomOrder(categoryId: String, apps: List<AppItem>): List<AppItem> {
        val savedOrder = prefs.getRowOrder(categoryId)
        if (savedOrder.isEmpty()) return apps
        val orderMap = savedOrder.withIndex().associate { it.value to it.index }
        return apps.sortedWith(
            compareBy<AppItem> { orderMap[it.packageName] ?: Int.MAX_VALUE }
                .thenBy { it.label.lowercase() }
        )
    }

    fun moveAppInRow(categoryId: String, currentList: List<AppItem>, packageName: String, delta: Int) {
        val pkgs = currentList.map { it.packageName }.toMutableList()
        val idx = pkgs.indexOf(packageName)
        if (idx == -1) return
        val newIdx = (idx + delta).coerceIn(0, pkgs.lastIndex)
        if (idx == newIdx) return
        val item = pkgs.removeAt(idx)
        pkgs.add(newIdx, item)

        when (categoryId) {
            LauncherPrefs.CAT_FAVORITES -> prefs.setFavorites(pkgs)
            else -> prefs.setRowOrder(categoryId, pkgs)
        }
    }

    fun getBannerDrawable(app: AppItem): Drawable? {
        bannerCache.get(app.packageName)?.let { return it }
        val drawable = try {
            val banner = pm.getApplicationBanner(app.packageName)
                ?: pm.getActivityBanner(app.launchIntent)
            banner
        } catch (_: Exception) {
            null
        }
        if (drawable != null) {
            bannerCache.put(app.packageName, drawable)
        }
        return drawable
    }

    fun getIconDrawable(app: AppItem): Drawable? {
        iconCache.get(app.packageName)?.let { return it }
        val drawable = try {
            pm.getApplicationIcon(app.packageName)
        } catch (_: Exception) {
            null
        }
        if (drawable != null) {
            iconCache.put(app.packageName, drawable)
        }
        return drawable
    }

    fun clearCaches() {
        bannerCache.evictAll()
        iconCache.evictAll()
    }

    private fun isGameApp(appInfo: ApplicationInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo.category == ApplicationInfo.CATEGORY_GAME) {
            return true
        }
        @Suppress("DEPRECATION")
        return (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }

    companion object {
        fun drawableToBitmap(drawable: Drawable, width: Int, height: Int): Bitmap {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                return drawable.bitmap
            }
            val bmp = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            return bmp
        }
    }
}
