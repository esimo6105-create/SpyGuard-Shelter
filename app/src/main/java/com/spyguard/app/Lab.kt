package com.spyguard.app

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * "المختبر" — a live activity lab powered by root.
 *
 * It watches what the device is actually doing right now:
 *  - which app is in the foreground (and every change)
 *  - which app processes are running (and when they start / stop)
 *  - open network sockets per process (ss)
 *  - wake locks that keep the device awake
 *  - recently used apps
 *
 * Everything stays on the device; the app has no INTERNET permission.
 */
object Lab {

    private val io = Executors.newSingleThreadExecutor()
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val pkgRe = Regex("([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)/")
    private val addrRe = Regex("(?:\\d{1,3}\\.){3}\\d{1,3}:\\d+|\\[[0-9a-fA-F:]+\\]:\\d+")
    private val procRe = Regex("users:\\(\\(\"([^\"]+)\"")
    private val stateRe = Regex("\\b(ESTAB|SYN_SENT|SYN_RECV|FIN_WAIT1|FIN_WAIT2|TIME_WAIT|CLOSE_WAIT|LAST_ACK|CLOSING|UNCONN|LISTEN)\\b")

    fun label(pkg: String, apps: List<AppInfo>): String =
        apps.firstOrNull { it.pkg == pkg }?.label ?: pkg

    /** Package name of the app that currently has the resumed activity. */
    fun foregroundPackage(): String? {
        val out = RootShell.run(
            "dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity|ResumedActivity' | head -4",
            8000
        )
        pkgRe.find(out)?.let { return it.groupValues[1] }
        val w = RootShell.run(
            "dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -4",
            8000
        )
        return pkgRe.find(w)?.groupValues?.get(1)
    }

    /** package -> pids for every running app process. */
    fun runningProcesses(): Map<String, List<String>> {
        var out = RootShell.run("ps -A -o PID,NAME 2>/dev/null", 8000)
        if (out.isBlank()) out = RootShell.run("ps -A 2>/dev/null", 8000)
        val map = LinkedHashMap<String, MutableList<String>>()
        for (line in out.lineSequence()) {
            val t = line.trim().split(Regex("\\s+"))
            val pid: Int
            val name: String
            if (t.size == 2 && t[0].toIntOrNull() != null) {
                pid = t[0].toInt()
                name = t[1]
            } else if (t.size >= 3 && t[1].toIntOrNull() != null) {
                pid = t[1].toInt()
                name = t.last()
            } else {
                continue
            }
            val pkg = name.substringBefore(':')
            if (!pkg.contains('.')) continue
            if (pkg == "net.typeblog.shelter" || pkg == "com.spyguard.app") continue
            map.getOrPut(pkg) { ArrayList() }.add(pid.toString())
        }
        return map
    }

    /** One line per open socket: "package → peer:port (STATE)". */
    fun networkLines(limit: Int = 25): List<String> {
        val out = RootShell.run("ss -tunp 2>/dev/null | head -150", 12000)
        val result = ArrayList<String>()
        val seen = HashSet<String>()
        for (line in out.lineSequence()) {
            if (!line.contains("users:")) continue
            val proc = procRe.find(line)?.groupValues?.get(1) ?: continue
            val addrs = addrRe.findAll(line).map { it.value }.toList()
            if (addrs.size < 2) continue
            val peer = addrs[1]
            if (peer.startsWith("0.0.0.0:") || peer.startsWith("127.") ||
                peer.startsWith("[::]:") || peer.startsWith(":::")
            ) continue
            val state = stateRe.find(line)?.groupValues?.get(1) ?: ""
            val text = "$proc → $peer" + if (state.isNotEmpty()) " ($state)" else ""
            if (seen.add(text)) result.add(text)
            if (result.size >= limit) break
        }
        return result
    }

    /** Active wake locks (what keeps the device from sleeping). */
    fun wakeLocks(limit: Int = 10): List<String> {
        val out = RootShell.run("dumpsys power 2>/dev/null | grep -E 'WAKE_LOCK' | head -30", 10000)
        return out.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.contains("'") }
            .map { if (it.length > 110) it.substring(0, 110) + "…" else it }
            .take(limit)
            .toList()
    }

    /** Recently used packages. */
    fun recentPackages(limit: Int = 8): List<String> {
        val out = RootShell.run(
            "dumpsys activity recents 2>/dev/null | grep -oE 'realActivity=[^ }]+' | head -30",
            10000
        )
        return out.lineSequence()
            .map { it.trim().removePrefix("realActivity=").substringBefore('/') }
            .filter { it.contains('.') }
            .distinct()
            .take(limit)
            .toList()
    }

    private class Snapshot(
        val rootOk: Boolean,
        val fg: String?,
        val running: Map<String, List<String>>,
        val otherCount: Int,
        val net: List<String>,
        val locks: List<String>,
        val recent: List<String>,
        val log: List<String>
    )

    class Live(
        private val activity: Activity,
        private val apps: () -> List<AppInfo>,
        private val root: () -> Boolean
    ) {
        val view: View
        private val handler = Handler(Looper.getMainLooper())
        private var active = false
        private var busy = false
        private var primed = false
        private var lastFg: String? = null
        private var known: Set<String> = emptySet()
        private val events = ArrayList<String>()

        private lateinit var statusView: TextView
        private lateinit var fgView: TextView
        private lateinit var eventsView: TextView
        private lateinit var outputView: TextView
        private lateinit var actionsBox: LinearLayout

        private val tick = object : Runnable {
            override fun run() {
                if (!active) return
                handler.postDelayed(this, 2500)
                if (busy) return
                busy = true
                io.execute {
                    val snap = try {
                        probe(false)
                    } catch (t: Throwable) {
                        null
                    }
                    activity.runOnUiThread {
                        busy = false
                        if (active && snap != null && !activity.isFinishing && !activity.isDestroyed) {
                            render(snap, false)
                        }
                    }
                }
            }
        }

        init {
            val ctx: Context = activity
            val scroll = ScrollView(ctx)
            scroll.setBackgroundColor(Ui.BG)
            val col = LinearLayout(ctx)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 28))
            scroll.addView(col)
            view = scroll

            Ui.addRow(col, Ui.text(ctx, "المختبر — ماذا يحدث الآن؟", 19f, Ui.TEXT, true))
            statusView = Ui.text(ctx, "جارٍ بدء المراقبة…", 12f, Ui.MUTED)
            Ui.addRow(col, statusView, 0, 4, 0, 10)

            val now = Ui.card(ctx, Ui.CARD2)
            Ui.addRow(now, Ui.text(ctx, "التطبيق في المقدمة الآن", 13f, Ui.ACCENT, true))
            fgView = Ui.text(ctx, "…", 15f, Ui.TEXT, true)
            Ui.addRow(now, fgView, 0, 4, 0, 0)
            Ui.addRow(col, now, 0, 0, 0, 10)

            val buttons = LinearLayout(ctx)
            buttons.orientation = LinearLayout.HORIZONTAL
            val full = Ui.button(ctx, "فحص شامل", accent = true)
            full.setOnClickListener { fullScan() }
            val clear = Ui.button(ctx, "مسح السجل")
            clear.setOnClickListener {
                synchronized(events) { events.clear() }
                eventsView.text = "لا نشاط مسجّل بعد."
            }
            buttons.addView(full, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            buttons.addView(clear, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            Ui.addRow(col, buttons, 0, 0, 0, 10)

            val log = Ui.card(ctx)
            Ui.addRow(log, Ui.text(ctx, "سجل النشاط المباشر", 15f, Ui.TEXT, true))
            Ui.addRow(
                log,
                Ui.text(ctx, "كل تطبيق يُفتح أو يبدأ في الخلفية يُسجَّل هنا مع الوقت.", 12f, Ui.MUTED),
                0, 2, 0, 4
            )
            eventsView = Ui.text(ctx, "لا نشاط مسجّل بعد.", 12f, Ui.MUTED)
            Ui.addRow(log, eventsView, 0, 0, 0, 0)
            Ui.addRow(col, log, 0, 0, 0, 10)

            val out = Ui.card(ctx)
            Ui.addRow(out, Ui.text(ctx, "نتيجة الفحص الشامل", 15f, Ui.TEXT, true))
            outputView = Ui.text(
                ctx,
                "اضغط «فحص شامل» لعرض التطبيقات العاملة، اتصالات الشبكة، أقفال الاستيقاظ، وآخر التطبيقات المستخدمة.",
                11.5f,
                Ui.MUTED
            )
            outputView.typeface = Typeface.MONOSPACE
            Ui.addRow(out, outputView, 0, 6, 0, 6)
            actionsBox = LinearLayout(ctx)
            actionsBox.orientation = LinearLayout.VERTICAL
            Ui.addRow(out, actionsBox, 0, 0, 0, 0)
            Ui.addRow(col, out, 0, 0, 0, 0)
        }

        fun start() {
            if (active) return
            active = true
            handler.post(tick)
        }

        fun stop() {
            active = false
            handler.removeCallbacks(tick)
        }

        private fun addEvent(text: String) {
            val stamp = clock.format(Date())
            synchronized(events) {
                events.add("[$stamp] $text")
                while (events.size > 60) events.removeAt(0)
            }
        }

        private fun logCopy(): List<String> = synchronized(events) { events.toList() }

        private fun probe(full: Boolean): Snapshot {
            val rootOk = try {
                root()
            } catch (t: Throwable) {
                false
            }
            if (!rootOk) {
                return Snapshot(false, null, emptyMap(), 0, emptyList(), emptyList(), emptyList(), logCopy())
            }

            val appList = apps()
            val knownPkgs = appList.mapTo(HashSet()) { it.pkg }
            val fg = foregroundPackage()
            val all = runningProcesses()
            val rel = all.filterKeys { it in knownPkgs }
            val otherCount = all.size - rel.size

            if (!primed) {
                // First tick: remember the current state without flooding the log
                primed = true
                lastFg = fg
                known = rel.keys
            } else {
                if (fg != null && fg != lastFg) {
                    lastFg = fg
                    addEvent("▶ فتح: ${label(fg, appList)}")
                }
                val started = rel.keys.filter { it !in known }
                val stopped = known.filter { it !in rel.keys }
                if (started.isNotEmpty()) {
                    addEvent("⚙ يعمل الآن: " + started.joinToString("، ") { label(it, appList) })
                }
                if (stopped.isNotEmpty()) {
                    addEvent("⏹ توقف: " + stopped.joinToString("، ") { label(it, appList) })
                }
                known = rel.keys
            }

            val net = if (full) networkLines() else emptyList()
            val locks = if (full) wakeLocks() else emptyList()
            val recent = if (full) recentPackages() else emptyList()
            return Snapshot(true, fg, rel, otherCount, net, locks, recent, logCopy())
        }

        private fun fullScan() {
            if (busy) return
            busy = true
            statusView.text = "جارٍ الفحص الشامل…"
            statusView.setTextColor(Ui.MUTED)
            io.execute {
                val snap = try {
                    probe(true)
                } catch (t: Throwable) {
                    null
                }
                activity.runOnUiThread {
                    busy = false
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    if (snap != null) {
                        render(snap, true)
                    } else {
                        statusView.text = "تعذّر الفحص."
                        statusView.setTextColor(Ui.HIGH)
                    }
                }
            }
        }

        private fun render(s: Snapshot, full: Boolean) {
            val ctx: Context = activity
            val appList = apps()
            if (!s.rootOk) {
                statusView.text = "الروت غير متاح — المختبر يقرأ نشاط النظام بالروت فقط."
                statusView.setTextColor(Ui.HIGH)
                fgView.text = "—"
                return
            }
            statusView.text = "المراقبة الحية تعمل كل ٢٫٥ ثانية · الروت متاح ✅"
            statusView.setTextColor(Ui.LOW)
            fgView.text = if (s.fg != null) "${label(s.fg, appList)}\n${s.fg}" else "غير معروف"
            eventsView.text = if (s.log.isEmpty()) "لا نشاط مسجّل بعد." else s.log.reversed().joinToString("\n")
            if (!full) return

            val sb = StringBuilder()
            sb.appendLine("● التطبيقات التي تعمل الآن (${s.running.size}):")
            if (s.running.isEmpty()) {
                sb.appendLine("  لا شيء.")
            } else {
                for ((pkg, pids) in s.running.entries.sortedByDescending { it.value.size }) {
                    sb.appendLine("  ${label(pkg, appList)}  [${pids.joinToString(",")}]")
                }
            }
            if (s.otherCount > 0) sb.appendLine("  + ${s.otherCount} عملية نظام أخرى")
            sb.appendLine()
            sb.appendLine("● اتصالات الشبكة النشطة (${s.net.size}):")
            if (s.net.isEmpty()) sb.appendLine("  لا اتصالات ظاهرة.") else for (l in s.net) sb.appendLine("  $l")
            sb.appendLine()
            sb.appendLine("● أقفال الاستيقاظ / منع النوم (${s.locks.size}):")
            if (s.locks.isEmpty()) sb.appendLine("  لا شيء يمنع النوم الآن.") else for (l in s.locks) sb.appendLine("  $l")
            sb.appendLine()
            sb.appendLine("● استُخدمت مؤخرًا:")
            if (s.recent.isEmpty()) sb.appendLine("  —") else for (p in s.recent) sb.appendLine("  ${label(p, appList)}")
            outputView.setTextColor(Ui.TEXT)
            outputView.text = sb.toString()

            actionsBox.removeAllViews()
            val targets = s.running.keys
                .filter { it != activity.packageName }
                .mapNotNull { pkg -> appList.firstOrNull { it.pkg == pkg } }
                .sortedByDescending { it.score }
                .take(8)
            if (targets.isEmpty()) return
            Ui.addRow(actionsBox, Ui.text(ctx, "إيقاف قسري سريع (بالروت):", 12.5f, Ui.HIGH, true), 0, 6, 0, 4)
            for (a in targets) {
                val row = LinearLayout(ctx)
                row.orientation = LinearLayout.HORIZONTAL
                val name = Ui.text(ctx, "${a.label} · ${a.score}", 12.5f, Ui.TEXT)
                name.maxLines = 1
                row.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val stop = Ui.button(ctx, "إيقاف")
                stop.setOnClickListener {
                    io.execute {
                        val out = RootShell.forceStop(a.pkg)
                        activity.runOnUiThread {
                            addEvent("⛔ أوقفتُ ${a.label} قسريًا")
                            eventsView.text = logCopy().reversed().joinToString("\n")
                            val msg = if (out.isBlank()) "تم إيقاف ${a.label}" else out.trim()
                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                row.addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                Ui.addRow(actionsBox, row, 0, 4, 0, 0)
            }
        }
    }
}
