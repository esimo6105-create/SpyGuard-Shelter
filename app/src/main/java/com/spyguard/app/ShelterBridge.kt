package com.spyguard.app

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import net.typeblog.shelter.ui.MainActivity as ShelterMainActivity

/**
 * Bridge between SpyGuard and the Shelter code that lives in the same APK.
 *
 * The merged app is still the profile owner of the work profile, so a package
 * from the main profile can be cloned into the isolated work profile through
 * Shelter's own service. We forward the package name to Shelter's MainActivity,
 * which performs the cross-profile install using its existing service binding.
 *
 * On rooted devices we can do the same thing directly with `pm`: the APK files
 * are copied to a temp folder, a package-installer session is created for the
 * work-profile user, and the app is installed silently. If that fails we fall
 * back to Shelter's normal (interactive) install flow.
 */
object ShelterBridge {

    const val EXTRA_ISOLATE_PACKAGE = "spyguard_isolate_pkg"

    /** True when this process runs inside the work profile (where the app is profile owner). */
    fun inWorkProfile(ctx: Context): Boolean {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return try {
            dpm.isProfileOwnerApp(ctx.packageName)
        } catch (t: Throwable) {
            false
        }
    }

    /**
     * Cloning into the work profile / guest space only makes sense from the
     * owner user (0). Inside a work profile or the guest space there is nothing
     * to isolate into, so the isolation buttons are hidden there.
     */
    fun canIsolate(ctx: Context): Boolean = !inWorkProfile(ctx) && GuestSpace.currentUserId() == 0

    /**
     * Opens Shelter and asks it to clone [pkg] into the work profile. The actual
     * install goes through Android's package installer (the user confirms it).
     */
    fun isolate(ctx: Context, pkg: String): Boolean {
        val intent = Intent(ctx, ShelterMainActivity::class.java)
        intent.putExtra(EXTRA_ISOLATE_PACKAGE, pkg)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** Opens Shelter's own UI (work profile app management / freezing). */
    fun openShelter(ctx: Context): Boolean {
        val intent = Intent(ctx, ShelterMainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            true
        } catch (t: Throwable) {
            false
        }
    }

    // ------------------------------------------------------------------ root

    /**
     * User id of the managed work profile, e.g. 10, or null when it cannot be
     * determined. Requires root (`pm list users`); without it Shelter's own
     * interactive flow is used instead.
     */
    fun workProfileUserId(): Int? {
        if (!RootShell.hasRoot()) return null
        val out = try {
            RootShell.run("pm list users")
        } catch (t: Throwable) {
            return null
        }
        val re = Regex("UserInfo\\{(\\d+):([^:]*):([0-9a-fA-F]+)\\}")
        val current = currentUserId()
        var named: Int? = null
        for (m in re.findAll(out)) {
            val id = m.groupValues[1].toIntOrNull() ?: continue
            val name = m.groupValues[2]
            val flags = m.groupValues[3].toLongOrNull(16) ?: 0L
            // FLAG_MANAGED_PROFILE = 0x20
            if ((flags and 0x20L) != 0L && id != current) return id
            if (id != current && id != 0 && name.contains("work", true)) named = id
        }
        return named
    }

    private fun currentUserId(): Int = try {
        android.os.Process.myUid() / 100000
    } catch (t: Throwable) {
        0
    }

    /**
     * Best available isolation path:
     *  - root + work profile found -> silent clone with root `pm`
     *  - root + NO work profile (e.g. rooted Samsung with tripped Knox, where the
     *    OS refuses to create one) -> create/reuse the isolated guest space and
     *    install the app there silently with root
     *  - otherwise -> open Shelter and let it install through PackageInstaller
     */
    fun isolateSmart(ctx: Context, pkg: String): String {
        if (RootShell.hasRoot()) {
            val userId = workProfileUserId()
            if (userId != null) {
                val out = try {
                    isolateWithRoot(pkg, userId)
                } catch (t: Throwable) {
                    "ERROR: ${t.message}"
                }
                if (out.startsWith("SUCCESS")) {
                    return "تم عزل $pkg في ملف العمل بالروت (تثبيت صامت بدون تدخل يدوي)."
                }
                if (out == "ALREADY_INSTALLED") {
                    return "$pkg مثبّت أصلًا في ملف العمل."
                }
                val opened = isolate(ctx, pkg)
                return "تعذّر النسخ المباشر بالروت:\n$out\n\n" +
                    if (opened) "تم فتح Shelter لإكمال النسخ يدويًا."
                    else "وتعذّر فتح Shelter."
            }

            if (GuestSpace.currentUserId() == 0) {
                // No managed work profile: fall back to the root-only guest space
                val ensure = try {
                    GuestSpace.ensureSpace()
                } catch (t: Throwable) {
                    "ERROR: ${t.message}"
                }
                if (ensure.startsWith("OK")) {
                    val gid = GuestSpace.spaceUserId()
                    if (gid != null) {
                        val out = GuestSpace.installApp(gid, pkg)
                        if (out.startsWith("SUCCESS")) {
                            return "✅ لا يوجد ملف عمل على هذا الجهاز (Knox في سامسونج يمنع إنشاؤه)، " +
                                "لذا استُخدمت مساحة العزل البديلة (المستخدم الضيف $gid).\n\n" +
                                "تم تثبيت $pkg بصمت داخل المساحة المعزولة، ولا يرى ملفاتك ولا جهات اتصالك ولا رسائلك.\n\n" +
                                "للدخول إليها وتشغيل التطبيق: SpyGuard ← الدفاع ← «الدخول إلى مساحة العزل».\n\n" +
                                "سجل التجهيز:\n$ensure"
                        }
                        if (out == "ALREADY_INSTALLED") {
                            return "✅ $pkg مثبّت أصلًا في مساحة العزل (المستخدم الضيف $gid).\n\n" +
                                "للدخول إليها: SpyGuard ← الدفاع ← «الدخول إلى مساحة العزل»."
                        }
                        return "تعذّر تثبيت $pkg في مساحة العزل:\n$out\n\nسجل التجهيز:\n$ensure"
                    }
                }
                return "ملف العمل غير متاح (يمنعه النظام على هذا الجهاز)، وتعذّر تجهيز مساحة الضيف:\n\n$ensure"
            }
        }
        return if (isolate(ctx, pkg)) {
            "تم فتح Shelter — أكمل التثبيت في ملف العمل عبر مثبّت أندرويد."
        } else {
            "تعذّر فتح Shelter."
        }
    }

    /**
     * Silent install of [pkg] into work-profile user [userId] using root.
     * Handles split APKs by creating a package-installer session and writing
     * every APK of the package into it. Returns "SUCCESS\n..." on success.
     */
    fun isolateWithRoot(pkg: String, userId: Int): String {
        // Package names only contain [a-zA-Z0-9._]; escape dots for grep
        val q = pkg.replace(".", "\\.")

        val inWork = RootShell.run(
            "pm list packages --user $userId | grep -q '^package:$pkg\$' && echo INSTALLED || echo MISSING"
        )
        if (inWork.contains("INSTALLED")) return "ALREADY_INSTALLED"

        val sys = RootShell.run("pm list packages -s | grep -q '^package:$pkg\$' && echo SYS || echo USER")
        if (sys.contains("SYS")) {
            val out = RootShell.run("pm install-existing --user $userId $pkg")
            return if (out.isBlank() || out.contains("installed for user", true)) {
                "SUCCESS\n$out"
            } else {
                out
            }
        }

        val script = """
            D=/data/local/tmp/spyguard_iso
            rm -rf ${'$'}D && mkdir -p ${'$'}D
            i=0
            for p in ${'$'}(pm path $q | sed 's/^package://'); do
              i=${'$'}((i+1))
              cp "${'$'}p" "${'$'}D/${'$'}i.apk" || { echo "COPY_FAILED: ${'$'}p"; rm -rf ${'$'}D; exit 3; }
            done
            [ ${'$'}i -gt 0 ] || { echo "NO_APK"; rm -rf ${'$'}D; exit 2; }
            SZ=${'$'}(cat ${'$'}D/*.apk | wc -c | tr -d ' ')
            S=${'$'}(pm install-create -r -d --user $userId -S ${'$'}SZ | sed -n 's/.*\[\([0-9][0-9]*\)\].*/\1/p' | head -n 1)
            [ -n "${'$'}S" ] || { echo "NO_SESSION"; rm -rf ${'$'}D; exit 4; }
            for f in ${'$'}D/*.apk; do
              N=${'$'}(stat -c %s "${'$'}f")
              pm install-write -S ${'$'}N ${'$'}S ${'$'}(basename "${'$'}f") "${'$'}f" >/dev/null 2>&1 \
                || { pm install-abandon ${'$'}S >/dev/null 2>&1; echo "WRITE_FAILED"; rm -rf ${'$'}D; exit 5; }
            done
            OUT=${'$'}(pm install-commit ${'$'}S 2>&1)
            rm -rf ${'$'}D
            echo "${'$'}OUT"
        """.trimIndent()

        val out = RootShell.run(script, 90000)
        return if (out.contains("Success", true)) "SUCCESS\n$out" else out.ifBlank { "EMPTY_OUTPUT" }
    }
}
