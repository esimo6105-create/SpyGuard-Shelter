package com.spyguard.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Safe navigation to system settings screens. */
object Nav {

    fun open(ctx: Context, action: String, uri: Uri? = null): Boolean {
        val intent = Intent(action)
        if (uri != null) intent.data = uri
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            true
        } catch (t: Throwable) {
            Toast.makeText(ctx, "هذه الشاشة غير موجودة على هذا الجهاز", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openFirst(ctx: Context, vararg actions: String): Boolean {
        for (a in actions) {
            val i = Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(ctx.packageManager) != null) {
                return open(ctx, a)
            }
        }
        Toast.makeText(ctx, "هذه الشاشة غير موجودة على هذا الجهاز", Toast.LENGTH_SHORT).show()
        return false
    }

    fun appDetails(ctx: Context, pkg: String) =
        open(ctx, "android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:$pkg"))

    // --- concrete screens used by the Defense tab
    const val ACCESSIBILITY = "android.settings.ACCESSIBILITY_SETTINGS"
    const val NOTIFICATION_LISTENERS = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"
    const val DEVICE_ADMIN = "android.settings.DEVICE_ADMIN_SETTINGS"
    const val SECURITY = "android.settings.SECURITY_SETTINGS"
    const val USAGE_ACCESS = "android.settings.USAGE_ACCESS_SETTINGS"
    const val OVERLAY = "android.settings.action.MANAGE_OVERLAY_PERMISSION"
    const val UNKNOWN_SOURCES = "android.settings.MANAGE_UNKNOWN_APP_SOURCES"
    const val VPN = "android.settings.VPN_SETTINGS"
    const val PRIVACY = "android.settings.PRIVACY_SETTINGS"
    const val APPS = "android.settings.APPLICATION_SETTINGS"
    const val MANAGE_APPS = "android.settings.MANAGE_APPLICATIONS_SETTINGS"
    const val DATA_USAGE = "android.settings.DATA_USAGE_SETTINGS"
    const val BATTERY = "android.settings.BATTERY_SAVER_SETTINGS"
}

/** Shared dialogs. */
object Dialogs {

    fun text(ctx: Context, title: String, body: String, onClose: (() -> Unit)? = null) {
        val tv = TextView(ctx)
        tv.text = body
        tv.setTextColor(Ui.TEXT)
        tv.textSize = 11f
        tv.typeface = Typeface.MONOSPACE
        tv.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12))
        val scroll = ScrollView(ctx)
        scroll.addView(tv)
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("إغلاق") { d, _ ->
                d.dismiss()
                onClose?.invoke()
            }
            .setOnCancelListener { onClose?.invoke() }
            .show()
    }

    fun confirm(ctx: Context, title: String, message: String, onYes: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("تنفيذ") { d, _ ->
                d.dismiss()
                onYes()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
