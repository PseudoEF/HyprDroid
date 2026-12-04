package dev.hyprdroid.launcher.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.app.LocaleManager
import androidx.annotation.StringRes
import java.util.ServiceLoader

/**
 * Localized UI text (English default, Russian in values-ru), resolved outside Compose too (view models, services, model titles).
 *
 * The Application context does not reliably follow a per-app language change (Android 13+
 * "App language") and services may keep a stale configuration, so [init] asks LocaleManager
 * (the source of truth on Android 13+) and falls back to the caller's configuration.
 */
object HyprStrings {
    @Volatile private var app: Context? = null
    @Volatile private var localized: Context? = null
    @Volatile private var localeTags: String? = null

    fun init(context: Context) {
        val application = app ?: context.applicationContext.also { app = it }
        val locales = currentLocales(context)
        val tags = locales.toLanguageTags()
        if (tags == localeTags) return
        localized = application.createConfigurationContext(Configuration(application.resources.configuration).apply { setLocales(locales) })
        localeTags = tags
    }

    private fun currentLocales(context: Context): LocaleList {
        // Isolated processes may not reach system services; fall back to the configuration.
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            val manager = context.getSystemService(LocaleManager::class.java)
            val app = manager?.applicationLocales
            if (app != null && !app.isEmpty) return app
            if (Build.VERSION.SDK_INT >= 34) manager?.systemLocales?.takeUnless { it.isEmpty }?.let { return it }
        }
        return context.resources.configuration.locales
    }

    /** JVM unit tests have no Android resources; they register a [StringResolver] service instead. */
    /** Primary language of the interface HyprDroid currently shows (`en`, `ru`). */
    fun language(): String = (localized ?: app)?.resources?.configuration?.locales?.get(0)?.language ?: "en"

    private val fallback: StringResolver? by lazy { ServiceLoader.load(StringResolver::class.java).firstOrNull() }

    internal fun get(@StringRes id: Int, args: Array<out Any?>): String {
        val context = localized ?: app
            ?: return checkNotNull(fallback) { "HyprStrings.init was not called" }.get(id, args)
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
}

/** Resolves string resources where no Android [Context] exists (JVM unit tests). */
interface StringResolver {
    fun get(@StringRes id: Int, args: Array<out Any?>): String
}

fun tr(@StringRes id: Int, vararg args: Any?): String = HyprStrings.get(id, args)
