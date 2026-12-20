package com.spyguard.app

/**
 * Turns the raw permission/special-access state into a 0..100 score plus a list of
 * human readable reasons (Arabic, because the UI is Arabic).
 */
object RiskEngine {

    data class Risk(val score: Int, val level: RiskLevel, val reasons: List<String>)

    private val knownStores = setOf(
        "com.android.vending",          // Play Store
        "org.fdroid.fdroid",            // F-Droid
        "com.aurora.store",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.galaxyapps",
        "com.huawei.appmarket",
        "com.xiaomi.mipicks"
    )

    fun evaluate(
        perms: List<Perm>,
        special: SpecialState,
        info: android.content.pm.PackageInfo,
        app: android.content.pm.ApplicationInfo,
        installer: String
    ): Risk {
        var score = 0
        val reasons = ArrayList<String>()

        val granted = perms.filter { it.granted }.map { it.name }.toSet()

        // ---- ordinary dangerous permissions
        for ((name, meta) in Perms.dangerous) {
            if (!granted.contains(name)) continue
            val weight = meta.first
            score += weight
            if (weight >= 6) reasons.add("إذن ممنوح: ${meta.second}")
        }

        // ---- special accesses (the real spies live here)
        if (special.accessibility) {
            score += 40
            reasons.add("خدمة وصول (Accessibility) مفعّلة — تقرأ الشاشة وتنقر بدلًا عنك")
        }
        if (special.notificationListener) {
            score += 25
            reasons.add("قراءة الإشعارات (Notification access) — ترى الرسائل ورموز التحقق")
        }
        if (special.deviceAdmin) {
            score += 30
            reasons.add("مسؤول الجهاز (Device admin) — يمنع إلغاء تثبيته ويتحكم بالجهاز")
        }
        if (special.usageAccess) {
            score += 12
            reasons.add("الوصول إلى الاستخدام — يعرف كل تطبيق فتحته ومتى")
        }
        if (special.overlay) {
            score += 10
            reasons.add("الظهور فوق التطبيقات (Overlay) — يمكنه تغطية الشاشة بنوافذ")
        }
        if (special.installUnknown) {
            score += 8
            reasons.add("تثبيت تطبيقات من مصادر مجهولة — يمكنه تثبيت برامج أخرى بصمت")
        }
        if (special.cameraOp) {
            score += 5
            reasons.add("الكاميرا مسموحة على مستوى النظام (app-op)")
        }
        if (special.micOp) {
            score += 5
            reasons.add("الميكروفون مسموح على مستوى النظام (app-op)")
        }
        if (special.locationOp) {
            score += 4
            reasons.add("الموقع مسموح على مستوى النظام (app-op)")
        }

        val hasInternet = granted.contains("android.permission.INTERNET")
        if (hasInternet) score += 3

        // ---- dangerous combinations
        val cam = granted.contains("android.permission.CAMERA")
        val mic = granted.contains("android.permission.RECORD_AUDIO")
        val sms = granted.contains("android.permission.READ_SMS") ||
            granted.contains("android.permission.RECEIVE_SMS")
        val bgLoc = granted.contains("android.permission.ACCESS_BACKGROUND_LOCATION")

        if (cam && mic && hasInternet) {
            score += 10
            reasons.add("تركيبة خطرة: كاميرا + ميكروفون + إنترنت = إمكانية تجسس كامل")
        }
        if (bgLoc && hasInternet) {
            score += 8
            reasons.add("تتبع الموقع في الخلفية مع إنترنت")
        }
        if (sms && hasInternet) {
            score += 8
            reasons.add("قراءة الرسائل مع إنترنت — خطر سحب رموز التحقق")
        }
        if (special.accessibility && hasInternet) {
            score += 10
            reasons.add("Accessibility + إنترنت = قراءة كل شيء على الشاشة وإرساله")
        }

        // ---- supply chain signals
        if (!knownStores.contains(installer)) {
            score += 10
            reasons.add("مثبّت من خارج المتاجر المعروفة ($installer)")
        }
        if (app.targetSdkVersion in 1..28) {
            score += 8
            reasons.add("يستهدف أندرويد قديم (targetSdk ${app.targetSdkVersion}) — قيود أقل")
        }
        if ((app.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) {
            score -= 10
        }

        if (score < 0) score = 0
        if (score > 100) score = 100

        val level = when {
            score >= 70 -> RiskLevel.CRITICAL
            score >= 46 -> RiskLevel.HIGH
            score >= 21 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        if (reasons.isEmpty()) reasons.add("لا توجد إشارات خطورة واضحة")

        return Risk(score, level, reasons)
    }
}
