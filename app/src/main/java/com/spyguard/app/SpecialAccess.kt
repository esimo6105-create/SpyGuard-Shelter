package com.spyguard.app

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Reads the "special" accesses that do not live in the normal permission list:
 * Accessibility, notification listeners, device admins, usage access, overlay,
 * install-unknown-sources and the three sensor app-ops.
 */
object SpecialAccess {

    @Suppress("DEPRECATION")
    fun collect(context: Context, pm: PackageManager): Map<String, SpecialState> {
        val result = HashMap<String, SpecialState>()
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager

        val accessibility = enabledServices(context, "enabled_accessibility_services")
        val listeners = enabledServices(context, "enabled_notification_listeners")
        val admins = activeAdmins(context)

        val uidOf = HashMap<String, Int>()
        val packages = pm.getInstalledPackages(0)
        for (info in packages) {
            val app = info.applicationInfo ?: continue
            uidOf[info.packageName] = app.uid
        }

        for ((pkg, uid) in uidOf) {
            result[pkg] = SpecialState(
                accessibility = accessibility.contains(pkg),
                notificationListener = listeners.contains(pkg),
                deviceAdmin = admins.contains(pkg),
                usageAccess = checkOp(appOps, AppOpsManager.OPSTR_GET_USAGE_STATS, uid, pkg),
                overlay = checkOp(appOps, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, pkg),
                installUnknown = if (Build.VERSION.SDK_INT >= 26)
                    checkOp(appOps, AppOpsManager.OPSTR_REQUEST_INSTALL_PACKAGES, uid, pkg) else false,
                cameraOp = checkOp(appOps, AppOpsManager.OPSTR_CAMERA, uid, pkg),
                micOp = checkOp(appOps, AppOpsManager.OPSTR_RECORD_AUDIO, uid, pkg),
                locationOp = checkOp(appOps, AppOpsManager.OPSTR_FINE_LOCATION, uid, pkg)
            )
        }
        return result
    }

    fun enabledServices(context: Context, key: String): Set<String> {
        val raw = try {
            Settings.Secure.getString(context.contentResolver, key)
        } catch (t: Throwable) {
            null
        } ?: return emptySet()

        return raw.split(':')
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.substringBefore('/') }
            .toSet()
    }

    @Suppress("DEPRECATION")
    fun activeAdmins(context: Context): Set<String> {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return emptySet()
        return dpm.activeAdmins?.mapNotNull { it.packageName }?.toSet() ?: emptySet()
    }

    @Suppress("DEPRECATION")
    private fun checkOp(appOps: AppOpsManager?, op: String, uid: Int, pkg: String): Boolean {
        if (appOps == null) return false
        return try {
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                appOps.unsafeCheckOpNoThrow(op, uid, pkg)
            } else {
                appOps.checkOpNoThrow(op, uid, pkg)
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (t: Throwable) {
            false
        }
    }
}
