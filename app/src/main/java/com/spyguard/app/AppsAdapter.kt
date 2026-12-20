package com.spyguard.app

import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppsAdapter(private val onClick: (AppInfo) -> Unit) :
    RecyclerView.Adapter<AppsAdapter.VH>() {

    private val items = ArrayList<AppInfo>()

    fun submit(list: List<AppInfo>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(root: LinearLayout) : RecyclerView.ViewHolder(root) {
        lateinit var label: TextView
        lateinit var pkg: TextView
        lateinit var meta: TextView
        lateinit var chip: TextView
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.HORIZONTAL
        root.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 12), Ui.dp(ctx, 14), Ui.dp(ctx, 12))
        root.background = Ui.rounded(ctx, Ui.CARD, 14)

        val lp = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            RecyclerView.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(Ui.dp(ctx, 12), Ui.dp(ctx, 5), Ui.dp(ctx, 12), Ui.dp(ctx, 5))
        root.layoutParams = lp

        val left = LinearLayout(ctx)
        left.orientation = LinearLayout.VERTICAL
        val label = Ui.text(ctx, "", 15f, Ui.TEXT, true)
        val pkg = Ui.text(ctx, "", 11f, Ui.MUTED)
        val meta = Ui.text(ctx, "", 11.5f, Ui.MUTED)
        left.addView(label)
        left.addView(pkg)
        left.addView(meta)

        val chip = Ui.chip(ctx, "", Ui.LOW)
        val chipWrap = LinearLayout(ctx)
        chipWrap.orientation = LinearLayout.VERTICAL
        chipWrap.addView(chip)

        root.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(
            chipWrap,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val vh = VH(root)
        vh.label = label
        vh.pkg = pkg
        vh.meta = meta
        vh.chip = chip
        return vh
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val a = items[position]
        holder.label.text = a.label
        holder.pkg.text = a.pkg

        val flags = StringBuilder()
        flags.append("خطر ${a.score} · ${a.level.label}")
        val dangerous = a.grantedDangerous().size
        if (dangerous > 0) flags.append(" · $dangerous أذونات خطرة")
        if (a.special.activeCount() > 0) flags.append(" · ${a.special.activeCount()} وصول خاص")
        if (!a.enabled) flags.append(" · معطّل")
        holder.meta.text = flags.toString()

        holder.chip.text = a.level.label
        holder.chip.background = Ui.rounded(
            holder.chip.context,
            Ui.colorFor(a.level),
            10
        )

        holder.itemView.setOnClickListener { onClick(a) }
    }

    override fun getItemCount(): Int = items.size
}
