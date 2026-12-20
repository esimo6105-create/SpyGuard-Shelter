package com.spyguard.app

import java.util.concurrent.TimeUnit

/**
 * Thin wrapper around `su -c`. Everything root related goes through here so the rest
 * of the app can stay free of process handling.
 */
object RootShell {

    @Volatile
    private var cached: Boolean? = null

    fun hasRoot(): Boolean {
        cached?.let { return it }
        val ok = try {
            run("id", 4000).contains("uid=0")
        } catch (t: Throwable) {
            false
        }
        cached = ok
        return ok
    }

    fun run(cmd: String, timeoutMs: Long = 20000): String {
        val process = ProcessBuilder("su", "-c", cmd)
            .redirectErrorStream(true)
            .start()

        val out = StringBuilder()
        try {
            process.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                while (true) {
                    val n = reader.read(buffer)
                    if (n <= 0) break
                    out.append(buffer, 0, n)
                }
            }
        } finally {
            try {
                process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (ignored: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            process.destroy()
        }
        return out.toString()
    }

    fun revoke(pkg: String, permission: String): String =
        run("pm revoke $pkg $permission")

    fun appOpsIgnore(pkg: String, op: String): String =
        run("cmd appops set $pkg $op ignore")

    fun forceStop(pkg: String): String = run("am force-stop $pkg")

    fun disable(pkg: String): String = run("pm disable-user --user 0 $pkg")

    fun enable(pkg: String): String = run("pm enable $pkg")

    fun appOpsDump(pkg: String): String = run("cmd appops get $pkg")

    fun packageDump(pkg: String): String =
        run("dumpsys package $pkg | grep -iE \"granted=true|installer|versionName|targetSdk\"")

    fun listProcesses(): String = run("ps -A -o PID,USER,NAME | grep -v '\\['")

    fun networkByUid(): String = run("ss -tunap 2>/dev/null | head -80")

    /** True when the device exposes su and the binary is actually usable. */
    fun isAvailable(): Boolean = hasRoot()
}
