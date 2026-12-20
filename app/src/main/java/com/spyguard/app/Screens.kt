package com.spyguard.app

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.util.concurrent.Executors

/** Builds the "Defense" and "Guide" tabs programmatically. */
object Screens {

    private val io = Executors.newSingleThreadExecutor()

    fun defense(activity: Activity, root: Boolean): View {
        val ctx: Context = activity
        val scroll = ScrollView(ctx)
        scroll.setBackgroundColor(Ui.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 28))
        scroll.addView(col)

        Ui.addRow(
            col,
            Ui.text(ctx, "الدفاع — أغلق ما لا تحتاجه", 19f, Ui.TEXT, true)
        )
        Ui.addRow(
            col,
            Ui.text(
                ctx,
                if (root) "الروت متاح: أزرار «منع» تنفّذ الأمر فعليًا."
                else "بدون روت: الأزرار تنقلك إلى الشاشة الصحيحة فقط.",
                12f,
                if (root) Ui.LOW else Ui.MUTED
            ),
            0, 4, 0, 10
        )

        val items = listOf(
            Triple("إمكانية الوصول (Accessibility)", "أخطر إذن: يقرأ الشاشة وينقر بدلًا عنك", Nav.ACCESSIBILITY),
            Triple("الوصول إلى الإشعارات", "يقرأ رسائل البنك ورموز التحقق", Nav.NOTIFICATION_LISTENERS),
            Triple("مسؤولو الجهاز", "يمنعون إلغاء التثبيت ويتحكمون بالجهاز", Nav.DEVICE_ADMIN),
            Triple("الوصول إلى الاستخدام", "يعرف كل تطبيق فتحته ومتى", Nav.USAGE_ACCESS),
            Triple("الظهور فوق التطبيقات", "نوافذ فوق أي تطبيق — تُستخدم في النقر الوهمي", Nav.OVERLAY),
            Triple("تثبيت تطبيقات مجهولة", "يسمح بتثبيت برامج أخرى", Nav.UNKNOWN_SOURCES),
            Triple("VPN", "يمرر كل الترافيك من خلاله", Nav.VPN),
            Triple("لوحة الخصوصية", "من استخدم الكاميرا/المايك آخر 24 ساعة", Nav.PRIVACY),
            Triple("مدير الأذونات", "كل الأذونات حسب النوع", Nav.APPS),
            Triple("استخدام البيانات", "من يستهلك الشبكة في الخلفية", Nav.DATA_USAGE)
        )

        for ((title, desc, action) in items) {
            val card = Ui.card(ctx)
            Ui.addRow(card, Ui.text(ctx, title, 15f, Ui.TEXT, true))
            Ui.addRow(card, Ui.text(ctx, desc, 12f, Ui.MUTED), 0, 2, 0, 8)
            val b = Ui.button(ctx, "فتح", accent = true)
            b.setOnClickListener { Nav.openFirst(ctx, action, Nav.SECURITY, Nav.APPS) }
            Ui.addRow(card, b, 0, 0, 0, 0)
            Ui.addRow(col, card, 0, 0, 0, 10)
        }

        if (root) {
            val card = Ui.card(ctx, Ui.CARD2)
            Ui.addRow(card, Ui.text(ctx, "أدوات الروت", 15f, Ui.TEXT, true))
            Ui.addRow(
                card,
                Ui.text(ctx, "معلومات مباشرة من النظام — لا تُرسل لأي مكان.", 12f, Ui.MUTED),
                0, 2, 0, 8
            )

            val row1 = LinearLayout(ctx)
            row1.orientation = LinearLayout.HORIZONTAL
            val procs = Ui.button(ctx, "العمليات")
            procs.setOnClickListener {
                runAsync(activity, "العمليات النشطة") { RootShell.listProcesses() }
            }
            val net = Ui.button(ctx, "اتصالات الشبكة")
            net.setOnClickListener {
                runAsync(activity, "اتصالات الشبكة (uid)") { RootShell.networkByUid() }
            }
            row1.addView(procs, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row1.addView(net, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            Ui.addRow(card, row1)

            val row2 = LinearLayout(ctx)
            row2.orientation = LinearLayout.HORIZONTAL
            val a11y = Ui.button(ctx, "من يستخدم Accessibility")
            a11y.setOnClickListener {
                runAsync(activity, "Accessibility") {
                    val out = RootShell.run(
                        "dumpsys accessibility | grep -iE 'Service\\{|bound' | head -40"
                    )
                    if (out.isBlank()) "لا توجد خدمات وصول مفعّلة." else out
                }
            }
            row2.addView(a11y, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            Ui.addRow(card, row2, 0, 8, 0, 0)

            // Root provisioning of Shelter's work profile (no setup wizard needed)
            val prov = Ui.button(ctx, "إعداد ملف العمل بالروت", accent = true)
            prov.setOnClickListener {
                Dialogs.confirm(
                    ctx,
                    "إعداد ملف العمل بالروت",
                    "سينشئ SpyGuard ملف عمل مُدار (ShelterWork) ويثبّت العازل بداخله ويجعله مالك الملف — كل ذلك بالروت وبدون معالج الإعداد.\n\nبعدها افتح أيقونة Shelter (أو أعد فتحها) لإدارة التطبيقات المعزولة."
                ) {
                    runAsync(activity, "إعداد ملف العمل بالروت") {
                        val out = RootProvision.provision()
                        if (out.startsWith("OK")) {
                            "تم ✅ ملف العمل جاهز الآن.\nافتح أيقونة Shelter لإدارة التطبيقات المعزولة.\n\n$out"
                        } else {
                            out
                        }
                    }
                }
            }
            Ui.addRow(card, prov, 0, 8, 0, 0)

            Ui.addRow(col, card, 0, 6, 0, 10)
        }

        val tip = Ui.card(ctx)
        Ui.addRow(tip, Ui.text(ctx, "قاعدة سريعة", 15f, Ui.TEXT, true))
        Ui.addRow(
            tip,
            Ui.text(
                ctx,
                "أي تطبيق لا تعرف لماذا يريد Accessibility أو قراءة الإشعارات أو مسؤول الجهاز = أوقفه الآن، ثم راجع سبب طلبه.",
                12f,
                Ui.MUTED
            ),
            0, 4, 0, 0
        )
        Ui.addRow(col, tip, 0, 6, 0, 0)

        return scroll
    }

    fun guide(ctx: Context): View {
        val scroll = ScrollView(ctx)
        scroll.setBackgroundColor(Ui.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 28))
        scroll.addView(col)

        Ui.addRow(col, Ui.text(ctx, "الدليل — كيف تمنع التجسس", 19f, Ui.TEXT, true))
        Ui.addRow(
            col,
            Ui.text(ctx, "خطوات عملية مرتبة حسب الأهمية.", 12f, Ui.MUTED),
            0, 4, 0, 10
        )

        Advice.guide.forEachIndexed { index, (title, body) ->
            val card = Ui.card(ctx)
            Ui.addRow(card, Ui.text(ctx, "${index + 1}. $title", 15f, Ui.ACCENT, true))
            Ui.addRow(card, Ui.text(ctx, body, 12.5f, Ui.TEXT), 0, 6, 0, 0)
            Ui.addRow(col, card, 0, 0, 0, 10)
        }
        return scroll
    }

    fun shield(activity: Activity, root: Boolean, apps: List<AppInfo>): View {
        val ctx: Context = activity
        val scroll = ScrollView(ctx)
        scroll.setBackgroundColor(Ui.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 14), Ui.dp(ctx, 28))
        scroll.addView(col)

        Ui.addRow(col, Ui.text(ctx, "الدرع — أخفِ ما لا يجب أن يُرى", 19f, Ui.TEXT, true))
        Ui.addRow(
            col,
            Ui.text(
                ctx,
                if (root) "الروت متاح: التحصين والموقع المزيف يعملان مباشرة."
                else "بدون روت: الموقع المزيف يعمل بعد اختيار SpyGuard من خيارات المطور.",
                12f,
                if (root) Ui.LOW else Ui.MUTED
            ),
            0, 4, 0, 10
        )

        // ---------- Mock GPS
        val gps = Ui.card(ctx, Ui.CARD2)
        Ui.addRow(gps, Ui.text(ctx, "الموقع المزيف (Mock GPS)", 15f, Ui.TEXT, true))
        Ui.addRow(
            gps,
            Ui.text(
                ctx,
                "كل تطبيق يطلب موقعك سيحصل على الإحداثيات المكتوبة هنا بدلًا من موقعك الحقيقي.",
                12f,
                Ui.MUTED
            ),
            0, 2, 0, 8
        )

        val lat = EditText(ctx)
        lat.hint = "خط العرض lat"
        lat.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        lat.setTextColor(Ui.TEXT)
        lat.setHintTextColor(Ui.MUTED)
        lat.setText("30.0444")
        Ui.addRow(gps, lat)

        val lon = EditText(ctx)
        lon.hint = "خط الطول lon"
        lon.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        lon.setTextColor(Ui.TEXT)
        lon.setHintTextColor(Ui.MUTED)
        lon.setText("31.2357")
        Ui.addRow(gps, lon)

        val gpsRow = LinearLayout(ctx)
        gpsRow.orientation = LinearLayout.HORIZONTAL
        val start = Ui.button(ctx, "تشغيل الموقع المزيف", accent = true)
        start.setOnClickListener {
            val la = lat.text.toString().trim().toDoubleOrNull()
            val lo = lon.text.toString().trim().toDoubleOrNull()
            if (la == null || lo == null || la !in -90.0..90.0 || lo !in -180.0..180.0) {
                Toast.makeText(ctx, "إحداثيات غير صحيحة", Toast.LENGTH_SHORT).show()
            } else {
                runAsync(activity, "الموقع المزيف") { MockGps.start(ctx, la, lo) }
            }
        }
        val stop = Ui.button(ctx, "إيقاف")
        stop.setOnClickListener {
            runAsync(activity, "إيقاف الموقع المزيف") { MockGps.stop(ctx) }
        }
        gpsRow.addView(start, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        gpsRow.addView(stop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        Ui.addRow(gps, gpsRow, 0, 8, 0, 0)
        Ui.addRow(col, gps, 0, 0, 0, 10)

        // ---------- Lockdown
        val lock = Ui.card(ctx)
        Ui.addRow(lock, Ui.text(ctx, "التحصين الشامل", 15f, Ui.TEXT, true))
        Ui.addRow(
            lock,
            Ui.text(
                ctx,
                if (root) "يسحب كل الأذونات الخطرة، يمنع الكاميرا/المايك/الموقع/Overlay/الاستخدام على مستوى النظام، ويوقف التطبيقات."
                else "يتطلب روتًا — بدونه استخدم زر «منع» داخل كل تطبيق.",
                12f,
                Ui.MUTED
            ),
            0, 2, 0, 8
        )

        val risky = Lockdown.targetsRisky(apps)
        val b1 = Ui.button(ctx, "تحصين الخطرة فقط (${risky.size})", accent = true)
        b1.isEnabled = root
        b1.setOnClickListener {
            Dialogs.confirm(
                ctx,
                "تحصين ${risky.size} تطبيقًا خطرًا",
                "سيتم سحب كل الأذونات الخطرة من هذه التطبيقات ثم إيقافها قسريًا. قد تتوقف بعض التطبيقات عن العمل جزئيًا."
            ) {
                runAsync(activity, "التحصين") { Lockdown.apply(ctx, risky) }
            }
        }
        Ui.addRow(lock, b1, 0, 0, 0, 0)

        val b2 = Ui.button(ctx, "تحصين كل التطبيقات (${apps.size})")
        b2.isEnabled = root
        b2.setOnClickListener {
            Dialogs.confirm(
                ctx,
                "تحصين كل التطبيقات",
                "سيتم سحب كل الأذونات الخطرة من جميع تطبيقات المستخدم ثم إيقافها. قرار قوي — استخدمه عندما تريد إغلاق كل شيء."
            ) {
                runAsync(activity, "التحصين الشامل") { Lockdown.apply(ctx, apps) }
            }
        }
        Ui.addRow(lock, b2, 0, 8, 0, 0)
        Ui.addRow(col, lock, 0, 0, 0, 10)

        // ---------- Who can watch you
        val watchers = apps.filter {
            it.special.accessibility || it.special.notificationListener || it.special.usageAccess
        }
        val watch = Ui.card(ctx)
        Ui.addRow(watch, Ui.text(ctx, "من يستطيع رؤية نشاطك الآن (${watchers.size})", 15f, Ui.TEXT, true))
        if (watchers.isEmpty()) {
            Ui.addRow(
                watch,
                Ui.text(
                    ctx,
                    "لا يوجد تطبيق يملك Accessibility أو قراءة الإشعارات أو الوصول إلى الاستخدام.",
                    12f,
                    Ui.MUTED
                ),
                0, 4, 0, 0
            )
        } else {
            for (a in watchers.take(25)) {
                val flags = ArrayList<String>()
                if (a.special.accessibility) flags.add("Accessibility")
                if (a.special.notificationListener) flags.add("إشعارات")
                if (a.special.usageAccess) flags.add("استخدام")
                Ui.addRow(
                    watch,
                    Ui.text(ctx, "• ${a.label} — ${flags.joinToString(" + ")}", 12.5f, Ui.CRIT),
                    0, 4, 0, 0
                )
            }
        }
        Ui.addRow(col, watch, 0, 0, 0, 10)

        // ---------- Shelter (merged into this APK)
        val shelter = Ui.card(ctx, Ui.CARD2)
        Ui.addRow(shelter, Ui.text(ctx, "Shelter — اعزل التطبيق قبل تشغيله", 15f, Ui.TEXT, true))
        Ui.addRow(
            shelter,
            Ui.text(
                ctx,
                "Shelter مدمج الآن في هذا التطبيق: من تفاصيل أي تطبيق اضغط «عزل في Shelter» ليُثبَّت داخل ملف العمل المعزول (بلا جهات اتصال، بلا ملفات، بلا رسائل). عند عدم الحاجة أوقف ملف العمل بالكامل من إعدادات النظام.",
                12f,
                Ui.MUTED
            ),
            0, 2, 0, 8
        )

        if (ShelterBridge.canIsolate(ctx)) {
            val topRisky = apps.filter { !it.system && it.score >= 46 }.take(5)
            if (topRisky.isNotEmpty()) {
                Ui.addRow(shelter, Ui.text(ctx, "أسرع عزل — أخطر التطبيقات:", 12.5f, Ui.HIGH, true), 0, 2, 0, 4)
                for (a in topRisky) {
                    val row = LinearLayout(ctx)
                    row.orientation = LinearLayout.HORIZONTAL
                    val name = Ui.text(ctx, "${a.label} · ${a.score}", 12.5f, Ui.TEXT)
                    name.maxLines = 1
                    row.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    val iso = Ui.button(ctx, "عزل")
                    iso.setOnClickListener {
                        Dialogs.confirm(
                            ctx,
                            "عزل ${a.label}",
                            "سيُثبَّت التطبيق داخل ملف العمل المعزول في Shelter.\nمع الروت يتم التثبيت مباشرة وبصمت، وبدونه يُفتح Shelter لإكماله."
                        ) {
                            runAsync(activity, "عزل ${a.label} في ملف العمل") {
                                ShelterBridge.isolateSmart(ctx, a.pkg)
                            }
                        }
                    }
                    row.addView(iso, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                    Ui.addRow(shelter, row, 0, 4, 0, 0)
                }
            }
        }

        val sh = Ui.button(ctx, "فتح إدارة Shelter", accent = true)
        sh.setOnClickListener {
            if (!ShelterBridge.openShelter(ctx)) {
                Toast.makeText(ctx, "تعذّر فتح Shelter", Toast.LENGTH_SHORT).show()
            }
        }
        Ui.addRow(shelter, sh, 0, 8, 0, 0)
        Ui.addRow(col, shelter, 0, 0, 0, 10)

        // ---------- honest limits
        val truth = Ui.card(ctx)
        Ui.addRow(truth, Ui.text(ctx, "ما لا يمكن مزيفه بتطبيق عادي", 15f, Ui.TEXT, true))
        for (line in listOf(
            "IMEI / الرقم التسلسلي / Android ID: تحتاج Xposed/LSPosed أو تغييرًا على مستوى النظام.",
            "جهات الاتصال والرسائل والملفات: لا يمكن حقن بيانات مزيفة لتطبيق آخر — الحل هو العزل في Shelter أو سحب الإذن.",
            "كشف الـ VPN: بعض التطبيقات ترفض العمل عند وجود VPN — استخدم Private DNS بدلًا منه حيث أمكن.",
            "لإخفاء قائمة التطبيقات عن تطبيق معين مع الروت: وحدة Hide My Applist (LSPosed)."
        )) {
            Ui.addRow(truth, Ui.text(ctx, "• $line", 12.5f, Ui.MUTED), 0, 5, 0, 0)
        }
        Ui.addRow(col, truth, 0, 0, 0, 0)

        return scroll
    }

    private fun runAsync(activity: Activity, title: String, block: () -> String) {
        io.execute {
            val out = try {
                block().ifBlank { "لا توجد مخرجات." }
            } catch (t: Throwable) {
                "ERROR: ${t.message}"
            }
            activity.runOnUiThread { Dialogs.text(activity, title, out) }
        }
    }
}
