package com.auratv.launcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.auratv.launcher.data.LauncherPrefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = LauncherPrefs(context)
            val autoStartPkg = prefs.autoStartPackage
            if (autoStartPkg.isNotEmpty()) {
                val pm = context.packageManager
                val launch = pm.getLeanbackLaunchIntentForPackage(autoStartPkg)
                    ?: pm.getLaunchIntentForPackage(autoStartPkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(launch)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}
