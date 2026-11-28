package com.maclauncher

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.max

/** Dock translúcido; os ícones crescem perto do dedo (efeito de ampliação do Mac). */
class DockView(ctx: Context, private val prefs: Prefs) : LinearLayout(ctx) {

    init {
        orientation = HORIZONTAL
        gravity = Gravity.BOTTOM
        clipChildren = false
        clipToPadding = false
        background = GradientDrawable().apply {
            setColor(0x55FFFFFF)
            setStroke(context.dp(1), 0x44FFFFFF)
            cornerRadius = context.dp(18).toFloat()
        }
        setPadding(context.dp(8), context.dp(6), context.dp(8), context.dp(6))
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> magnify(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> reset()
        }
        return false
    }

    private fun magnify(x: Float) {
        val maxScale = 1f + prefs.magnify / 100f
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val cx = c.left + c.width / 2f
            val d = abs(x - cx) / max(1, c.width)
            val s = 1f + (maxScale - 1f) * max(0f, 1f - d / 2.2f)
            c.pivotX = c.width / 2f
            c.pivotY = c.height.toFloat()
            c.scaleX = s
            c.scaleY = s
        }
    }

    private fun reset() {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }
    }
}
