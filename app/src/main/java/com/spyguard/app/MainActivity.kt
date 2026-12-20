package com.spyguard.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()

    private lateinit var status: TextView
    private lateinit var adapter: AppsAdapter
    private lateinit var list: RecyclerView
    private lateinit var defenseHolder: FrameLayout
    private lateinit var shieldHolder: FrameLayout
    private lateinit var labHolder: FrameLayout
    private lateinit var guide: View
    private lateinit var tabs: List<Button>
    private var lab: Lab.Live? = null

    private var apps: List<AppInfo> = emptyList()
    private var rootAvailable = false
    private var showSystem = false
    private var currentTab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        refresh()
    }

    private fun dp(v: Int): Int = Ui.dp(this, v)

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Ui.BG)
        setContentView(root)

        // header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.setPadding(dp(16), dp(18), dp(16), dp(6))
        header.addView(Ui.text(this, "SpyGuard", 24f, Ui.ACCENT, true))
        status = Ui.text(this, "جارٍ الفحص…", 12.5f, Ui.MUTED)
        header.addView(status)
        root.addView(header)

        // Inside the root-only isolated guest space: clear banner + way back to user 0
        val myUser = GuestSpace.currentUserId()
        if (myUser != 0) {
            val banner = LinearLayout(this)
            banner.orientation = LinearLayout.VERTICAL
            banner.setBackgroundColor(Ui.CARD2)
            banner.setPadding(dp(14), dp(10), dp(14), dp(10))
            banner.addView(Ui.text(this, "أنت داخل مساحة العزل (المستخدم $myUser)", 13.5f, Ui.ACCENT, true))
            banner.addView(
                Ui.text(
                    this,
                    "كل ما هنا منفصل عن ملفاتك وجهات اتصالك ورسائلك في المستخدم الرئيسي.",
                    11.5f,
                    Ui.MUTED
                )
            )
            val back = Ui.button(this, "العودة إلى المستخدم الرئيسي", accent = true)
            back.setOnClickListener { returnToOwner() }
            banner.addView(
                back,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            root.addView(banner)
        }

        // actions
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.setPadding(dp(14), 0, dp(14), dp(6))

        val rescan = Ui.button(this, "إعادة الفحص")
        rescan.setOnClickListener { refresh() }
        val export = Ui.button(this, "تصدير تقرير")
        export.setOnClickListener { exportReport() }

        actions.addView(rescan, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(export, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(actions)

        // system toggle
        val sys = CheckBox(this)
        sys.text = "إظهار تطبيقات النظام"
        sys.setTextColor(Ui.MUTED)
        sys.textSize = 12f
        sys.setPadding(dp(16), 0, dp(16), 0)
        sys.setOnCheckedChangeListener { _, checked ->
            showSystem = checked
            refresh()
        }
        root.addView(sys)

        // tabs
        val tabRow = LinearLayout(this)
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.setPadding(dp(14), dp(6), dp(14), dp(6))

        val tabApps = Ui.button(this, "التطبيقات", accent = true)
        val tabShield = Ui.button(this, "الدرع")
        val tabLab = Ui.button(this, "المختبر")
        val tabDefense = Ui.button(this, "الدفاع")
        val tabGuide = Ui.button(this, "الدليل")
        tabApps.setOnClickListener { selectTab(0) }
        tabShield.setOnClickListener { selectTab(1) }
        tabLab.setOnClickListener { selectTab(2) }
        tabDefense.setOnClickListener { selectTab(3) }
        tabGuide.setOnClickListener { selectTab(4) }
        for (b in listOf(tabApps, tabShield, tabLab, tabDefense, tabGuide)) {
            b.textSize = 11.5f
            b.setPadding(dp(2), dp(4), dp(2), dp(4))
            b.minWidth = 0
            b.minimumWidth = 0
            tabRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabRow)
        tabs = listOf(tabApps, tabShield, tabLab, tabDefense, tabGuide)

        // content
        val content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        list = RecyclerView(this)
        list.layoutManager = LinearLayoutManager(this)
        adapter = AppsAdapter { openDetail(it) }
        list.adapter = adapter
        list.setBackgroundColor(Ui.BG)
        content.addView(list, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        shieldHolder = FrameLayout(this)
        content.addView(shieldHolder, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        labHolder = FrameLayout(this)
        content.addView(labHolder, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        defenseHolder = FrameLayout(this)
        content.addView(defenseHolder, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        guide = Screens.guide(this)
        content.addView(guide, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        selectTab(0)
    }

    private fun selectTab(index: Int) {
        currentTab = index
        list.visibility = if (index == 0) View.VISIBLE else View.GONE
        shieldHolder.visibility = if (index == 1) View.VISIBLE else View.GONE
        labHolder.visibility = if (index == 2) View.VISIBLE else View.GONE
        defenseHolder.visibility = if (index == 3) View.VISIBLE else View.GONE
        guide.visibility = if (index == 4) View.VISIBLE else View.GONE
        tabs.forEachIndexed { i, b ->
            b.backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (i == index) Ui.ACCENT else Ui.CARD2
            )
            b.setTextColor(if (i == index) 0xFF06121F.toInt() else Ui.TEXT)
        }
        if (index == 2) {
            if (lab == null) {
                val l = Lab.Live(this, { apps }) { rootAvailable }
                lab = l
                labHolder.addView(
                    l.view,
                    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                )
            }
            lab?.start()
        } else {
            lab?.stop()
        }
    }

    override fun onDestroy() {
        lab?.stop()
        super.onDestroy()
    }

    private fun returnToOwner() {
        io.execute {
            val out = try {
                GuestSpace.returnToMain()
            } catch (t: Throwable) {
                "ERROR: ${t.message}"
            }
            runOnUiThread {
                if (out == "OK") {
                    Toast.makeText(this, "جارٍ العودة إلى المستخدم الرئيسي…", Toast.LENGTH_LONG).show()
                } else {
                    Dialogs.text(
                        this,
                        "العودة إلى المستخدم الرئيسي",
                        "تعذّر تبديل المستخدم من هنا (الروت غير متاح داخل مساحة الضيف).\n\n" +
                            "أعد تشغيل الجهاز — سيعود تلقائيًا إلى المستخدم الرئيسي (0).\n\n$out"
                    )
                }
            }
        }
    }

    private fun refresh() {
        status.text = "جارٍ فحص التطبيقات…"
        io.execute {
            val scanned = try {
                Scanner.scan(this, showSystem)
            } catch (t: Throwable) {
                emptyList()
            }
            val rootOk = try {
                RootShell.hasRoot()
            } catch (t: Throwable) {
                false
            }
            val spaceId = if (rootOk) {
                try {
                    GuestSpace.spaceUserId()
                } catch (t: Throwable) {
                    null
                }
            } else {
                null
            }
            val myUser = GuestSpace.currentUserId()
            runOnUiThread {
                rootAvailable = rootOk
                apps = scanned
                adapter.submit(scanned)
                val high = scanned.count { it.score >= 46 }
                status.text = buildString {
                    append("${scanned.size} تطبيقًا · ")
                    append("$high بحاجة مراجعة · ")
                    append(if (rootOk) "الروت: متاح ✅" else "الروت: غير متاح (فتح الإعدادات فقط)")
                    if (myUser != 0) append(" · مساحة العزل ($myUser)")
                }
                shieldHolder.removeAllViews()
                shieldHolder.addView(Screens.shield(this, rootOk, scanned))
                defenseHolder.removeAllViews()
                defenseHolder.addView(
                    Screens.defense(this, rootOk, spaceId, inSpace = myUser != 0, currentUser = myUser)
                )
                shieldHolder.visibility = if (currentTab == 1) View.VISIBLE else View.GONE
                defenseHolder.visibility = if (currentTab == 3) View.VISIBLE else View.GONE
            }
        }
    }

    private fun openDetail(info: AppInfo) {
        startActivity(
            Intent(this, AppDetailActivity::class.java).putExtra("pkg", info.pkg)
        )
    }

    private fun exportReport() {
        if (apps.isEmpty()) {
            Toast.makeText(this, "لا يوجد تقرير بعد", Toast.LENGTH_SHORT).show()
            return
        }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.appendLine("SpyGuard report — $stamp")
        sb.appendLine("root: $rootAvailable")
        sb.appendLine("apps: ${apps.size}")
        sb.appendLine()
        for (a in apps) {
            sb.appendLine("=== ${a.label} (${a.pkg})")
            sb.appendLine("    risk=${a.score} (${a.level.label})  version=${a.versionName}  targetSdk=${a.targetSdk}")
            sb.appendLine("    installer=${a.installer}  installed=${a.firstInstallDate()}  enabled=${a.enabled}")
            val granted = a.granted().map { it.name }
            sb.appendLine("    granted: ${granted.joinToString(", ")}")
            val special = ArrayList<String>()
            if (a.special.accessibility) special.add("accessibility")
            if (a.special.notificationListener) special.add("notification-listener")
            if (a.special.deviceAdmin) special.add("device-admin")
            if (a.special.usageAccess) special.add("usage-access")
            if (a.special.overlay) special.add("overlay")
            if (a.special.installUnknown) special.add("install-unknown")
            if (a.special.cameraOp) special.add("camera-op")
            if (a.special.micOp) special.add("mic-op")
            if (a.special.locationOp) special.add("location-op")
            sb.appendLine("    special: ${special.joinToString(", ")}")
            sb.appendLine("    reasons:")
            for (r in a.reasons) sb.appendLine("      - $r")
            sb.appendLine()
        }
        val report = sb.toString()

        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("SpyGuard report", report))

        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, report)
        startActivity(Intent.createChooser(send, "مشاركة تقرير SpyGuard"))
        Toast.makeText(this, "التقرير نُسخ إلى الحافظة", Toast.LENGTH_SHORT).show()
    }
}
