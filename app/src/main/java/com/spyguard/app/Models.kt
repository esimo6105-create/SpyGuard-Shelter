package com.spyguard.app

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Perm(val name: String, val granted: Boolean)

data class SpecialState(
    val accessibility: Boolean = false,
    val notificationListener: Boolean = false,
    val deviceAdmin: Boolean = false,
    val usageAccess: Boolean = false,
    val overlay: Boolean = false,
    val installUnknown: Boolean = false,
    val cameraOp: Boolean = false,
    val micOp: Boolean = false,
    val locationOp: Boolean = false
) {
    fun activeCount(): Int {
        var n = 0
        if (accessibility) n++
        if (notificationListener) n++
        if (deviceAdmin) n++
        if (usageAccess) n++
        if (overlay) n++
        if (installUnknown) n++
        if (cameraOp) n++
        if (micOp) n++
        if (locationOp) n++
        return n
    }
}

enum class RiskLevel(val label: String) {
    LOW("منخفض"),
    MEDIUM("متوسط"),
    HIGH("عالٍ"),
    CRITICAL("حرج")
}

data class AppInfo(
    val label: String,
    val pkg: String,
    val uid: Int,
    val versionName: String,
    val targetSdk: Int,
    val installer: String,
    val firstInstall: Long,
    val lastUpdate: Long,
    val system: Boolean,
    val enabled: Boolean,
    val perms: List<Perm>,
    val special: SpecialState,
    val score: Int,
    val level: RiskLevel,
    val reasons: List<String>
) {
    fun granted(): List<Perm> = perms.filter { it.granted }
    fun denied(): List<Perm> = perms.filter { !it.granted }

    fun grantedDangerous(): List<Perm> =
        granted().filter { Perms.isDangerous(it.name) }

    fun firstInstallDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(firstInstall))

    fun shortName(): String {
        val n = pkg.removePrefix("android.permission.")
        return n
    }
}

/** Permission knowledge base shared by the scanner, the risk engine and the UI. */
object Perms {

    /** permission -> (weight, arabic label) */
    val dangerous: Map<String, Pair<Int, String>> = mapOf(
        "android.permission.CAMERA" to (8 to "الكاميرا"),
        "android.permission.RECORD_AUDIO" to (8 to "الميكروفون"),
        "android.permission.ACCESS_FINE_LOCATION" to (7 to "الموقع الدقيق"),
        "android.permission.ACCESS_COARSE_LOCATION" to (4 to "الموقع التقريبي"),
        "android.permission.ACCESS_BACKGROUND_LOCATION" to (12 to "الموقع في الخلفية"),
        "android.permission.READ_CONTACTS" to (6 to "جهات الاتصال"),
        "android.permission.WRITE_CONTACTS" to (5 to "تعديل جهات الاتصال"),
        "android.permission.READ_SMS" to (10 to "قراءة الرسائل"),
        "android.permission.RECEIVE_SMS" to (8 to "استقبال الرسائل"),
        "android.permission.SEND_SMS" to (10 to "إرسال الرسائل"),
        "android.permission.READ_CALL_LOG" to (8 to "سجل المكالمات"),
        "android.permission.READ_PHONE_STATE" to (4 to "حالة الهاتف"),
        "android.permission.READ_PHONE_NUMBERS" to (4 to "رقم الهاتف"),
        "android.permission.READ_CALENDAR" to (3 to "التقويم"),
        "android.permission.BODY_SENSORS" to (5 to "حساسات الجسم"),
        "android.permission.MANAGE_EXTERNAL_STORAGE" to (8 to "كل الملفات"),
        "android.permission.SYSTEM_ALERT_WINDOW" to (6 to "الظهور فوق التطبيقات"),
        "android.permission.PACKAGE_USAGE_STATS" to (5 to "الوصول إلى الاستخدام"),
        "android.permission.QUERY_ALL_PACKAGES" to (3 to "رؤية كل التطبيقات"),
        "android.permission.GET_ACCOUNTS" to (3 to "الحسابات"),
        "android.permission.READ_MEDIA_IMAGES" to (3 to "الصور"),
        "android.permission.READ_MEDIA_VIDEO" to (3 to "الفيديو"),
        "android.permission.READ_MEDIA_AUDIO" to (3 to "الصوتيات"),
        "android.permission.ACCESS_WIFI_STATE" to (1 to "شبكة WiFi"),
        "android.permission.BLUETOOTH_SCAN" to (3 to "مسح البلوتوث"),
        "android.permission.NEARBY_WIFI_DEVICES" to (3 to "أجهزة WiFi القريبة")
    )

    fun isDangerous(name: String): Boolean = dangerous.containsKey(name)

    fun label(name: String): String =
        dangerous[name]?.second ?: name.removePrefix("android.permission.")

    fun weight(name: String): Int = dangerous[name]?.first ?: 0

    /** permission -> app-op string used by "cmd appops set" */
    val appOps: Map<String, String> = mapOf(
        "android.permission.CAMERA" to "android:camera",
        "android.permission.RECORD_AUDIO" to "android:record_audio",
        "android.permission.ACCESS_FINE_LOCATION" to "android:fine_location",
        "android.permission.ACCESS_COARSE_LOCATION" to "android:coarse_location",
        "android.permission.ACCESS_BACKGROUND_LOCATION" to "android:fine_location",
        "android.permission.READ_CONTACTS" to "android:read_contacts",
        "android.permission.WRITE_CONTACTS" to "android:write_contacts",
        "android.permission.READ_SMS" to "android:read_sms",
        "android.permission.SEND_SMS" to "android:send_sms",
        "android.permission.READ_CALL_LOG" to "android:read_call_log",
        "android.permission.READ_CALENDAR" to "android:read_calendar",
        "android.permission.BODY_SENSORS" to "android:body_sensors",
        "android.permission.SYSTEM_ALERT_WINDOW" to "android:system_alert_window",
        "android.permission.PACKAGE_USAGE_STATS" to "android:get_usage_stats",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "android:request_install_packages"
    )

    fun appOpFor(permission: String): String? = appOps[permission]
}
