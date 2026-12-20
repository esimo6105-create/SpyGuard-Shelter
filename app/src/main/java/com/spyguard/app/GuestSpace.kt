package com.spyguard.app

/**
 * Root-only fallback isolation space for phones where Android refuses to create
 * a managed work profile.
 *
 * This is the common case on rooted Samsung phones: tripping Knox (warranty bit
 * = 1) makes the OS reject `pm create-user --profileOf 0 --managed` with
 * "Error: couldn't create User.", so Shelter cannot provision its work profile.
 * Samsung still allows a separate *guest* user, which is a fully isolated user
 * space with its own apps, data, storage and accounts. With root we can:
 *
 *   1. `pm create-user --guest SpyGuard`        (create the space; reused if it exists)
 *   2. `pm install-existing --user <id> net.typeblog.shelter` (SpyGuard inside the space)
 *   3. `pm install-create/write/commit --user <id>` (silent clone of apps into the space)
 *   4. `am switch-user <id>` / `am switch-user 0` (enter / leave the space)
 *
 * Apps in the guest space cannot see the main user's contacts, files, SMS,
 * accounts or installed-app data. It is not a managed profile, so Shelter's
 * work-profile service is not involved; SpyGuard itself (installed in the
 * space) is the manager there, and the apps live only inside that user.
 */
object GuestSpace {

    const val NAME = "SpyGuard"
    const val PKG = "net.typeblog.shelter"

    private val userRe = Regex("UserInfo\\{(\\d+):([^:]*):([0-9a-fA-F]+)}")

    data class Space(val id: Int, val name: String, val guest: Boolean)

    /** User id of the current process (0 = owner, anything else = isolated/guest user). */
    fun currentUserId(): Int = try {
        android.os.Process.myUid() / 100000
    } catch (t: Throwable) {
        0
    }

    fun inSpace(): Boolean = currentUserId() != 0

    private fun sh(cmd: String, timeout: Long = 20000L): String = try {
        RootShell.run(cmd, timeout).trim()
    } catch (t: Throwable) {
        "ERROR: ${t.message}"
    }

    private fun installedIn(userId: Int, pkg: String): Boolean = sh(
        "pm list packages --user $userId | grep -Fqx 'package:$pkg' && echo YES || echo NO",
        15000
    ).contains("YES")

    /** All Android users reported by `pm list users` (requires root). */
    fun users(): List<Space> {
        if (!RootShell.hasRoot()) return emptyList()
        val out = sh("pm list users", 10000)
        val list = ArrayList<Space>()
        for (m in userRe.findAll(out)) {
            val id = m.groupValues[1].toIntOrNull() ?: continue
            val name = m.groupValues[2]
            val flags = m.groupValues[3].toLongOrNull(16) ?: 0L
            list.add(Space(id, name, (flags and 0x4L) != 0L)) // FLAG_GUEST = 0x4
        }
        return list
    }

    /** Finds our guest space (by name), or falls back to any existing guest user. */
    fun find(): Space? {
        val all = users()
        all.firstOrNull { it.id != 0 && it.name.equals(NAME, true) }?.let { return it }
        all.firstOrNull { it.id != 0 && it.name.contains(NAME, true) }?.let { return it }
        return all.firstOrNull { it.id != 0 && it.guest }
    }

    @JvmStatic
    fun spaceUserId(): Int? = find()?.id

    /**
     * Creates (or reuses) the isolated guest space and makes sure SpyGuard is
     * installed inside it. Returns "OK\n<log>" on success.
     */
    @JvmStatic
    fun ensureSpace(): String {
        if (!RootShell.hasRoot()) return "NO_ROOT"
        val sb = StringBuilder()
        var space = find()

        if (space == null) {
            var out = sh("pm create-user --guest $NAME", 30000)
            sb.append("create-user --guest: ").append(out.ifBlank { "(no output)" }).append('\n')
            var id = Regex("created user id (\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
            if (id == null) {
                // A few ROMs only accept a plain secondary user
                out = sh("pm create-user $NAME", 30000)
                sb.append("create-user: ").append(out.ifBlank { "(no output)" }).append('\n')
                id = Regex("created user id (\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
            }
            if (id == null) {
                sb.append("FAILED: تعذّر إنشاء مستخدم معزول (حتى المستخدم الضيف ممنوع على هذا النظام).\n")
                sb.append("جرّب إصلاح ملف العمل الحقيقي عبر LSPosed + KnoxPatch (تبويب الدفاع ← «إعداد ملف العمل بالروت» يعرض التشخيص).")
                return sb.toString()
            }
            space = Space(id, NAME, true)
        }
        val id = space.id

        sb.append("space: user ").append(id).append(" (").append(space.name).append(")\n")
        sb.append("start-user: ").append(sh("am start-user -w $id", 30000).ifBlank { "ok" }).append('\n')

        // SpyGuard/Shelter must exist inside the space so it can manage it and switch back
        if (installedIn(id, PKG)) {
            sb.append("SpyGuard already installed in space\n")
        } else {
            val self = sh("pm install-existing --user $id $PKG 2>&1", 30000)
            sb.append("install-existing SpyGuard: ").append(self.ifBlank { "ok" }).append('\n')
            if (!installedIn(id, PKG)) {
                // Fallback for user-installed APKs: clone our own APK with a pm session
                val copy = try {
                    ShelterBridge.isolateWithRoot(PKG, id)
                } catch (t: Throwable) {
                    "ERROR: ${t.message}"
                }
                sb.append("clone SpyGuard: ").append(copy).append('\n')
            }
        }
        if (!installedIn(id, PKG)) {
            sb.append("FAILED: SpyGuard is not installed in user ").append(id)
            return sb.toString()
        }

        sb.append(prepareRootInSpace(id))
        return "OK\n$sb"
    }

    /**
     * Best-effort: make root usable inside the space too. Installs the Magisk
     * manager app into the guest user (when detectable) and switches Magisk to
     * "User Independent" so the manager in that user can show the su prompt.
     * Without root inside the space the return button cannot switch users; a
     * reboot always returns to the owner (user 0).
     */
    private fun prepareRootInSpace(id: Int): String {
        val sb = StringBuilder()
        val ver = sh("(magisk -v 2>/dev/null || magisk -V 2>/dev/null) | head -n 1", 8000)
        if (ver.isBlank()) return ""

        val pkgs = sh("pm list packages 2>/dev/null | grep -i magisk", 10000)
            .lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.contains('.') && it != PKG }
            .toList()
        val manager = when {
            "com.topjohnwu.magisk" in pkgs -> "com.topjohnwu.magisk"
            pkgs.isNotEmpty() -> pkgs.first()
            else -> null
        }
        if (manager != null) {
            if (!installedIn(id, manager)) {
                val ins = sh("pm install-existing --user $id $manager 2>&1", 20000)
                sb.append("install Magisk app in space: ").append(ins.ifBlank { "ok" }).append('\n')
            }
            val sql = "INSERT OR REPLACE INTO settings (key, value) VALUES ('multiuser_mode', 2);"
            sh("magisk --sqlite \"$sql\" 2>&1", 10000)
            sb.append("Magisk multiuser_mode = 2 (User Independent) — لتظهر نافذة منح الروت داخل مساحة الضيف.\n")
        } else {
            sb.append("لم أجد تطبيق Magisk Manager — الروت داخل مساحة الضيف قد لا يعمل؛ للعودة أعد تشغيل الجهاز.\n")
        }
        return sb.toString()
    }

    /**
     * Delegates to [ShelterBridge.isolateWithRoot] using the guest user id.
     * Returns "SUCCESS\n...", "ALREADY_INSTALLED" or the raw failure log.
     */
    @JvmStatic
    fun installApp(userId: Int, pkg: String): String = try {
        ShelterBridge.isolateWithRoot(pkg, userId)
    } catch (t: Throwable) {
        "ERROR: ${t.message}"
    }

    /** Switches the foreground user to the space. Returns "OK" on success. */
    @JvmStatic
    fun enter(userId: Int): String {
        if (!RootShell.hasRoot()) return "NO_ROOT"
        if (currentUserId() == userId) return "OK"
        sh("am start-user -w $userId", 30000)
        val out = sh("am switch-user $userId", 15000)
        return if (out.isBlank() || !out.contains("Error", true)) "OK" else out
    }

    /** Switches back to the owner user (0). Returns "OK" on success. */
    @JvmStatic
    fun returnToMain(): String {
        if (currentUserId() == 0) return "OK"
        if (!RootShell.hasRoot()) return "NO_ROOT_IN_SPACE"
        val out = sh("am switch-user 0", 15000)
        return if (out.isBlank() || (!out.contains("Error", true) && !out.contains("Exception", true))) {
            "OK"
        } else {
            out
        }
    }

    /** Deletes the guest space and all apps/data inside it. */
    @JvmStatic
    fun remove(userId: Int): String {
        if (!RootShell.hasRoot()) return "NO_ROOT"
        if (userId == currentUserId()) {
            val back = returnToMain()
            if (back != "OK") return back
        }
        sh("am stop-user -w -f $userId 2>&1", 20000)
        val out = sh("pm remove-user $userId 2>&1", 20000)
        return if (out.isBlank() || out.contains("Success", true)) "OK" else out
    }
}
