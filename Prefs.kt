package com.autoappswitcher

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("ass", Context.MODE_PRIVATE)

    var apps: List<String>
        get() = (sp.getString("apps", "") ?: "").split(",").filter { it.isNotBlank() }
        set(v) { sp.edit().putString("apps", v.joinToString(",")).apply() }

    var round1: Int
        get() = sp.getInt("r1", 15)
        set(v) { sp.edit().putInt("r1", v).apply() }

    var overlay: Boolean
        get() = sp.getBoolean("overlay", true)
        set(v) { sp.edit().putBoolean("overlay", v).apply() }

    var round2: Int
        get() = sp.getInt("r2", 10)
        set(v) { sp.edit().putInt("r2", v).apply() }
}

fun Context.appLabel(pkg: String): String = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    pkg
}
