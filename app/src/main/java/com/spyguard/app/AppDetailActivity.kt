package com.spyguard.app

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class AppDetailActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var content: LinearLayout
    private var pkg: String = ""
    private var rootOk = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra("pkg").orEmpty()
        if (pkg.isEmpty()) {
            finish()
            return
        }

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.BG)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(14), dp(14), dp(14), dp(30))
        scroll.addView(content)
        setContentView(scroll)
        load()
    }

    private fun dp(v: Int): Int = Ui.dp(this, v)

    private fun gap(w: Int): View {
        val v = View(this)
        v.layoutParams = LinearLayout.LayoutParams(dp(w), 1)
        return v
    }

    private fun load() {
        content.removeAllViews()
        Ui.addRow(content, Ui.text(this, "جارٍ التحميل…", 14f, Ui.MUTED))
        io.execute {
            val found = try {
                Scanner.scanOne(this, pkg)
            } catch (t: Throwable) {
                null
            }
            val root = try {
                RootShell.hasRoot()
            } catch (t: Throwable) {
                false
            }
            runOnUiThread {
                rootOk = root
                if (found == null) {
                    Toast.makeText(this, "لم أجد التطبيق", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    render(found)
                }
            }
        }
    }

    private fun render(a: AppInfo) {
        content.removeAllViews()

        // ---------- header
        val head = Ui.card(this)
        Ui.addRow(head, Ui.text(this, a.label, 20f, Ui.TEXT, true))
        Ui.addRow(head, Ui.text(this, a.pkg, 11.5f, Ui.MUTED), 0, 2, 0, 8)

        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.gravity = Gravity.CENTER_VERTICAL
        chipRow.addView(Ui.chip(this, "خطر ${a.score} · ${a.level.label}", Ui.colorFor(a.level)))
        chipRow.addView(gap(8))
        if (!a.enabled) chipRow.addView(Ui.chip(this, "معطّل", Ui.MED))
        if (a.special.activeCount() > 0) {
            chipRow.addView(gap(8))
            chipRow.addView(Ui.chip(this, "${a.special.activeCount()} وصول خاص", Ui.HIGH))
        }
        Ui.addRow(head, chipRow, 0, 0, 0, 8)

        Ui.addRow(head, Ui.text(this, "الإصدار ${a.versionName} · targetSdk ${a.targetSdk}", 12f, Ui.MUTED))
        Ui.addRow(head, Ui.text(this, "المصدر: ${a.installer}", 12f, Ui.MUTED))
        Ui.addRow(head, Ui.text(this, "تاريخ التثبيت: ${a.firstInstallDate()} · UID ${a.uid}", 12f, Ui.MUTED))

        val open = Ui.button(this, "فتح إعدادات التطبيق", accent = true)
        open.setOnClickListener { Nav.appDetails(this, a.pkg) }
        Ui.addRow(head, open, 0, 10, 0, 0)

        // Merged Shelter: clone this app into the isolated work profile
        if (ShelterBridge.canIsolate(this)) {
            val isolate = Ui.button(this, "عزل في Shelter (ملف العمل)")
            isolate.setOnClickListener {
                Dialogs.confirm(
                    this,
                    "عزل ${a.label} في ملف العمل",
                    "سيُثبَّت التطبيق داخل مساحة العزل.\n\n• مع الروت: تثبيت صامت مباشر في ملف العمل (Shelter) دون أي نوافذ.\n• إن كان النظام يمنع ملف العمل (Knox في سامسونج المروتة): يُنشئ SpyGuard «مساحة العزل البديلة» (مستخدم ضيف) ويثبّت التطبيق داخلها بصمت بالروت.\n• بدون روت: يُفتح Shelter لإكمال التثبيت عبر مثبّت أندرويد.\n• المساحة منفصلة: لا يرى التطبيق جهات اتصالك ولا ملفاتك ولا رسائلك."
                ) {
                    io.execute {
                        val msg = try {
                            ShelterBridge.isolateSmart(this, a.pkg)
                        } catch (t: Throwable) {
                            "ERROR: ${t.message}"
                        }
                        runOnUiThread {
                            Dialogs.text(this, "عزل ${a.label} في ملف العمل", msg)
                        }
                    }
                }
            }
            Ui.addRow(head, isolate, 0, 8, 0, 0)
        }
        Ui.addRow(content, head, 0, 0, 0, 10)

        // ---------- reasons
        val reasons = Ui.card(this)
        Ui.addRow(reasons, Ui.text(this, "لماذا هذه الدرجة؟", 15f, Ui.TEXT, true))
        for (r in a.reasons) {
            Ui.addRow(reasons, Ui.text(this, "• $r", 12.5f, Ui.TEXT), 0, 4, 0, 0)
        }
        Ui.addRow(content, reasons, 0, 0, 0, 10)

        // ---------- granted permissions
        val permsCard = Ui.card(this)
        val granted = a.granted()
        Ui.addRow(
            permsCard,
            Ui.text(this, "أذونات ممنوحة (${granted.size})", 15f, Ui.TEXT, true)
        )
        Ui.addRow(
            permsCard,
            Ui.text(
                this,
                if (rootOk) "زر «إلغاء» ينفّذ pm revoke فعليًا."
                else "بدون روت: الزر يفتح شاشة الإذن لتلغيها يدويًا.",
                11.5f,
                Ui.MUTED
            ),
            0, 2, 0, 8
        )

        if (granted.isEmpty()) {
            Ui.addRow(permsCard, Ui.text(this, "لا يوجد أي إذن ممنوح.", 12.5f, Ui.MUTED))
        }

        for (p in granted) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL

            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            val important = Perms.isDangerous(p.name)
            col.addView(
                Ui.text(
                    this,
                    Perms.label(p.name),
                    13f,
                    if (important) Ui.HIGH else Ui.TEXT,
                    important
                )
            )
            col.addView(Ui.text(this, p.name.removePrefix("android.permission."), 10.5f, Ui.MUTED))
            row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val b = Ui.button(this, if (rootOk) "إلغاء" else "فتح")
            b.setOnClickListener {
                if (rootOk) {
                    Dialogs.confirm(
                        this,
                        "إلغاء ${Perms.label(p.name)}",
                        "سيتم تنفيذ:\npm revoke $pkg ${p.name}"
                    ) {
                        runRoot("إلغاء ${Perms.label(p.name)}", "pm revoke $pkg ${p.name}", reload = true)
                    }
                } else {
                    Nav.appDetails(this, a.pkg)
                }
            }
            row.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            Ui.addRow(permsCard, row, 0, 4, 0, 4)
        }
        Ui.addRow(content, permsCard, 0, 0, 0, 10)

        // ---------- denied permissions (compact)
        val denied = a.denied()
        if (denied.isNotEmpty()) {
            val card = Ui.card(this)
            Ui.addRow(card, Ui.text(this, "مطلوب لكن غير ممنوح (${denied.size})", 15f, Ui.TEXT, true))
            Ui.addRow(
                card,
                Ui.text(this, denied.joinToString(", ") { it.name.removePrefix("android.permission.") }, 11.5f, Ui.MUTED),
                0, 4, 0, 0
            )
            Ui.addRow(content, card, 0, 0, 0, 10)
        }

        // ---------- special access
        val special = Ui.card(this)
        Ui.addRow(special, Ui.text(this, "الوصول الخاص", 15f, Ui.TEXT, true))
        specialRow(special, "إمكانية الوصول (Accessibility)", a.special.accessibility, Nav.ACCESSIBILITY, null)
        specialRow(special, "قراءة الإشعارات", a.special.notificationListener, Nav.NOTIFICATION_LISTENERS, null)
        specialRow(special, "مسؤول الجهاز", a.special.deviceAdmin, Nav.DEVICE_ADMIN, null)
        specialRow(special, "الوصول إلى الاستخدام", a.special.usageAccess, Nav.USAGE_ACCESS, "android:get_usage_stats")
        specialRow(special, "الظهور فوق التطبيقات", a.special.overlay, Nav.OVERLAY, "android:system_alert_window")
        specialRow(special, "تثبيت تطبيقات مجهولة", a.special.installUnknown, Nav.UNKNOWN_SOURCES, "android:request_install_packages")
        specialRow(special, "كاميرا (app-op)", a.special.cameraOp, null, "android:camera")
        specialRow(special, "ميكروفون (app-op)", a.special.micOp, null, "android:record_audio")
        specialRow(special, "موقع (app-op)", a.special.locationOp, null, "android:fine_location")
        Ui.addRow(content, special, 0, 0, 0, 10)

        // ---------- root tools
        if (rootOk) {
            val tools = Ui.card(this, Ui.CARD2)
            Ui.addRow(tools, Ui.text(this, "أدوات الروت", 15f, Ui.TEXT, true))

            val r1 = LinearLayout(this)
            r1.orientation = LinearLayout.HORIZONTAL
            val ops = Ui.button(this, "appops")
            ops.setOnClickListener {
                io.execute {
                    val out = try {
                        RootShell.appOpsDump(pkg)
                    } catch (t: Throwable) {
                        "ERROR: ${t.message}"
                    }
                    runOnUiThread { Dialogs.text(this, "appops — $pkg", out.ifBlank { "لا توجد مخرجات." }) }
                }
            }
            val dump = Ui.button(this, "dumpsys")
            dump.setOnClickListener {
                io.execute {
                    val out = try {
                        RootShell.packageDump(pkg)
                    } catch (t: Throwable) {
                        "ERROR: ${t.message}"
                    }
                    runOnUiThread { Dialogs.text(this, "dumpsys — $pkg", out.ifBlank { "لا توجد مخرجات." }) }
                }
            }
            r1.addView(ops, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            r1.addView(dump, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            Ui.addRow(tools, r1, 0, 8, 0, 0)

            val r2 = LinearLayout(this)
            r2.orientation = LinearLayout.HORIZONTAL
            val stop = Ui.button(this, "إيقاف قسري")
            stop.setOnClickListener {
                Dialogs.confirm(this, "إيقاف قسري", "am force-stop $pkg") {
                    runRoot("إيقاف قسري", "am force-stop $pkg", reload = false)
                }
            }
            val disable = Ui.button(this, "تعطيل")
            disable.setOnClickListener {
                Dialogs.confirm(
                    this,
                    "تعطيل التطبيق",
                    "سيختفي التطبيق ويُوقف بالكامل. يمكنك إعادة تفعيله من هنا."
                ) {
                    runRoot("تعطيل", "pm disable-user --user 0 $pkg", reload = true)
                }
            }
            val enable = Ui.button(this, "تفعيل")
            enable.setOnClickListener {
                runRoot("تفعيل", "pm enable $pkg", reload = true)
            }
            r2.addView(stop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            r2.addView(disable, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            r2.addView(enable, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            Ui.addRow(tools, r2, 0, 8, 0, 0)

            val nuke = Ui.button(this, "إلغاء كل الأذونات الخطرة", accent = true)
            nuke.setOnClickListener {
                val dangerous = a.grantedDangerous()
                if (dangerous.isEmpty()) {
                    Toast.makeText(this, "لا توجد أذونات خطرة ممنوحة", Toast.LENGTH_SHORT).show()
                } else {
                    Dialogs.confirm(
                        this,
                        "إلغاء ${dangerous.size} إذنًا",
                        "سيتم إلغاء كل الأذونات الخطرة ثم إيقاف التطبيق قسريًا.\nقد يتوقف التطبيق عن العمل بشكل صحيح."
                    ) {
                        val sb = StringBuilder()
                        for (p in dangerous) {
                            sb.append("pm revoke $pkg ${p.name} 2>/dev/null; ")
                            val op = Perms.appOpFor(p.name)
                            if (op != null) sb.append("cmd appops set $pkg $op ignore 2>/dev/null; ")
                        }
                        sb.append("am force-stop $pkg")
                        runRoot("إلغاء الأذونات", sb.toString(), reload = true)
                    }
                }
            }
            Ui.addRow(tools, nuke, 0, 10, 0, 0)
            Ui.addRow(content, tools, 0, 0, 0, 10)
        }

        // ---------- advice
        val advice = Ui.card(this)
        Ui.addRow(advice, Ui.text(this, "ماذا تفعل؟", 15f, Ui.TEXT, true))
        for (line in Advice.forApp(a)) {
            Ui.addRow(advice, Ui.text(this, "• $line", 12.5f, Ui.TEXT), 0, 5, 0, 0)
        }
        Ui.addRow(content, advice, 0, 0, 0, 0)
    }

    private fun specialRow(
        card: LinearLayout,
        title: String,
        on: Boolean,
        action: String?,
        op: String?
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val state = Ui.text(
            this,
            "$title: ${if (on) "مفعّل" else "مغلق"}",
            12.5f,
            if (on) Ui.CRIT else Ui.MUTED,
            on
        )
        row.addView(state, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (rootOk && op != null && on) {
            val deny = Ui.button(this, "منع")
            deny.setOnClickListener {
                Dialogs.confirm(
                    this,
                    "منع $title",
                    "سيتم تنفيذ:\ncmd appops set $pkg $op ignore"
                ) {
                    runRoot("منع $title", "cmd appops set $pkg $op ignore", reload = true)
                }
            }
            row.addView(deny, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        if (action != null) {
            val open = Ui.button(this, "فتح")
            open.setOnClickListener { Nav.openFirst(this, action) }
            row.addView(open, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        Ui.addRow(card, row, 0, 5, 0, 5)
    }

    private fun runRoot(title: String, cmd: String, reload: Boolean) {
        io.execute {
            val out = try {
                RootShell.run(cmd)
            } catch (t: Throwable) {
                "ERROR: ${t.message}"
            }
            runOnUiThread {
                Dialogs.text(this, title, out.ifBlank { "تم التنفيذ (بدون مخرجات)." })
                if (reload) load()
            }
        }
    }
}
