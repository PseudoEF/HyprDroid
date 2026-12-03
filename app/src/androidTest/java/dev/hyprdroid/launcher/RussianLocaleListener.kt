package dev.hyprdroid.launcher

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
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
        fun useAppLocale(tag: String) {
            if (Build.VERSION.SDK_INT < 33) return
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        }
    }
}
