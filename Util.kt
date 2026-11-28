package com.maclauncher

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.Drawable
import java.io.File

data class AppItem(
    val id: String,          // pacote (apps reais) ou "mac:xxx" (itens internos)
    val cls: String,
    val label: String,
    val icon: Drawable?,
    val glyph: String = "",
    val color: Int = Color.GRAY
)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

object Apps {
    val internal = listOf(
        AppItem("mac:finder", "", "Finder", null, "🗂", Color.parseColor("#1E90FF")),
        AppItem("mac:launchpad", "", "Launchpad", null, "🚀", Color.parseColor("#8E8E93")),
        AppItem("mac:notas", "", "Notas", null, "📝", Color.parseColor("#E5A800")),
        AppItem("mac:ajustes", "", "Ajustes", null, "⚙️", Color.parseColor("#636366"))
    )

    fun load(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(q, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map {
                AppItem(
                    it.activityInfo.packageName,
                    it.activityInfo.name,
                    it.loadLabel(pm).toString(),
                    it.loadIcon(pm)
                )
            }
            .distinctBy { it.id }
            .sortedBy { it.label.lowercase() }
    }
}

object Icons {
    private val cache = HashMap<String, Bitmap>()

    fun clear() {
        cache.clear()
    }

    fun get(ctx: Context, a: AppItem, corner: Int, px: Int): Bitmap =
        cache.getOrPut("${a.id}|$px|$corner") { draw(ctx, a, corner, px) }

    private fun toBitmap(d: Drawable, px: Int): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        d.setBounds(0, 0, px, px)
        d.draw(c)
        return b
    }

    fun customFile(ctx: Context, id: String) = File(ctx.filesDir, "icon_" + id.replace(':', '_') + ".png")

    private fun draw(ctx: Context, a: AppItem, corner: Int, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = px * corner / 100f
        val rect = RectF(0f, 0f, px.toFloat(), px.toFloat())

        val f = customFile(ctx, a.id)
        val custom: Bitmap? = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
        val src: Bitmap? = custom ?: a.icon?.let { toBitmap(it, px) }

        if (src != null) {
            c.drawRoundRect(rect, r, r, p)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            c.drawBitmap(src, null, Rect(0, 0, px, px), p)
        } else {
            p.color = a.color
            c.drawRoundRect(rect, r, r, p)
            p.color = Color.WHITE
            p.textSize = px * 0.55f
            p.textAlign = Paint.Align.CENTER
            val fm = p.fontMetrics
            c.drawText(a.glyph, px / 2f, px / 2f - (fm.ascent + fm.descent) / 2f, p)
        }
        return out
    }
}
