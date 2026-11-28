package com.maclauncher

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Janela flutuante: arrasta pela barra de título, redimensiona pelo canto ◢. */
class WindowView(
    ctx: Context,
    var title: String,
    private val content: View,
    prefs: Prefs,
    private val onClose: (WindowView) -> Unit
) : LinearLayout(ctx) {

    var onFocus: (() -> Unit)? = null

    private val footer: LinearLayout
    private var shaded = false
    private var maxed = false
    private var shadeH = 0
    private var savedBox = intArrayOf(0, 0, 0, 0)
    private var savedTrans = floatArrayOf(0f, 0f)

    private fun px(v: Int) = context.dp(v)

    init {
        orientation = VERTICAL
        isClickable = true
        elevation = px(16).toFloat()
        val dark = prefs.dark
        background = GradientDrawable().apply {
            setColor(if (dark) 0xF2262628.toInt() else 0xF2F6F6F6.toInt())
            cornerRadius = px(12).toFloat()
        }
        clipToOutline = true

        // ---- barra de título ----
        val bar = LinearLayout(context)
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(px(10), 0, px(10), 0)

        fun dot(color: Int, f: () -> Unit) {
            val v = View(context)
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            v.setOnClickListener { f() }
            bar.addView(v, LinearLayout.LayoutParams(px(16), px(16)).apply { rightMargin = px(10) })
        }
        dot(0xFFFF5F57.toInt()) { onClose(this) }   // fechar
        dot(0xFFFEBC2E.toInt()) { shade() }          // enrolar
        dot(0xFF28C840.toInt()) { maximize() }       // maximizar

        val t = TextView(context)
        t.text = title
        t.textSize = 13f
        t.gravity = Gravity.CENTER
        t.setSingleLine()
        t.setTextColor(if (dark) 0xFFDDDDDD.toInt() else 0xFF333333.toInt())
        bar.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(View(context), LinearLayout.LayoutParams(px(46), 1))

        var dx = 0f
        var dy = 0f
        bar.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dx = x - e.rawX
                    dy = y - e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    x = e.rawX + dx
                    y = maxOf(0f, e.rawY + dy)
                }
            }
            true
        }

        // ---- rodapé com alça de redimensionar ----
        footer = LinearLayout(context)
        footer.gravity = Gravity.END
        val h = TextView(context)
        h.text = "◢"
        h.textSize = 16f
        h.setTextColor(0x88888888.toInt())
        h.setPadding(px(18), 0, px(6), 0)
        footer.addView(h)

        var rx = 0f
        var ry = 0f
        var w0 = 0
        var h0 = 0
        h.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    rx = e.rawX
                    ry = e.rawY
                    w0 = width
                    h0 = height
                }
                MotionEvent.ACTION_MOVE -> {
                    val lp = layoutParams
                    lp.width = maxOf(px(200), w0 + (e.rawX - rx).toInt())
                    lp.height = maxOf(px(140), h0 + (e.rawY - ry).toInt())
                    layoutParams = lp
                }
            }
            true
        }

        addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(34)))
        addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(footer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(22)))
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            bringToFront()
            onFocus?.invoke()
        }
        return false
    }

    private fun shade() {
        val lp = layoutParams
        shaded = !shaded
        if (shaded) {
            shadeH = height
            content.visibility = View.GONE
            footer.visibility = View.GONE
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        } else {
            content.visibility = View.VISIBLE
            footer.visibility = View.VISIBLE
            lp.height = shadeH
        }
        layoutParams = lp
    }

    private fun maximize() {
        if (shaded) return
        val lp = layoutParams as FrameLayout.LayoutParams
        if (!maxed) {
            savedBox = intArrayOf(width, height, lp.leftMargin, lp.topMargin)
            savedTrans = floatArrayOf(translationX, translationY)
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            lp.leftMargin = 0
            lp.topMargin = 0
            translationX = 0f
            translationY = 0f
        } else {
            lp.width = savedBox[0]
            lp.height = savedBox[1]
            lp.leftMargin = savedBox[2]
            lp.topMargin = savedBox[3]
            translationX = savedTrans[0]
            translationY = savedTrans[1]
        }
        maxed = !maxed
        layoutParams = lp
    }
}
