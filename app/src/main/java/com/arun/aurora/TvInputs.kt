package com.arun.aurora

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.widget.Toast

// HDMI / AV / Live TV inputs of the TV, shown as tiles on the Home tab
object TvInputs {
    fun items(ctx: Context): List<Item> {
        val out = ArrayList<Item>()
        try {
            val tim = ctx.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return out
            var hdmi = 0
            var tuner = false
            for (info in tim.tvInputList) {
                if (info.parentId != null) continue
                val label = (info.loadCustomLabel(ctx) ?: info.loadLabel(ctx))?.toString()?.trim().orEmpty()
                when (info.type) {
                    TvInputInfo.TYPE_HDMI -> {
                        hdmi++
                        val n = label.filter { it.isDigit() }.ifEmpty { hdmi.toString() }
                        out.add(Item("in:" + info.id, label.ifEmpty { "HDMI $n" }, badge = "H$n",
                            c1 = 0xFF3F7BFF.toInt(), c2 = 0xFF14307A.toInt()))
                    }
                    TvInputInfo.TYPE_COMPOSITE, TvInputInfo.TYPE_COMPONENT, TvInputInfo.TYPE_SVIDEO,
                    TvInputInfo.TYPE_SCART, TvInputInfo.TYPE_VGA, TvInputInfo.TYPE_DVI ->
                        out.add(Item("in:" + info.id, label.ifEmpty { "AV" }, badge = "AV",
                            c1 = 0xFFFF9800.toInt(), c2 = 0xFF8A4B00.toInt()))
                    TvInputInfo.TYPE_TUNER -> if (!tuner) {
                        tuner = true
                        out.add(Item("in:" + info.id, "Live TV", badge = "TV",
                            c1 = 0xFFE91E63.toInt(), c2 = 0xFF6A0F2C.toInt()))
                    }
                    else -> {}
                }
            }
        } catch (_: Exception) {}
        return out
    }

    fun launch(ctx: Context, inputId: String) {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK
        try {
            val tim = ctx.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager
            val info = tim.getTvInputInfo(inputId)
            if (info != null && info.isPassthroughInput) {
                val uri = TvContract.buildChannelUriForPassthroughInput(inputId)
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(flags))
                } catch (e: ActivityNotFoundException) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.mediatek.wwtv.tvcenter").addFlags(flags))
                }
            } else {
                try {
                    ctx.startActivity(Intent().setComponent(ComponentName("com.mediatek.wwtv.tvcenter",
                        "com.mediatek.wwtv.tvcenter.nav.TurnkeyUiMainActivity")).addFlags(flags))
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI).addFlags(flags))
                }
            }
        } catch (e: Exception) {
            Toast.makeText(ctx, "Cannot open this input", Toast.LENGTH_LONG).show()
        }
    }
}
