package dev.hyprdroid.launcher

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.runner.Description
import org.junit.runner.notification.RunListener

/**
 * Existing UI tests locate Russian text, while CI emulators run in English. Before any test this
 * sets HyprDroid's own per-app language (Android 13+) to Russian; LocalizationTest switches it
 * explicitly when it checks English.
 */
class RussianLocaleListener : RunListener() {
    override fun testRunStarted(description: Description?) = useAppLocale("ru-RU")

    companion object {
        /**
         * Android applies per-app locales asynchronously; wait until this process's resources use
         * [tag] so the next activity does not start in the previous language.
         */
        /** [context] with the app's per-app locales, e.g. to read other apps' labels as HyprDroid shows them. */
        fun appLocaleContext(context: android.content.Context): android.content.Context {
            if (Build.VERSION.SDK_INT < 33) return context
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.isEmpty) return context
            return context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply { setLocales(locales) })
        }

        fun useAppLocale(tag: String) {
            if (Build.VERSION.SDK_INT < 33) return
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
            val language = tag.substringBefore('-')
            val deadline = SystemClock.uptimeMillis() + 10_000
            fun applied() = context.applicationContext.resources.configuration.locales[0].language == language
            while (!applied() && SystemClock.uptimeMillis() < deadline) {
                instrumentation.waitForIdleSync()
                SystemClock.sleep(100)
            }
            check(applied()) { "App locale $tag was not applied within 10 s" }
        }
    }
}
