package app.avo.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** Small local settings. The account's copy lives in profiles.settings and is synced when signed in. */
object Prefs {
    private lateinit var p: SharedPreferences
    val theme = MutableStateFlow("white")
    val effects = MutableStateFlow(true)
    val effectLevel = MutableStateFlow(1)
    val reduceMotion = MutableStateFlow(false)
    val haptics = MutableStateFlow(true)
    val textScale = MutableStateFlow(1f)

    fun init(c: Context) {
        p = c.getSharedPreferences("avo", Context.MODE_PRIVATE)
        theme.value = p.getString("theme", "white")!!
        effects.value = p.getBoolean("fx", true)
        effectLevel.value = p.getInt("fxLevel", 1)
        reduceMotion.value = p.getBoolean("reduce", false)
        haptics.value = p.getBoolean("haptics", true)
        textScale.value = p.getFloat("textScale", 1f)
    }

    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()
    var monthlyCapKrw: Int
        get() = p.getInt("cap", 50000)
        set(v) = p.edit().putInt("cap", v).apply()
    var confirmPaid: Boolean
        get() = p.getBoolean("confirmPaid", true)
        set(v) = p.edit().putBoolean("confirmPaid", v).apply()
    var defaultRounds: Int
        get() = p.getInt("rounds", 3)
        set(v) = p.edit().putInt("rounds", v).apply()
    var waitSeconds: Int
        get() = p.getInt("wait", 30)
        set(v) = p.edit().putInt("wait", v).apply()
    var astraBrain: String?
        get() = p.getString("astraBrain", null)
        set(v) = p.edit().putString("astraBrain", v).apply()
    var memoryOn: Boolean
        get() = p.getBoolean("memoryOn", true)
        set(v) = p.edit().putBoolean("memoryOn", v).apply()
    var recentSearches: List<String>
        get() = p.getString("rs", "")!!.split('\u0001').filter { it.isNotBlank() }
        set(v) = p.edit().putString("rs", v.take(8).joinToString("\u0001")).apply()

    /** Theme Studio: a base theme plus the user's own accent colour, corner size and effect. */
    var studioBase: String
        get() = p.getString("stBase", "graphite")!!
        set(v) = p.edit().putString("stBase", v).apply()
    var studioAccent: Long
        get() = p.getLong("stAccent", 0xFFDE8F57)
        set(v) = p.edit().putLong("stAccent", v).apply()
    var studioRadius: Int
        get() = p.getInt("stRadius", 16)
        set(v) = p.edit().putInt("stRadius", v).apply()
    var studioEffect: String
        get() = p.getString("stFx", "Stars")!!
        set(v) = p.edit().putString("stFx", v).apply()
    val studioRev = MutableStateFlow(0)
    fun bumpStudio() { studioRev.value++ }

    fun setTheme(id: String) { theme.value = id; p.edit().putString("theme", id).apply() }
    fun setEffects(v: Boolean) { effects.value = v; p.edit().putBoolean("fx", v).apply() }
    fun setEffectLevel(v: Int) { effectLevel.value = v; p.edit().putInt("fxLevel", v).apply() }
    fun setReduce(v: Boolean) { reduceMotion.value = v; p.edit().putBoolean("reduce", v).apply() }
    fun setHaptics(v: Boolean) { haptics.value = v; p.edit().putBoolean("haptics", v).apply() }
    fun setTextScale(v: Float) { textScale.value = v; p.edit().putFloat("textScale", v).apply() }
}
