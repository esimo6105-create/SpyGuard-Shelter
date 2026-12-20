package com.spyguard.app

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
 */
object RootProvision {

    private const val PKG = "net.typeblog.shelter"
    private const val COMPONENT =
        "net.typeblog.shelter/net.typeblog.shelter.receivers.ShelterDeviceAdminReceiver"

    @JvmStatic
    fun available(): Boolean = RootShell.hasRoot()

    @JvmStatic
    fun hasWorkProfile(): Boolean = ShelterBridge.workProfileUserId() != null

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
            val out = RootShell.run("pm create-user --profileOf 0 --managed ShelterWork", 30000)
            sb.append("create-user: ").append(out.trim()).append('\n')
            uid = Regex("created user id (\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
                ?: ShelterBridge.workProfileUserId()
            if (uid == null) {
                sb.append("FAILED: work profile was not created")
                return sb.toString()
            }
        } else {
            sb.append("work profile already exists: user ").append(uid).append('\n')
        }

        // Make sure the profile is running before installing into it
        RootShell.run("am start-user -w $uid", 30000)

        val inst = RootShell.run("pm install-existing --user $uid $PKG", 30000)
        sb.append("install-existing: ").append(inst.trim()).append('\n')

        val owner = RootShell.run("dpm set-profile-owner --user $uid $COMPONENT", 30000)
        sb.append("set-profile-owner: ").append(owner.trim()).append('\n')

        val ownerOk = owner.contains("success", true) ||
            owner.contains("already", true) ||
            owner.contains("active admin", true)

        val installed = RootShell.run("pm list packages --user $uid | grep -q '^package:$PKG\$' && echo YES || echo NO", 15000)
        if (!installed.contains("YES")) {
            sb.append("FAILED: $PKG is not installed in user $uid")
            return sb.toString()
        }
        if (!ownerOk) {
            sb.append("FAILED: could not set profile owner")
            return sb.toString()
        }

        RootShell.run("am start-user -w $uid", 30000)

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
}
