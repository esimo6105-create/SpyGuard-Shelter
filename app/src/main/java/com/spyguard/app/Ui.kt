package com.spyguard.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Tiny programmatic UI kit: keeps the app free of layout XML and extra dependencies.
 */
object Ui {

    // NOTE: these are `val`, not `const val`: 0x....toInt() is not a compile-time constant.
    val BG = 0xFF0B1220.toInt()
    val CARD = 0xFF151E2E.toInt()
    val CARD2 = 0xFF1B2740.toInt()
    val TEXT = 0xFFE6EDF7.toInt()
    val MUTED = 0xFF8CA0B8.toInt()
    val ACCENT = 0xFF4F9CF9.toInt()
    val LOW = 0xFF2EA043.toInt()
    val MED = 0xFFD29922.toInt()
    val HIGH = 0xFFF0883E.toInt()
    val CRIT = 0xFFDA3633.toInt()

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun colorFor(level: RiskLevel): Int = when (level) {
        RiskLevel.LOW -> LOW
        RiskLevel.MEDIUM -> MED
        RiskLevel.HIGH -> HIGH
        RiskLevel.CRITICAL -> CRIT
    }

    fun text(
        c: Context,
        s: String,
        sp: Float,
        color: Int = TEXT,
        bold: Boolean = false
    ): TextView {
        val t = TextView(c)
        t.text = s
        t.setTextColor(color)
        t.textSize = sp
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    fun chip(c: Context, label: String, color: Int): TextView {
        val t = TextView(c)
        t.text = label
        t.setTextColor(0xFF06121F.toInt())
        t.textSize = 12f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4))
        t.background = rounded(c, color, 10)
        return t
    }

    fun card(c: Context, color: Int = CARD): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        l.background = rounded(c, color, 14)
        return l
    }

    fun rounded(c: Context, color: Int, radius: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(c, radius).toFloat()
        return g
    }

    fun button(c: Context, label: String, accent: Boolean = false): Button {
        val b = Button(c)
        b.text = label
        b.textSize = 13f
        b.isAllCaps = false
        b.setTextColor(if (accent) 0xFF06121F.toInt() else TEXT)
        b.backgroundTintList =
            ColorStateList.valueOf(if (accent) ACCENT else CARD2)
        b.minHeight = dp(c, 38)
        b.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4))
        return b
    }

    fun addRow(
        parent: LinearLayout,
        child: View,
        ml: Int = 0,
        mt: Int = 0,
        mr: Int = 0,
        mb: Int = 0,
        weight: Float = 0f
    ) {
        val lp = LinearLayout.LayoutParams(
            if (weight > 0f) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            weight
        )
        lp.setMargins(dp(parent.context, ml), dp(parent.context, mt), dp(parent.context, mr), dp(parent.context, mb))
        parent.addView(child, lp)
    }
}
