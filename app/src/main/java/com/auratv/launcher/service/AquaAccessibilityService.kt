package com.auratv.launcher.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.auratv.launcher.MainActivity
import com.auratv.launcher.data.LauncherPrefs

// [v1.0.5] Dịch vụ Hỗ trợ tiếp cận (Accessibility) giống Projectivy Launcher:
// Bắt phím HOME trên remote và tự quay về AquaTV-Launcher khi hệ thống nhảy về launcher gốc.
class AquaAccessibilityService : AccessibilityService() {

    private lateinit var prefs: LauncherPrefs
    private var lastRedirectTime = 0L

    companion object {
        // Danh sách các package launcher gốc phổ biến trên Android TV / Google TV / TV Box
        private val STOCK_TV_LAUNCHERS = setOf(
            "com.google.android.tvlauncher",
            "com.google.android.apps.tv.launcherx",
            "com.android.tv.launcher",
            "com.google.android.leanbacklauncher",
            "com.xiaomi.mitv.tvlauncher",
            "com.amazon.tv.launcher"
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = LauncherPrefs(this)
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (!::prefs.isInitialized) prefs = LauncherPrefs(this)

        if (prefs.overrideDefaultLauncher &&
            event.keyCode == KeyEvent.KEYCODE_HOME &&
            event.action == KeyEvent.ACTION_DOWN
        ) {
            launchAquaHome()
            return true
        }
        return super.onKeyEvent(event)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!::prefs.isInitialized) prefs = LauncherPrefs(this)
        if (!prefs.overrideDefaultLauncher) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg in STOCK_TV_LAUNCHERS) {
            val now = System.currentTimeMillis()
            if (now - lastRedirectTime > 600L) {
                lastRedirectTime = now
                launchAquaHome()
            }
        }
    }

    override fun onInterrupt() {
    }

    private fun launchAquaHome() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
