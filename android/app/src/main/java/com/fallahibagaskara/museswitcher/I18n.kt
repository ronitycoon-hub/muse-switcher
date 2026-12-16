package com.fallahibagaskara.museswitcher

import android.content.Context
import java.util.Locale

/**
 * Three-language UI strings (desktop tri()): English, Bahasa
 * Indonesia, Simplified Chinese, English fallback. The preference is
 * "auto" (follow the system locale) or a fixed language code.
 */
object Lang {
    const val EN = "en-US"
    const val ID = "id-ID"
    const val ZH = "zh-CN"

    var code: String = EN
        private set

    fun init(context: Context) {
        val pref = context.getSharedPreferences("muse-switcher", Context.MODE_PRIVATE)
            .getString("language", "auto") ?: "auto"
        code = resolve(pref)
    }

    fun set(context: Context, pref: String) {
        context.getSharedPreferences("muse-switcher", Context.MODE_PRIVATE)
            .edit().putString("language", pref).apply()
        code = resolve(pref)
    }

    fun pref(context: Context): String =
        context.getSharedPreferences("muse-switcher", Context.MODE_PRIVATE)
            .getString("language", "auto") ?: "auto"

    fun resolve(pref: String): String = when (pref) {
        EN, ID, ZH -> pref
        else -> {
            val language = Locale.getDefault().language.lowercase(Locale.ROOT)
            when {
                language.startsWith("zh") -> ZH
                language == "id" || language == "in" -> ID
                else -> EN
            }
        }
    }

    fun t(en: String, id: String, zh: String): String = when (code) {
        ID -> id.ifEmpty { en }
        ZH -> zh.ifEmpty { en }
        else -> en
    }
}

/** Short form used across the UI: L("Send", "Kirim", "发送"). */
fun L(en: String, id: String, zh: String): String = Lang.t(en, id, zh)
