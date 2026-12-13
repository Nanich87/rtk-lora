package org.rtklora.app

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import java.util.Locale

/**
 * App language (Bulgarian or English), chosen in the app and kept in the preferences.
 * Without a choice the phone's language is used: Bulgarian on a Bulgarian phone, English otherwise.
 */
object Lang {
    private const val PREFS = "rtklora"
    private const val KEY = "lang"
    val SUPPORTED = listOf("bg", "en")

    fun current(ctx: Context): String {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (saved != null && saved in SUPPORTED) {
            return saved
        }
        val system = Locale.getDefault().language
        return if (system == "bg") {
            "bg"
        } else {
            "en"
        }
    }

    fun set(ctx: Context, lang: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY, lang)
        }
    }

    /** Context whose resources use the chosen language; for attachBaseContext. */
    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(current(base))
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
