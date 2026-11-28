package com.maclauncher

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import java.io.File
import java.security.MessageDigest

fun sha(pin: String): String =
    MessageDigest.getInstance("SHA-256").digest(("mac$pin").toByteArray())
        .joinToString("") { "%02x".format(it) }

/** Fica ouvindo "tela apagou" e abre a nossa tela de bloqueio por cima. */
class LockService : Service() {

    private val rec = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                try {
                    c.startActivity(
                        Intent(c, LockActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                } catch (e: Exception) {
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(rec, IntentFilter(Intent.ACTION_SCREEN_OFF))
        val chId = "lock"
        val b: Notification.Builder
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(chId, "Tela de bloqueio", NotificationManager.IMPORTANCE_MIN)
            )
            b = Notification.Builder(this, chId)
        } else {
            b = Notification.Builder(this)
        }
        b.setContentTitle("Tela de bloqueio ativa")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        startForeground(1, b.build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            unregisterReceiver(rec)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }
}

class LockActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var hint: TextView
    private lateinit var pad: LinearLayout
    private lateinit var dots: TextView
    private var entered = ""
    private var y0 = 0f

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        prefs = Prefs(this)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        )

        val root = FrameLayout(this)

        // ---- fundo ----
        val bgFile = File(filesDir, "lockbg.jpg")
        val bmp = if (bgFile.exists()) BitmapFactory.decodeFile(bgFile.path) else null
        if (bmp != null) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setImageBitmap(bmp)
            root.addView(iv, FrameLayout.LayoutParams(-1, -1))
            val dim = View(this)
            dim.setBackgroundColor(0x33000000)
            root.addView(dim, FrameLayout.LayoutParams(-1, -1))
        } else {
            root.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF1B2A49.toInt(), 0xFF6A3E8E.toInt(), 0xFFE0707A.toInt())
            )
        }

        // ---- data, hora e mensagem ----
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(24), dp(90), dp(24), dp(24))

        val date = TextClock(this)
        date.format12Hour = "EEEE, d 'de' MMMM"
        date.format24Hour = "EEEE, d 'de' MMMM"
        date.textSize = 20f
        date.setTextColor(Color.WHITE)

        val f = if (prefs.lock24) "HH:mm" else "h:mm"
        val time = TextClock(this)
        time.format12Hour = f
        time.format24Hour = f
        time.textSize = prefs.lockSize.toFloat()
        time.setTextColor(Color.WHITE)
        time.typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)

        val msg = TextView(this)
        msg.text = prefs.lockMsg
        msg.textSize = 16f
        msg.gravity = Gravity.CENTER
        msg.setTextColor(Color.WHITE)

        col.addView(date)
        col.addView(time)
        col.addView(msg)
        root.addView(col, FrameLayout.LayoutParams(-1, -2))

        // ---- dica e teclado de PIN ----
        hint = TextView(this)
        hint.text = "Deslize para cima para desbloquear"
        hint.textSize = 14f
        hint.setTextColor(0xCCFFFFFF.toInt())
        root.addView(
            hint,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(40) }
        )

        pad = LinearLayout(this)
        pad.orientation = LinearLayout.VERTICAL
        pad.gravity = Gravity.CENTER_HORIZONTAL
        pad.visibility = View.GONE
        dots = TextView(this)
        dots.textSize = 28f
        dots.setTextColor(Color.WHITE)
        dots.minHeight = dp(44)
        dots.gravity = Gravity.CENTER
        pad.addView(dots)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✕")
        for (r in 0 until 4) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (c in 0 until 3) {
                val k = keys[r * 3 + c]
                val t = TextView(this)
                t.text = k
                t.textSize = 24f
                t.gravity = Gravity.CENTER
                t.setTextColor(Color.WHITE)
                t.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0x33FFFFFF)
                }
                t.setOnClickListener { press(k) }
                row.addView(t, LinearLayout.LayoutParams(dp(64), dp(64)).apply { setMargins(dp(8), dp(6), dp(8), dp(6)) })
            }
            pad.addView(row)
        }
        root.addView(
            pad,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(24) }
        )

        // ---- deslizar para cima ----
        root.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> y0 = e.rawY
                MotionEvent.ACTION_UP -> if (y0 - e.rawY > dp(120)) unlock()
            }
            true
        }

        setContentView(root)
    }

    private fun unlock() {
        if (prefs.lockPin.isEmpty()) {
            finish()
        } else {
            pad.visibility = View.VISIBLE
            hint.visibility = View.GONE
        }
    }

    private fun press(k: String) {
        when (k) {
            "✕" -> {
                resetPad()
                return
            }
            "⌫" -> entered = entered.dropLast(1)
            else -> {
                entered += k
                if (sha(entered) == prefs.lockPin) {
                    finish()
                    return
                }
                if (entered.length >= 8) entered = ""
            }
        }
        dots.text = "●".repeat(entered.length)
    }

    private fun resetPad() {
        entered = ""
        dots.text = ""
        pad.visibility = View.GONE
        hint.visibility = View.VISIBLE
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) setIntent(intent)
        resetPad()
    }

    override fun onBackPressed() {
        // só sai com Voltar quando é pré-visualização
        if (intent.getBooleanExtra("preview", false)) finish()
    }
}
