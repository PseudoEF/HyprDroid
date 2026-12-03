package dev.hyprdroid.launcher.ui

import android.content.Context
import androidx.annotation.StringRes

/**
 * Localized UI text. Android resources choose the language (system or per-app on Android 13+);
 * English is the default, Russian lives in values-ru. Entry points call [init] once; the
 * application context follows per-app locale changes, which also recreate visible activities.
 */
object HyprStrings {
    @Volatile private var app: Context? = null
    fun init(context: Context) { if (app == null) app = context.applicationContext }
    internal fun get(@StringRes id: Int, args: Array<out Any>): String {
        val context = checkNotNull(app) { "HyprStrings.init was not called" }
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
}

/** Shorthand for a localized string, usable in composables, view models and services alike. */
fun tr(@StringRes id: Int, vararg args: Any): String = HyprStrings.get(id, args)
