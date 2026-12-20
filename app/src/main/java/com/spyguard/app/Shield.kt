package com.spyguard.app

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock

/**
 * Mock GPS: when SpyGuard is the selected mock-location app (Developer options, or
 * granted via root `appops set <pkg> android:mock_location allow`), every app asking
 * for a location receives these fake coordinates instead of the real ones.
 */
object MockGps {

    private val PROVIDERS = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)

    @Suppress("DEPRECATION")
    fun start(ctx: Context, lat: Double, lon: Double): String {
        val log = StringBuilder()
        if (RootShell.hasRoot()) {
            val out = RootShell.run("cmd appops set ${ctx.packageName} android:mock_location allow")
            log.append("appops mock_location: ").append(out.trim().ifEmpty { "ok" }).append('\n')
        }
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return "خدمة الموقع غير متاحة"

        for (provider in PROVIDERS) {
            try {
                lm.addTestProvider(
                    provider, false, false, false, false,
                    true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE
                )
            } catch (e: IllegalArgumentException) {
                // provider already registered by us
            } catch (e: SecurityException) {
                return "مرفوض: اختر SpyGuard كتطبيق موقع مزيف من خيارات المطور ← Select mock location app (أو استخدم الروت).\n${e.message}"
            }
            try {
                lm.setTestProviderEnabled(provider, true)
                lm.setTestProviderLocation(provider, buildLocation(provider, lat, lon))
                log.append("$provider → $lat, $lon\n")
            } catch (e: SecurityException) {
                return "مرفوض: ${e.message}"
            } catch (t: Throwable) {
                log.append("$provider: تعذّر (${t.message})\n")
            }
        }
        return log.toString().trim()
    }

    @Suppress("DEPRECATION")
    fun stop(ctx: Context): String {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return "خدمة الموقع غير متاحة"
        val log = StringBuilder()
        for (provider in PROVIDERS) {
            try {
                lm.setTestProviderEnabled(provider, false)
                lm.removeTestProvider(provider)
                log.append("$provider: أُوقف\n")
            } catch (t: Throwable) {
                log.append("$provider: ${t.message}\n")
            }
        }
        return log.toString().trim()
    }

    private fun buildLocation(provider: String, lat: Double, lon: Double): Location {
        val loc = Location(provider)
        loc.latitude = lat
        loc.longitude = lon
        loc.accuracy = 5f
        loc.time = System.currentTimeMillis()
        loc.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        return loc
    }
}

/**
 * Global lockdown: revokes every granted dangerous permission and denies the
 * sensitive app-ops (camera, mic, location, overlay, usage access, install-unknown)
 * for a chosen set of apps, then force-stops them.
 */
object Lockdown {

    fun targetsAll(apps: List<AppInfo>): List<AppInfo> = apps

    fun targetsRisky(apps: List<AppInfo>): List<AppInfo> = apps.filter { it.score >= 46 }

    fun apply(ctx: Context, apps: List<AppInfo>): String {
        val out = StringBuilder()
        val batch = ArrayList<String>()
        var batchLen = 0

        fun flush() {
            if (batch.isEmpty()) return
            val res = try {
                RootShell.run(batch.joinToString("; "))
            } catch (t: Throwable) {
                "ERROR: ${t.message}"
            }
            if (res.isNotBlank()) out.append(res.trim()).append('\n')
            batch.clear()
            batchLen = 0
        }

        fun add(cmd: String) {
            if (batchLen + cmd.length > 3000) flush()
            batch.add(cmd)
            batchLen += cmd.length + 2
        }

        var count = 0
        for (a in apps) {
            if (a.pkg == ctx.packageName) continue
            count++
            for (p in a.grantedDangerous()) {
                add("pm revoke ${a.pkg} ${p.name} 2>/dev/null")
                val op = Perms.appOpFor(p.name)
                if (op != null) add("cmd appops set ${a.pkg} $op ignore 2>/dev/null")
            }
            if (a.special.usageAccess) add("cmd appops set ${a.pkg} android:get_usage_stats ignore 2>/dev/null")
            if (a.special.overlay) add("cmd appops set ${a.pkg} android:system_alert_window ignore 2>/dev/null")
            if (a.special.installUnknown) add("cmd appops set ${a.pkg} android:request_install_packages ignore 2>/dev/null")
            add("am force-stop ${a.pkg} 2>/dev/null")
        }
        flush()
        return if (count == 0) "لا توجد تطبيقات مستهدفة." else
            "تم تحصين $count تطبيقًا.\n\n" + out.toString().ifBlank { "تم التنفيذ بدون مخرجات." }
    }
}
