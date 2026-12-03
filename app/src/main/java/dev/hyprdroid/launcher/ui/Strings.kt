package dev.hyprdroid.launcher.ui

import android.content.Context
import android.content.res.Configuration
import android.app.Application
import androidx.annotation.StringRes

/**
 * Localized UI text (English default, Russian in values-ru), resolved outside Compose too (view models, services, model titles).
 *
 * The Application context does not reliably follow a per-app language change (Android 13+
 * "App language"), so strings come from a context configured with the locales of the last
 * activity or service that called [init]; activities are recreated on a locale change.
 */
object HyprStrings {
    @Volatile private var app: Context? = null
    @Volatile private var localized: Context? = null
    @Volatile private var localeTags: String? = null

    fun init(context: Context) {
        val application = app ?: context.applicationContext.also { app = it }
        if (context is Application) return
        val locales = context.resources.configuration.locales
        val tags = locales.toLanguageTags()
        if (tags == localeTags) return
        localized = application.createConfigurationContext(Configuration(application.resources.configuration).apply { setLocales(locales) })
        localeTags = tags
    }

    internal fun get(@StringRes id: Int, args: Array<out Any>): String {
        val context = localized ?: checkNotNull(app) { "HyprStrings.init was not called" }
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
}

fun tr(@StringRes id: Int, vararg args: Any): String = HyprStrings.get(id, args)
