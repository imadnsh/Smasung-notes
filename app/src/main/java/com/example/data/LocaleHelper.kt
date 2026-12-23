package com.example.data

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

object LocaleHelper {
    fun resolveLanguageCode(appLanguage: AppLanguage, context: Context): String = when (appLanguage) {
        AppLanguage.ARABIC -> "ar"
        AppLanguage.ENGLISH -> "en"
        AppLanguage.SYSTEM -> {
            val sysLang = context.resources.configuration.locales[0]?.language ?: "en"
            if (sysLang.startsWith("ar")) "ar" else "en"
        }
    }

    /**
     * Returns a ContextWrapper whose base remains [base] (preserving Activity ancestry
     * for ActivityResultRegistryOwner, OnBackPressedDispatcherOwner, and startActivity),
     * while serving localized Resources and Assets for the selected [appLanguage].
     */
    fun localizedContext(base: Context, appLanguage: AppLanguage): Context {
        if (appLanguage == AppLanguage.SYSTEM) return base
        val locale = when (appLanguage) {
            AppLanguage.ARABIC -> Locale.forLanguageTag("ar")
            AppLanguage.ENGLISH -> Locale.forLanguageTag("en")
            AppLanguage.SYSTEM -> return base
        }
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        val localizedConfigContext = base.createConfigurationContext(config)
        return object : ContextWrapper(base) {
            override fun getResources(): Resources = localizedConfigContext.resources
            override fun getAssets(): AssetManager = localizedConfigContext.assets
        }
    }
}
