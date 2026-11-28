package com.maclauncher

import android.content.Context
import android.graphics.Color

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("maclauncher", Context.MODE_PRIVATE)

    private fun i(k: String, d: Int) = p.getInt(k, d)
    private fun b(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun s(k: String, d: String) = p.getString(k, d) ?: d
    private fun put(k: String, v: Int) = p.edit().putInt(k, v).apply()
    private fun put(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    // ---- aparência ----
    var iconSize: Int
        get() = i("iconSize", 56)
        set(v) = put("iconSize", v)

    var corner: Int // arredondamento do ícone em % (0..50)
        get() = i("corner", 22)
        set(v) = put("corner", v)

    var dockSize: Int
        get() = i("dockSize", 48)
        set(v) = put("dockSize", v)

    var magnify: Int // ampliação do dock em %
        get() = i("magnify", 60)
        set(v) = put("magnify", v)

    var accent: Int
        get() = i("accent", Color.parseColor("#0A84FF"))
        set(v) = put("accent", v)

    var dark: Boolean
        get() = b("dark", true)
        set(v) = put("dark", v)

    var freeform: Boolean // abrir apps em "janelas" (Android 7+, experimental)
        get() = b("freeform", false)
        set(v) = put("freeform", v)

    var notes: String
        get() = s("notes", "")
        set(v) = put("notes", v)

    // ---- dock / apps ----
    var dock: List<String>
        get() = s("dock", "mac:finder\nmac:launchpad\nmac:notas\nmac:ajustes").split("\n").filter { it.isNotBlank() }
        set(v) = put("dock", v.joinToString("\n"))

    var hidden: Set<String>
        get() = p.getStringSet("hidden", emptySet())?.toSet() ?: emptySet()
        set(v) {
            p.edit().putStringSet("hidden", v).apply()
        }

    fun label(id: String, def: String): String = p.getString("label_$id", null) ?: def

    fun setLabel(id: String, v: String) {
        val e = p.edit()
        if (v.isBlank()) e.remove("label_$id") else e.putString("label_$id", v.trim())
        e.apply()
    }

    // ---- tela de bloqueio ----
    var lockOn: Boolean
        get() = b("lockOn", false)
        set(v) = put("lockOn", v)

    var lockMsg: String
        get() = s("lockMsg", "Olá 👋")
        set(v) = put("lockMsg", v)

    var lock24: Boolean
        get() = b("lock24", true)
        set(v) = put("lock24", v)

    var lockSize: Int
        get() = i("lockSize", 80)
        set(v) = put("lockSize", v)

    var lockPin: String // hash do PIN ("" = sem PIN)
        get() = s("lockPin", "")
        set(v) = put("lockPin", v)

    fun reset() {
        p.edit().clear().apply()
    }
}
