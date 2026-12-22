package app.avo.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** Small local settings. The account's copy lives in profiles.settings and is synced when signed in. */
object Prefs {
    private lateinit var p: SharedPreferences
    val theme = MutableStateFlow("graphite")
    val effects = MutableStateFlow(true)
    val effectLevel = MutableStateFlow(1)
    val reduceMotion = MutableStateFlow(false)
    val haptics = MutableStateFlow(true)
    val textScale = MutableStateFlow(1f)

    fun init(c: Context) {
        p = c.getSharedPreferences("avo", Context.MODE_PRIVATE)
        // first launch opens in white; someone already past onboarding who never picked a theme keeps graphite
        if (!p.contains("theme")) p.edit().putString("theme", if (onboarded) "graphite" else "white").apply()
        theme.value = p.getString("theme", "graphite")!!
        effects.value = p.getBoolean("fx", true)
        effectLevel.value = p.getInt("fxLevel", 1)
        reduceMotion.value = p.getBoolean("reduce", false)
        haptics.value = p.getBoolean("haptics", true)
        textScale.value = p.getFloat("textScale", 1f)
        loadInbox()
    }

    var askedNotif: Boolean
        get() = p.getBoolean("askedNotif", false)
        set(v) = p.edit().putBoolean("askedNotif", v).apply()
    /** Tool permissions: "allow", "ask" (confirm every time) or "off". */
    fun tool(name: String): String = p.getString("tool_$name", when (name) { "search" -> "allow"; "image" -> "ask"; else -> "allow" })!!
    fun setTool(name: String, v: String) { p.edit().putString("tool_$name", v).apply(); toolRev.value++ }
    val toolRev = MutableStateFlow(0)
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

    /** What follows the account to another phone. Keys and the session never leave the phone. */
    fun snapshot(): Map<String, Any?> = mapOf(
        "theme" to theme.value, "fx" to effects.value, "fxLevel" to effectLevel.value, "reduce" to reduceMotion.value,
        "haptics" to haptics.value, "textScale" to textScale.value, "rounds" to defaultRounds, "wait" to waitSeconds,
        "cap" to monthlyCapKrw, "confirmPaid" to confirmPaid, "memoryOn" to memoryOn,
        "tools" to listOf("search", "image", "files", "run").associateWith { tool(it) },
        "stBase" to studioBase, "stAccent" to studioAccent, "stRadius" to studioRadius, "stFx" to studioEffect,
    )
    fun restore(o: kotlinx.serialization.json.JsonObject) {
        o.str("theme")?.let { setTheme(it) }
        o.bool("fx")?.let { setEffects(it) }; o.int("fxLevel")?.let { setEffectLevel(it) }
        o.bool("reduce")?.let { setReduce(it) }; o.bool("haptics")?.let { setHaptics(it) }
        (o["textScale"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toFloatOrNull()?.let { setTextScale(it) }
        o.int("rounds")?.let { defaultRounds = it }; o.int("wait")?.let { waitSeconds = it }
        o.int("cap")?.let { monthlyCapKrw = it }; o.bool("confirmPaid")?.let { confirmPaid = it }; o.bool("memoryOn")?.let { memoryOn = it }
        (o["tools"] as? kotlinx.serialization.json.JsonObject)?.forEach { (k, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { p.edit().putString("tool_$k", it).apply() } }; toolRev.value++
        o.str("stBase")?.let { studioBase = it }; (o["stAccent"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull()?.let { studioAccent = it }
        o.int("stRadius")?.let { studioRadius = it }; o.str("stFx")?.let { studioEffect = it }
        bumpStudio()
    }

    /** In-app inbox: debate finished, stopped, or waiting for a choice. Kept on the phone, newest first. */
    data class Noti(val at: Long, val title: String, val text: String, val conv: String?, val kind: String)
    val inbox = MutableStateFlow<List<Noti>>(emptyList())
    val unread = MutableStateFlow(0)
    private fun loadInbox() {
        inbox.value = p.getString("inbox", "")!!.split('\u0002').filter { it.isNotBlank() }.mapNotNull { l ->
            val f = l.split('\u0001'); if (f.size < 5) null else Noti(f[0].toLong(), f[1], f[2], f[3].ifBlank { null }, f[4])
        }
        unread.value = p.getInt("unread", 0)
    }
    fun pushNoti(n: Noti) {
        inbox.value = (listOf(n) + inbox.value).take(50)
        unread.value++
        p.edit().putString("inbox", inbox.value.joinToString("\u0002") { listOf(it.at, it.title, it.text, it.conv ?: "", it.kind).joinToString("\u0001") })
            .putInt("unread", unread.value).apply()
    }
    fun readAll() { unread.value = 0; p.edit().putInt("unread", 0).apply() }
    fun clearInbox() { inbox.value = emptyList(); unread.value = 0; p.edit().remove("inbox").putInt("unread", 0).apply() }

    fun setTheme(id: String) { theme.value = id; p.edit().putString("theme", id).apply() }
    fun setEffects(v: Boolean) { effects.value = v; p.edit().putBoolean("fx", v).apply() }
    fun setEffectLevel(v: Int) { effectLevel.value = v; p.edit().putInt("fxLevel", v).apply() }
    fun setReduce(v: Boolean) { reduceMotion.value = v; p.edit().putBoolean("reduce", v).apply() }
    fun setHaptics(v: Boolean) { haptics.value = v; p.edit().putBoolean("haptics", v).apply() }
    fun setTextScale(v: Float) { textScale.value = v; p.edit().putFloat("textScale", v).apply() }
}
