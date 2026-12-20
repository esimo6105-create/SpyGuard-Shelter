package com.spyguard.app

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build

/**
 * Enumerates every installed package and builds the full [AppInfo] record.
 * All work here is read-only; nothing is modified without an explicit user action.
 */
object Scanner {

    @Suppress("DEPRECATION")
    fun scan(context: Context, includeSystem: Boolean = false): List<AppInfo> {
        val pm = context.packageManager
        val specials = SpecialAccess.collect(context, pm)
        val result = ArrayList<AppInfo>()

        val packages: List<PackageInfo> = try {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        } catch (t: Throwable) {
            emptyList()
        }

        for (info in packages) {
            val app = info.applicationInfo ?: continue
            if (info.packageName == context.packageName) continue

            val system = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (system && !includeSystem) continue

            val perms = readPerms(info)
            val special = specials[info.packageName] ?: SpecialState()
            val installer = installerOf(pm, info.packageName)
            val risk = RiskEngine.evaluate(perms, special, info, app, installer)

            result.add(
                AppInfo(
                    label = safeLabel(pm, app),
                    pkg = info.packageName,
                    uid = app.uid,
                    versionName = info.versionName ?: "?",
                    targetSdk = app.targetSdkVersion,
                    installer = installer,
                    firstInstall = info.firstInstallTime,
                    lastUpdate = info.lastUpdateTime,
                    system = system,
                    enabled = app.enabled,
                    perms = perms,
                    special = special,
                    score = risk.score,
                    level = risk.level,
                    reasons = risk.reasons
                )
            )
        }

        result.sortWith(
            compareByDescending<AppInfo> { it.score }.thenBy { it.label.lowercase() }
        )
        return result
    }

    fun scanOne(context: Context, pkg: String): AppInfo? =
        scan(context, includeSystem = true).firstOrNull { it.pkg == pkg }

    private fun readPerms(info: PackageInfo): List<Perm> {
        val requested = info.requestedPermissions ?: return emptyList()
        val flags = info.requestedPermissionsFlags ?: IntArray(0)
        val out = ArrayList<Perm>(requested.size)
        for (i in requested.indices) {
            val granted = i < flags.size &&
                (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            out.add(Perm(requested[i], granted))
        }
        out.sortByDescending { Perms.weight(it.name) }
        return out
    }

    @Suppress("DEPRECATION")
    private fun installerOf(pm: PackageManager, pkg: String): String = try {
        if (Build.VERSION.SDK_INT >= 30) {
            pm.getInstallSourceInfo(pkg).installingPackageName ?: "unknown"
        } else {
            pm.getInstallerPackageName(pkg) ?: "unknown"
        }
    } catch (t: Throwable) {
        "unknown"
    }

    private fun safeLabel(pm: PackageManager, app: ApplicationInfo): String = try {
        app.loadLabel(pm).toString().ifBlank { app.packageName }
    } catch (t: Throwable) {
        app.packageName
    }
}
