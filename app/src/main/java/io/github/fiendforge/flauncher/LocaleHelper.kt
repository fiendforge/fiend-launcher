package io.github.fiendforge.flauncher

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

// Language setting: "system" (default), "ja", or "en".
object LocaleHelper {
    fun wrap(base: Context): Context {
        val lang = base.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getString("language", "system") ?: "system"
        if (lang == "system") return base
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale(lang))
        return base.createConfigurationContext(config)
    }
}
