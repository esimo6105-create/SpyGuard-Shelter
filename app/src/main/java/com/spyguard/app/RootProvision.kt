package com.spyguard.app

import android.os.Build
import net.typeblog.shelter.util.LocalStorageManager

/**
 * Root-based provisioning of Shelter's work profile.
 *
 * The stock Shelter setup relies on Android's managed-provisioning flow, which
 * can fail or be blocked on rooted / debloated / custom ROM devices. With root
 * we can do exactly what that flow does, but directly:
 *
 *   1. pm create-user --profileOf 0 --managed ShelterWork
 *   2. pm install-existing --user <id> net.typeblog.shelter
 *   3. dpm set-profile-owner --user <id> net.typeblog.shelter/.receivers.ShelterDeviceAdminReceiver
 *
 * Once the app is profile owner inside that user, Shelter's normal cross-profile
 * code path takes over (DummyActivity enforces the policies and the work-profile
 * service is bound from the main profile).
 *
 * On rooted Samsung phones with a tripped Knox warranty bit the OS itself
 * refuses to create managed profiles (`Error: couldn't create User.`). This is
 * not an app bug: it is a system-level restriction. [provision] therefore tries
 * a few safe workarounds, then returns a full [diagnose] report explaining what
 * is blocking it and how to fix it (Magisk multiuser mode + LSPosed/KnoxPatch),
 * while [GuestSpace] provides a root-only isolated guest-user fallback.
 */
object RootProvision {

    private const val PKG = "net.typeblog.shelter"
    private const val COMPONENT =
        "net.typeblog.shelter/net.typeblog.shelter.receivers.ShelterDeviceAdminReceiver"

    @JvmStatic
    fun available(): Boolean = RootShell.hasRoot()

    @JvmStatic
    fun hasWorkProfile(): Boolean = ShelterBridge.workProfileUserId() != null

    private fun sh(cmd: String, timeout: Long = 12000L): String = try {
        RootShell.run(cmd, timeout).trim()
    } catch (t: Throwable) {
        "ERR: ${t.message}"
    }

    private fun parseUid(out: String): Int? =
        Regex("created user id (\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Creates (or repairs) the managed work profile with root.
     * Returns a log whose first line is "OK" when the profile is ready.
     */
    @JvmStatic
    fun provision(): String {
        if (!RootShell.hasRoot()) return "NO_ROOT"

        val sb = StringBuilder()
        var uid = ShelterBridge.workProfileUserId()
        if (uid == null) {
            // 1) direct attempt
            var out = sh("pm create-user --profileOf 0 --managed ShelterWork", 30000)
            sb.append("1) create-user: ").append(out.ifBlank { "(no output)" }).append('\n')
            uid = parseUid(out) ?: ShelterBridge.workProfileUserId()

            if (uid == null) {
                // 2) Samsung sometimes reports max_users = 1. Raise the in-memory props
                //    (Magisk resetprop) and retry once.
                sh("resetprop fw.max_users 4 2>/dev/null; resetprop fw.show_multiuserui 1 2>/dev/null; " +
                    "resetprop fw.show_hidden_users 1 2>/dev/null; true", 8000)
                out = sh("pm create-user --profileOf 0 --managed ShelterWork", 30000)
                sb.append("2) after resetprop fw.max_users=4: ").append(out.ifBlank { "(no output)" }).append('\n')
                uid = parseUid(out) ?: ShelterBridge.workProfileUserId()
            }

            if (uid == null) {
                // 3) last cheap attempt: permissive SELinux for the duration of the call
                val wasEnforcing = sh("getenforce", 5000).contains("Enforcing", true)
                sh("setenforce 0 2>/dev/null; true", 5000)
                out = sh("pm create-user --profileOf 0 --managed ShelterWork", 30000)
                if (wasEnforcing) sh("setenforce 1 2>/dev/null; true", 5000)
                sb.append("3) after setenforce 0: ").append(out.ifBlank { "(no output)" }).append('\n')
                uid = parseUid(out) ?: ShelterBridge.workProfileUserId()
            }

            if (uid == null) {
                sb.append('\n').append(diagnose()).append('\n')
                sb.append("FAILED: work profile was not created")
                return sb.toString()
            }
        } else {
            sb.append("work profile already exists: user ").append(uid).append('\n')
        }

        // Make sure the profile is running before installing into it
        sh("am start-user -w $uid", 30000)

        val inst = sh("pm install-existing --user $uid $PKG", 30000)
        sb.append("install-existing: ").append(inst.ifBlank { "ok" }).append('\n')

        val owner = sh("dpm set-profile-owner --user $uid $COMPONENT", 30000)
        sb.append("set-profile-owner: ").append(owner.ifBlank { "(no output)" }).append('\n')

        val ownerOk = owner.contains("success", true) ||
            owner.contains("already", true) ||
            owner.contains("active admin", true)

        val installed = sh(
            "pm list packages --user $uid | grep -Fqx 'package:$PKG' && echo YES || echo NO",
            15000
        )
        if (!installed.contains("YES")) {
            sb.append("FAILED: $PKG is not installed in user $uid")
            return sb.toString()
        }
        if (!ownerOk) {
            sb.append("FAILED: could not set profile owner")
            return sb.toString()
        }

        sh("am start-user -w $uid", 30000)

        // Mark the setup as finished so MainActivity goes straight to binding the services
        try {
            val storage = LocalStorageManager.getInstance()
            storage.setBoolean(LocalStorageManager.PREF_HAS_SETUP, true)
            storage.setBoolean(LocalStorageManager.PREF_IS_SETTING_UP, false)
        } catch (t: Throwable) {
            sb.append("prefs warning: ").append(t.message).append('\n')
        }

        return "OK\n$sb"
    }

    /**
     * Reads Magisk's database (multiuser mode / mount namespace mode) as a short
     * human-readable summary. Returns "" when Magisk is not present.
     */
    @JvmStatic
    fun magiskSettings(): String {
        val out = sh("magisk --sqlite \"SELECT * FROM settings\" 2>/dev/null", 10000)
        if (out.isBlank() || out.startsWith("ERR") || !out.contains("multiuser_mode")) return ""
        val mm = Regex("multiuser_mode\\D*(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
        val ns = Regex("\\bmnt_ns\\D*(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
        val sb = StringBuilder()
        sb.append("multiuser_mode=").append(mm?.toString() ?: "?").append(" (")
        sb.append(when (mm) {
            0 -> "Owner Only"
            1 -> "Device Owner Managed ✅"
            2 -> "User Independent"
            else -> "?"
        }).append(")\n")
        sb.append("mnt_ns=").append(ns?.toString() ?: "?").append(" (")
        sb.append(when (ns) {
            0 -> "Global"
            1 -> "Inherit namespace ✅"
            2 -> "Isolated"
            else -> "?"
        }).append(")")
        return sb.toString()
    }

    /**
     * Applies the Magisk settings recommended by the XDA guide for Shelter on
     * rooted Samsung phones: Multiuser Mode → Device Owner Managed (1) and
     * Mount Namespace Mode → Inherit namespace (1). A reboot is required.
     */
    @JvmStatic
    fun fixMagiskSettings(): String {
        if (!RootShell.hasRoot()) return "NO_ROOT"
        val sb = StringBuilder()
        val ver = sh("(magisk -v 2>/dev/null || magisk -V 2>/dev/null) | head -n 1", 8000)
        if (ver.isBlank()) {
            sb.append("لم أجد أمر magisk داخل su.\n")
            sb.append("إن كنت تستخدم KernelSU/APatch غيّر إعدادات المستخدمين/Namespace يدويًا من مدير الروت.\n")
            return sb.toString()
        }
        sb.append("Magisk: ").append(ver).append('\n')
        val before = magiskSettings()
        sb.append("قبل:\n").append(before.ifBlank { "  (لا توجد إعدادات مقروءة)" }).append('\n')

        val sql = "INSERT OR REPLACE INTO settings (key, value) VALUES ('multiuser_mode', 1); " +
            "INSERT OR REPLACE INTO settings (key, value) VALUES ('mnt_ns', 1);"
        val out = sh("magisk --sqlite \"$sql\" 2>&1", 15000)
        if (out.isNotBlank() && !out.startsWith("ERR")) sb.append("sqlite: ").append(out).append('\n')

        val after = magiskSettings()
        sb.append("بعد:\n").append(after.ifBlank { "  (تعذّر التحقق)" }).append('\n')
        sb.append("\n✅ أعد تشغيل الجهاز ثم اضغط «إعداد ملف العمل بالروت» مرة أخرى.\n")
        sb.append("إن استمر الفشل فأنت تحتاج LSPosed + KnoxPatch (الشرح يظهر في «التشخيص»).\n")
        return sb.toString()
    }

    /**
     * Full diagnostic report: device, user limits, Knox warranty bit, Magisk
     * settings/modules, LSPosed/KnoxPatch presence, plus exact next steps.
     */
    @JvmStatic
    fun diagnose(): String {
        val sb = StringBuilder()
        val manufacturer = Build.MANUFACTURER ?: ""
        val brand = Build.BRAND ?: ""
        val isSamsung = manufacturer.contains("samsung", true) || brand.contains("samsung", true)

        sb.append("== التشخيص ==\n")
        sb.append("الجهاز: ").append(manufacturer).append(' ').append(Build.MODEL)
            .append(" · Android ").append(Build.VERSION.RELEASE)
            .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("pm get-max-users: ").append(sh("pm get-max-users")).append('\n')
        val users = sh("pm list users")
        sb.append("pm list users:\n").append(users.prependIndent("  ")).append('\n')

        val wb = sh("getprop ro.boot.warranty_bit", 6000)
        val wb2 = sh("getprop ro.warranty_bit", 6000)
        val knoxVer = sh("getprop ro.config.knox", 6000)
        val tripped = wb == "1" || wb2 == "1"
        sb.append("Knox: warranty_bit=").append(wb.ifBlank { "?" })
            .append(" / ").append(wb2.ifBlank { "?" })
            .append(" · ro.config.knox=").append(knoxVer.ifBlank { "?" })
            .append(if (tripped) "  ⚠️ مكسور (rooted)\n" else "\n")

        val magisk = sh("(magisk -v 2>/dev/null || magisk -V 2>/dev/null) | head -n 1", 8000)
        sb.append("Magisk: ").append(magisk.ifBlank { "غير متاح" }).append('\n')
        val ms = magiskSettings()
        if (ms.isNotBlank()) sb.append("Magisk settings:\n").append(ms.prependIndent("  ")).append('\n')

        val modules = sh("ls /data/adb/modules 2>/dev/null | tr '\\n' ' '", 8000)
        sb.append("وحدات Magisk: ").append(modules.ifBlank { "—" }).append('\n')

        val lsposed = sh("pm list packages 2>/dev/null | grep -iE 'lsposed|edxposed' | head -n 3", 10000)
        val knoxPatch = sh("pm list packages 2>/dev/null | grep -i 'knoxpatch' | head -n 3", 10000)
        sb.append("LSPosed: ").append(
            if (lsposed.isBlank()) "غير مثبّت"
            else lsposed.lineSequence().map { it.trim().removePrefix("package:") }.joinToString(", ")
        ).append('\n')
        sb.append("KnoxPatch: ").append(
            if (knoxPatch.isBlank()) "غير مثبّت"
            else knoxPatch.lineSequence().map { it.trim().removePrefix("package:") }.joinToString(", ")
        ).append('\n')

        if (isSamsung && tripped) {
            sb.append("\n== الخلاصة ==\n")
            sb.append("سامسونج تمنع إنشاء ملف العمل (Managed Profile) عندما يكون Knox مكسورًا بالروت. ")
            sb.append("هذا قيد من نظام سامسونج وليس خطأً في SpyGuard/Shelter.\n\n")
            sb.append("لتفعيل ملف العمل الحقيقي (Shelter) على سامسونج المروتة:\n")
            sb.append("1) اضغط زر «إصلاح إعدادات Magisk» (أو من إعدادات Magisk: Multiuser Mode ← Device Owner Managed، وMount Namespace Mode ← Inherit namespace) ثم أعد التشغيل.\n")
            sb.append("2) ثبّت LSPosed (Zygisk) + وحدة KnoxPatch + Enhancer، وفعّل KnoxPatch من LSPosed بالنطاق الموصى به، ثم أعد التشغيل.\n")
            sb.append("3) ارجع واضغط «إعداد ملف العمل بالروت».\n\n")
            sb.append("الروابط:\n")
            sb.append("• الشرح: https://xdaforums.com/t/shelter-island-insular-work-profile-on-rooted-samsung-phone.4562273\n")
            sb.append("• KnoxPatch: https://github.com/salvogiangri/KnoxPatch/releases\n")
            sb.append("• LSPosed: https://github.com/LSPosed/LSPosed/releases\n\n")
            sb.append("بديل فوري يعمل الآن بالروت بدون KnoxPatch: «مساحة العزل (مستخدم ضيف)» في تبويب الدفاع.\n")
        }
        return sb.toString()
    }
}
