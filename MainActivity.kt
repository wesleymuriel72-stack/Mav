package com.maclauncher

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var desk: FrameLayout
    private lateinit var dock: DockView
    private lateinit var logo: TextView
    private lateinit var appName: TextView
    private lateinit var clock: TextView
    private lateinit var battery: TextView
    private lateinit var launchpad: FrameLayout
    private lateinit var lpGrid: GridView
    private lateinit var lpSearch: EditText

    private var apps: List<AppItem> = emptyList()
    private var lpList: List<AppItem> = emptyList()
    private val windows = mutableListOf<WindowView>()
    private val handler = Handler(Looper.getMainLooper())
    private var pickKind = 0
    private var pickTarget = ""

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            apps = Apps.load(this@MainActivity)
            Icons.clear()
            refreshDock()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            clock.text = SimpleDateFormat("EEE d MMM  HH:mm", Locale.getDefault()).format(Date())
            val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val sc = b?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            battery.text = if (lvl >= 0 && sc > 0) "🔋 ${lvl * 100 / sc}%" else ""
            handler.postDelayed(this, 20000)
        }
    }

    // ------------------------------------------------------------ helpers
    private fun fg(): Int = if (prefs.dark) Color.WHITE else 0xFF1C1C1E.toInt()
    private fun label(a: AppItem) = prefs.label(a.id, a.label)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun tv(t: String, sp: Float = 13f, color: Int = fg(), bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = sp
        v.setTextColor(color)
        if (bold) v.setTypeface(null, Typeface.BOLD)
        return v
    }

    private fun watcher(f: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) {
            f(s?.toString() ?: "")
        }
    }

    private fun item(t: String, f: () -> Unit): Pair<String, () -> Unit> = Pair(t, f)

    private fun choose(title: String, items: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(this).setTitle(title)
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .show()
    }

    private fun prompt(title: String, initial: String, numeric: Boolean = false, onOk: (String) -> Unit) {
        val et = EditText(this)
        et.setText(initial)
        if (numeric) et.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ -> onOk(et.text.toString()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ------------------------------------------------------------ ciclo de vida
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        prefs = Prefs(this)
        window.statusBarColor = 0x66000000

        root = FrameLayout(this)
        root.clipChildren = false
        setContentView(root)

        // área de trabalho (onde ficam as janelas)
        desk = FrameLayout(this)
        desk.clipChildren = false
        val barH = dp(28)
        root.addView(desk, FrameLayout.LayoutParams(-1, -1).apply { topMargin = barH })
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) {
                deskMenu()
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vy < -1200) {
                    showLaunchpad()
                    return true
                }
                return false
            }
        })
        desk.setOnTouchListener { _, e ->
            gd.onTouchEvent(e)
            true
        }

        buildMenuBar(barH)

        dock = DockView(this, prefs)
        root.addView(
            dock,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(6) }
        )

        buildLaunchpad()

        apps = Apps.load(this)
        refreshDock()

        val f = IntentFilter()
        f.addAction(Intent.ACTION_PACKAGE_ADDED)
        f.addAction(Intent.ACTION_PACKAGE_REMOVED)
        f.addAction(Intent.ACTION_PACKAGE_CHANGED)
        f.addDataScheme("package")
        registerReceiver(pkgReceiver, f)

        if (prefs.lockOn) syncLock()
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(pkgReceiver)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        hideLaunchpad() // botão Home
    }

    override fun onBackPressed() {
        if (launchpad.visibility == View.VISIBLE) hideLaunchpad()
        // launcher: Voltar não sai da tela inicial
    }

    // ------------------------------------------------------------ barra de menus
    private fun buildMenuBar(h: Int) {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(12), 0, dp(12), 0)
        bar.setBackgroundColor(if (prefs.dark) 0xAA000000.toInt() else 0xAAF2F2F2.toInt())

        fun add(v: View) {
            bar.addView(v, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(14) })
        }

        logo = tv("⌘", 17f, prefs.accent, true)
        logo.setOnClickListener { systemMenu() }
        appName = tv("Finder", 13f, bold = true)
        val m1 = tv("Arquivo")
        m1.setOnClickListener { fileMenu() }
        val m2 = tv("Janela")
        m2.setOnClickListener { windowMenu() }
        battery = tv("", 12f)
        clock = tv("", 12f)

        add(logo)
        add(appName)
        add(m1)
        add(m2)
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        add(battery)
        bar.addView(clock)

        root.addView(bar, FrameLayout.LayoutParams(-1, h, Gravity.TOP))
    }

    private fun systemMenu() = choose("⌘", listOf(
        item("Sobre este celular") {
            AlertDialog.Builder(this).setTitle("Sobre")
                .setMessage("${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE}")
                .setPositiveButton("OK", null).show()
        },
        item("Ajustes do Mac Launcher…") { openSettings() },
        item("Configurações do Android") { startActivity(Intent(Settings.ACTION_SETTINGS)) },
        item("Bloquear tela") { startActivity(Intent(this, LockActivity::class.java)) }
    ))

    private fun fileMenu() = choose("Arquivo", listOf(
        item("Novo Finder") { openFinder() },
        item("Nova nota") { openNotes() }
    ))

    private fun windowMenu() {
        if (windows.isEmpty()) {
            toast("Nenhuma janela aberta")
            return
        }
        val list = windows.map { w ->
            item(w.title) {
                w.bringToFront()
                appName.text = w.title
            }
        } + item("Fechar todas") { windows.toList().forEach { closeWindow(it) } }
        choose("Janelas", list)
    }

    private fun deskMenu() = choose("Mesa", listOf(
        item("Novo Finder") { openFinder() },
        item("Launchpad") { showLaunchpad() },
        item("Mudar plano de fundo") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Plano de fundo"))
        },
        item("Ajustes") { openSettings() }
    ))

    // ------------------------------------------------------------ dock e ícones
    private fun refreshDock() {
        dock.removeAllViews()
        val byId = (Apps.internal + apps).associateBy { it.id }
        val items = prefs.dock.mapNotNull { byId[it] }
        if (items.isEmpty()) return
        val screenW = resources.displayMetrics.widthPixels
        val maxPx = (screenW - dp(48)) / items.size - dp(12)
        val px = minOf(dp(prefs.dockSize), maxPx)
        for (a in items) dock.addView(iconView(a, px, false))
    }

    private fun iconView(a: AppItem, px: Int, showLabel: Boolean): View {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER_HORIZONTAL
        v.setPadding(dp(4), dp(2), dp(4), dp(2))
        val img = ImageView(this)
        img.setImageBitmap(Icons.get(this, a, prefs.corner, px))
        v.addView(img, LinearLayout.LayoutParams(px, px))
        if (showLabel) {
            val t = tv(label(a), 11f, Color.WHITE)
            t.maxLines = 1
            t.ellipsize = TextUtils.TruncateAt.END
            t.gravity = Gravity.CENTER
            t.setShadowLayer(3f, 0f, 1f, Color.BLACK)
            v.addView(t, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        v.setOnClickListener { launch(a) }
        v.setOnLongClickListener {
            appMenu(a)
            true
        }
        return v
    }

    private fun launch(a: AppItem) {
        when (a.id) {
            "mac:finder" -> openFinder()
            "mac:launchpad" -> showLaunchpad()
            "mac:notas" -> openNotes()
            "mac:ajustes" -> openSettings()
            else -> {
                hideLaunchpad()
                try {
                    val i = Intent(Intent.ACTION_MAIN)
                        .setClassName(a.id, a.cls)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (Build.VERSION.SDK_INT >= 24 && prefs.freeform) {
                        val dm = resources.displayMetrics
                        val o = ActivityOptions.makeBasic().setLaunchBounds(
                            Rect(dm.widthPixels / 12, dp(70), dm.widthPixels * 11 / 12, dm.heightPixels * 3 / 4)
                        )
                        startActivity(i, o.toBundle())
                    } else {
                        startActivity(i)
                    }
                } catch (e: Exception) {
                    toast("Não consegui abrir ${label(a)}")
                }
            }
        }
    }

    private fun appMenu(a: AppItem) {
        val real = !a.id.startsWith("mac:")
        val list = mutableListOf<Pair<String, () -> Unit>>()
        list.add(item(if (prefs.dock.contains(a.id)) "Remover do Dock" else "Manter no Dock") { toggleDock(a.id) })
        list.add(item("Renomear") {
            prompt("Nome do app", label(a)) {
                prefs.setLabel(a.id, it)
                refreshDock()
            }
        })
        list.add(item("Trocar ícone…") { pickImage(1, a.id) })
        list.add(item("Restaurar ícone") {
            Icons.customFile(this, a.id).delete()
            Icons.clear()
            refreshDock()
        })
        if (real) {
            list.add(item("Ocultar do Launchpad") {
                prefs.hidden = prefs.hidden + a.id
                toast("Oculto. Para mostrar: Ajustes > Apps ocultos")
            })
            list.add(item("Informações do app") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.id}")))
            })
            list.add(item("Desinstalar") {
                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.id}")))
            })
        }
        choose(label(a), list)
    }

    private fun toggleDock(id: String) {
        val d = prefs.dock.toMutableList()
        if (d.contains(id)) d.remove(id) else d.add(id)
        prefs.dock = d
        refreshDock()
    }

    private fun refreshAll() {
        Icons.clear()
        refreshDock()
    }

    // ------------------------------------------------------------ escolher imagem
    private fun pickImage(kind: Int, target: String) {
        pickKind = kind
        pickTarget = target
        startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 77)
    }

    private fun decodeScaled(uri: Uri, max: Int): Bitmap? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (o.outWidth / s > max * 2 || o.outHeight / s > max * 2) s *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = s
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != 77 || res != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            if (pickKind == 1) {
                val b = decodeScaled(uri, 256) ?: return
                val side = minOf(b.width, b.height)
                val sq = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
                val out = Bitmap.createScaledBitmap(sq, 256, 256, true)
                FileOutputStream(Icons.customFile(this, pickTarget)).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Icons.clear()
                refreshDock()
            } else {
                val b = decodeScaled(uri, 1280) ?: return
                FileOutputStream(java.io.File(filesDir, "lockbg.jpg")).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                toast("Imagem da tela de bloqueio salva")
            }
        } catch (e: Exception) {
            toast("Não consegui usar essa imagem")
        }
    }

    // ------------------------------------------------------------ Launchpad
    private fun buildLaunchpad() {
        launchpad = FrameLayout(this)
        launchpad.visibility = View.GONE
        launchpad.isClickable = true
        launchpad.setBackgroundColor(0xE6000000.toInt())

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(40), dp(16), dp(16))

        lpSearch = EditText(this)
        lpSearch.hint = "Buscar"
        lpSearch.setHintTextColor(0x99FFFFFF.toInt())
        lpSearch.setTextColor(Color.WHITE)
        lpSearch.isSingleLine = true
        lpSearch.gravity = Gravity.CENTER
        lpSearch.textSize = 15f
        val sbg = GradientDrawable()
        sbg.setColor(0x33FFFFFF)
        sbg.cornerRadius = dp(10).toFloat()
        lpSearch.background = sbg
        lpSearch.addTextChangedListener(watcher { filterLp(it) })
        col.addView(lpSearch, LinearLayout.LayoutParams(dp(240), -2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(20)
        })

        lpGrid = GridView(this)
        lpGrid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        lpGrid.verticalSpacing = dp(14)
        lpGrid.selector = ColorDrawable(0)
        lpGrid.adapter = object : BaseAdapter() {
            override fun getCount() = lpList.size
            override fun getItem(p: Int): Any = lpList[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, g: ViewGroup?): View =
                iconView(lpList[p], dp(prefs.iconSize), true)
        }
        col.addView(lpGrid, LinearLayout.LayoutParams(-1, 0, 1f))

        launchpad.addView(col, FrameLayout.LayoutParams(-1, -1))
        launchpad.setOnClickListener { hideLaunchpad() }
        root.addView(launchpad, FrameLayout.LayoutParams(-1, -1))
    }

    private fun filterLp(q: String) {
        lpList = apps.filter { !prefs.hidden.contains(it.id) && label(it).contains(q.trim(), true) }
        (lpGrid.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun showLaunchpad() {
        lpSearch.setText("")
        filterLp("")
        lpGrid.numColumns = maxOf(3, resources.displayMetrics.widthPixels / dp(prefs.iconSize + 30))
        launchpad.alpha = 0f
        launchpad.visibility = View.VISIBLE
        launchpad.animate().alpha(1f).setDuration(180).start()
    }

    private fun hideLaunchpad() {
        if (launchpad.visibility != View.VISIBLE) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(lpSearch.windowToken, 0)
        launchpad.animate().alpha(0f).setDuration(150)
            .withEndAction { launchpad.visibility = View.GONE }.start()
    }

    // ------------------------------------------------------------ janelas
    private fun openWindow(title: String, content: View, wDp: Int, hDp: Int) {
        val maxW = resources.displayMetrics.widthPixels - dp(16)
        val win = WindowView(this, title, content, prefs) { closeWindow(it) }
        win.onFocus = { appName.text = title }
        val n = windows.size
        val lp = FrameLayout.LayoutParams(minOf(dp(wDp), maxW), dp(hDp))
        lp.leftMargin = dp(8 + (n * 20) % 80)
        lp.topMargin = dp(8 + (n * 20) % 80)
        desk.addView(win, lp)
        windows.add(win)
        appName.text = title
    }

    private fun closeWindow(w: WindowView) {
        desk.removeView(w)
        windows.remove(w)
        appName.text = windows.lastOrNull()?.title ?: "Finder"
    }

    private fun appRow(a: AppItem): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(8), dp(6), dp(8), dp(6))
        val img = ImageView(this)
        img.setImageBitmap(Icons.get(this, a, prefs.corner, dp(36)))
        r.addView(img, LinearLayout.LayoutParams(dp(36), dp(36)))
        val t = tv(label(a), 14f)
        t.setPadding(dp(10), 0, 0, 0)
        r.addView(t)
        r.setOnClickListener { launch(a) }
        r.setOnLongClickListener {
            appMenu(a)
            true
        }
        return r
    }

    private fun openFinder() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val et = EditText(this)
        et.hint = "Buscar apps"
        et.setTextColor(fg())
        et.setHintTextColor(0x88888888.toInt())
        et.isSingleLine = true
        et.textSize = 14f
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.addView(list)

        fun fill(q: String) {
            list.removeAllViews()
            apps.filter { !prefs.hidden.contains(it.id) && label(it).contains(q.trim(), true) }
                .forEach { list.addView(appRow(it)) }
        }
        et.addTextChangedListener(watcher { fill(it) })
        fill("")

        box.addView(et, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(8), 0, dp(8), 0) })
        box.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        openWindow("Finder", box, 300, 380)
    }

    private fun openNotes() {
        val et = EditText(this)
        et.setText(prefs.notes)
        et.hint = "Escreva sua nota…"
        et.setHintTextColor(0x66888888)
        et.setTextColor(fg())
        et.setBackgroundColor(Color.TRANSPARENT)
        et.gravity = Gravity.TOP
        et.setPadding(dp(12), dp(8), dp(12), dp(8))
        et.addTextChangedListener(watcher { prefs.notes = it })
        openWindow("Notas", et, 280, 300)
    }

    // ------------------------------------------------------------ Ajustes
    private fun openSettings() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(4), dp(14), dp(14))
        val sv = ScrollView(this)
        sv.addView(col)

        fun head(t: String) {
            val h = tv(t, 14f, prefs.accent, true)
            h.setPadding(0, dp(14), 0, dp(4))
            col.addView(h)
        }

        fun slider(name: String, min: Int, max: Int, cur: Int, onChange: (Int) -> Unit) {
            val t = tv("$name: $cur", 13f)
            val sb = SeekBar(this)
            sb.max = max - min
            sb.progress = cur - min
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    t.text = "$name: ${p + min}"
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {
                    onChange(sb.progress + min)
                }
            })
            col.addView(t)
            col.addView(sb, LinearLayout.LayoutParams(-1, -2))
        }

        fun toggle(name: String, cur: Boolean, onChange: (Boolean) -> Unit) {
            val sw = Switch(this)
            sw.text = name
            sw.setTextColor(fg())
            sw.isChecked = cur
            sw.setOnCheckedChangeListener { _, c -> onChange(c) }
            col.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }

        fun button(name: String, onClick: () -> Unit) {
            val b = Button(this)
            b.text = name
            b.isAllCaps = false
            b.setOnClickListener { onClick() }
            col.addView(b, LinearLayout.LayoutParams(-1, -2))
        }

        head("Aparência")
        toggle("Tema escuro (reinicia a tela)", prefs.dark) {
            prefs.dark = it
            recreate()
        }
        val tc = tv("Cor de destaque", 13f)
        col.addView(tc)
        val colors = LinearLayout(this)
        colors.orientation = LinearLayout.HORIZONTAL
        for (c in listOf("#0A84FF", "#30D158", "#FF9F0A", "#FF453A", "#BF5AF2", "#64D2FF")) {
            val dot = View(this)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(Color.parseColor(c))
            dot.background = g
            dot.setOnClickListener {
                prefs.accent = Color.parseColor(c)
                logo.setTextColor(prefs.accent)
            }
            colors.addView(dot, LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                rightMargin = dp(10)
                topMargin = dp(6)
            })
        }
        col.addView(colors)
        slider("Tamanho dos ícones", 36, 80, prefs.iconSize) { prefs.iconSize = it }
        slider("Arredondamento dos ícones", 0, 50, prefs.corner) {
            prefs.corner = it
            refreshAll()
        }
        slider("Tamanho do Dock", 32, 64, prefs.dockSize) {
            prefs.dockSize = it
            refreshDock()
        }
        slider("Ampliação do Dock (%)", 0, 120, prefs.magnify) { prefs.magnify = it }

        head("Apps")
        button("Escolher itens do Dock") { editDock() }
        button("Apps ocultos") { editHidden() }
        button("Plano de fundo") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Plano de fundo"))
        }
        toggle("Abrir apps em janelas (Android 7+, experimental)", prefs.freeform) { prefs.freeform = it }
        val tip = tv("Dica: segure o dedo em qualquer ícone para renomear, trocar o ícone, ocultar ou desinstalar.", 12f, 0xFF888888.toInt())
        col.addView(tip)

        head("Tela de bloqueio")
        toggle("Usar tela de bloqueio personalizada", prefs.lockOn) {
            prefs.lockOn = it
            syncLock()
            if (it && Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
            }
        }
        toggle("Relógio 24 horas", prefs.lock24) { prefs.lock24 = it }
        slider("Tamanho do relógio", 48, 120, prefs.lockSize) { prefs.lockSize = it }
        button("Mensagem na tela de bloqueio") {
            prompt("Mensagem", prefs.lockMsg) { prefs.lockMsg = it }
        }
        button("Imagem de fundo…") { pickImage(2, "") }
        button("Remover imagem de fundo") { java.io.File(filesDir, "lockbg.jpg").delete() }
        button("Definir PIN (vazio = sem PIN)") {
            prompt("PIN de 4 a 8 números", "", true) {
                if (it.isEmpty()) {
                    prefs.lockPin = ""
                    toast("PIN removido")
                } else if (it.length in 4..8) {
                    prefs.lockPin = sha(it)
                    toast("PIN definido")
                } else {
                    toast("Use de 4 a 8 números")
                }
            }
        }
        button("Pré-visualizar") {
            startActivity(Intent(this, LockActivity::class.java).putExtra("preview", true))
        }
        val tip2 = tv("Para ela aparecer, deixe o bloqueio do Android em \"Nenhum\" ou \"Deslizar\". Ela é visual e não substitui o bloqueio de segurança do sistema.", 12f, 0xFF888888.toInt())
        col.addView(tip2)

        head("Geral")
        button("Restaurar tudo ao padrão") {
            AlertDialog.Builder(this).setTitle("Restaurar tudo?")
                .setMessage("Apaga nomes, ícones, Dock e ajustes personalizados.")
                .setPositiveButton("Restaurar") { _, _ ->
                    prefs.reset()
                    filesDir.listFiles()?.forEach { f -> f.delete() }
                    Icons.clear()
                    recreate()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        openWindow("Ajustes", sv, 320, 460)
    }

    private fun editDock() {
        val all = Apps.internal + apps
        val names = all.map { label(it) }.toTypedArray()
        val checked = BooleanArray(all.size) { prefs.dock.contains(all[it].id) }
        AlertDialog.Builder(this).setTitle("Itens do Dock")
            .setMultiChoiceItems(names, checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("OK") { _, _ ->
                val sel = all.filterIndexed { i, _ -> checked[i] }.map { it.id }
                prefs.dock = prefs.dock.filter { it in sel } + sel.filter { it !in prefs.dock }
                refreshDock()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun editHidden() {
        val names = apps.map { label(it) }.toTypedArray()
        val checked = BooleanArray(apps.size) { prefs.hidden.contains(apps[it].id) }
        AlertDialog.Builder(this).setTitle("Marque os apps a ocultar")
            .setMultiChoiceItems(names, checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("OK") { _, _ ->
                prefs.hidden = apps.filterIndexed { i, _ -> checked[i] }.map { it.id }.toSet()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun syncLock() {
        val i = Intent(this, LockService::class.java)
        if (prefs.lockOn) {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        } else {
            stopService(i)
        }
    }
}
