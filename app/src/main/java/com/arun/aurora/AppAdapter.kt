package com.arun.aurora

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ItemAdapter(
    private val onClick: (Item) -> Unit,
    private val onLong: (Item) -> Unit,
    private val onFocus: (Item, View) -> Unit
) : RecyclerView.Adapter<ItemAdapter.VH>() {

    var accent: Int = 0xFF6EA8FF.toInt()
    var upFocusId: Int = View.NO_ID
    private var items: List<Item> = emptyList()

    fun submit(list: List<Item>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.icon)
        val label: TextView = v.findViewById(R.id.label)
        val glow: View = v.findViewById(R.id.glow)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_app, p, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val item = items[pos]
        val ctx = h.itemView.context
        val app = item.app
        val dp = ctx.resources.displayMetrics.density

        h.itemView.animate().cancel()
        h.itemView.scaleX = 1f
        h.itemView.scaleY = 1f
        h.itemView.elevation = 0f
        h.itemView.background = Ui.tileBg(ctx, accent, false)
        h.glow.background = GlowDrawable(accent)
        h.glow.alpha = 0f
        h.icon.alpha = 1f
        h.icon.clipToOutline = true
        h.icon.background = Ui.roundBg(ctx, 14, Ui.alpha(0xFFFFFF, 0x1A), Ui.alpha(0xFFFFFF, 0x1F), 1)
        h.icon.setPadding(0, 0, 0, 0)

        h.label.text = Lang.t(ctx, item.label)
        h.label.setTextColor(Palette.text(ctx))
        h.label.alpha = 0.92f

        if (upFocusId != View.NO_ID) h.itemView.nextFocusUpId = upFocusId
        h.itemView.setOnClickListener { onClick(item) }
        h.itemView.setOnLongClickListener { onLong(item); true }
        h.itemView.setOnFocusChangeListener { v, focused ->
            v.animate().cancel()
            v.background = Ui.tileBg(ctx, accent, focused)
            v.animate()
                .scaleX(if (focused) 1.12f else 1f)
                .scaleY(if (focused) 1.12f else 1f)
                .setDuration(if (focused) 220 else 160)
                .setInterpolator(if (focused) OvershootInterpolator(1.4f) else android.view.animation.DecelerateInterpolator())
                .start()
            v.elevation = if (focused) 12f * dp else 0f
            h.label.alpha = if (focused) 1f else 0.92f
            h.glow.animate().cancel()
            h.glow.animate().alpha(if (focused) 1f else 0f).setDuration(if (focused) 240 else 140).start()
            if (focused) onFocus(item, v)
        }

        // cached icon first, then a background load; placeholders keep the row stable
        val key = item.id
        h.icon.tag = key
        val ready = Icons.cached(key)
        if (ready != null) {
            paint(h, ready)
        } else if (app != null) {
            h.icon.scaleType = ImageView.ScaleType.FIT_CENTER
            h.icon.setImageDrawable(BadgeDrawable(initial(item.label), 0xFF2C3A5E.toInt(), 0xFF141B2E.toInt()))
            Icons.load(ctx, key, app.component, true) { res ->
                if (h.icon.tag == key) {
                    paint(h, res)
                    h.icon.alpha = 0f
                    h.icon.animate().alpha(1f).setDuration(180).start()
                }
            }
        } else {
            h.icon.scaleType = ImageView.ScaleType.FIT_XY
            h.icon.setImageDrawable(BadgeDrawable(item.badge ?: initial(item.label), item.c1, item.c2))
        }
    }

    private fun paint(h: VH, res: IconResult) {
        h.icon.scaleType = if (res.banner) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        h.icon.setImageDrawable(res.drawable)
    }

    private fun initial(label: String): String {
        val c = label.trim().firstOrNull() ?: '?'
        return c.uppercaseChar().toString()
    }
}
