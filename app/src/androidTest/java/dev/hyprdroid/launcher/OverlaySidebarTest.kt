package dev.hyprdroid.launcher

import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import dev.hyprdroid.launcher.data.*
import dev.hyprdroid.launcher.model.*
import dev.hyprdroid.launcher.overlay.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlaySidebarTest {
    @Test fun sharedQuickTilesRenderOverAnotherAppAndSettingsDismissThePanel() {
        dismissBackgroundPixelLauncherAnr()
        val repository = ShellRepository(context)
        val original = runBlocking { repository.settings.first() }
        assertTrue("Use an isolated emulator without user widgets", original.panels.left.widgets.isEmpty() && original.panels.right.widgets.isEmpty())
        permission("allow")
        runBlocking {
            repository.setPanel(PanelSide.LEFT, original.panels.left.copy(scope = PanelScope.EVERYWHERE, activation = PanelActivation.TAP_SWIPE, modules = listOf("QS_WIFI"), widgets = emptyList()))
            repository.setPanel(PanelSide.RIGHT, original.panels.right.copy(scope = PanelScope.EVERYWHERE, activation = PanelActivation.TAP_SWIPE, modules = listOf("QS_VOLUME"), widgets = emptyList()))
            repository.setOverlay(OverlaySettings(enabled = true))
        }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { assertTrue(OverlaySession.start(it)) }
            waitFor { OverlaySession.running.value }
            context.startActivity(Intent().setClassName(context.packageName + ".test", OverlayTestHostActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val right = device.wait(Until.findObject(By.desc("Открыть глобальную Sidebar")), 8_000)
            assertNotNull(right); right!!.click()
            assertTrue(device.wait(Until.hasObject(By.text("Громкость")), 8_000))
            captureShellScreen("v08-quick-settings-overlay")
            device.pressBack()
            val left = device.wait(Until.findObject(By.desc("Открыть глобальную левую панель")), 8_000)
            assertNotNull(left); left!!.click()
            val wifi = device.wait(Until.findObject(By.text("Wi-Fi")), 8_000)
            assertNotNull(wifi); wifi!!.click()
            assertTrue("Public Settings Panel must open", device.wait(Until.hasObject(By.pkg("com.android.settings")), 8_000))
            assertTrue("Tile must dismiss its overlay when system settings open", device.wait(Until.gone(By.desc("Закрыть левую панель")), 5_000))
        } finally {
            context.stopService(Intent(context, OverlaySidebarService::class.java))
            runBlocking {
                repository.setOverlay(original.overlay)
                repository.setPanel(PanelSide.LEFT, original.panels.left)
                repository.setPanel(PanelSide.RIGHT, original.panels.right)
            }
            scenario.close(); permission("default")
        }
    }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val device get() = UiDevice.getInstance(instrumentation)
    private fun permission(mode: String) {
        instrumentation.uiAutomation.executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { reader -> reader.readText() }
        }
    }
    private fun waitFor(condition: () -> Boolean) {
        val deadline = android.os.SystemClock.uptimeMillis() + 8_000
        while (!condition() && android.os.SystemClock.uptimeMillis() < deadline) android.os.SystemClock.sleep(50)
        assertTrue(condition())
    }
    @Test fun permissionGatesServiceAndRightZoneOpensOverAnotherAppWithBackAndStop() {
        dismissBackgroundPixelLauncherAnr()
        val repository = ShellRepository(context)
        // Some Google apps (Calendar) open an account onboarding owned by another package on first launch;
        // prefer simple system apps so the foreground check measures HyprDroid's launch, not that flow.
        val candidates = LauncherCatalog(RussianLocaleListener.appLocaleContext(context)).load().filter { it.componentId.substringBefore('/') !in setOf(context.packageName, "com.android.settings") }
        val stable = listOf("com.google.android.deskclock", "com.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.google.android.dialer")
        val app = stable.firstNotNullOfOrNull { pkg -> candidates.firstOrNull { it.componentId.startsWith("$pkg/") } } ?: candidates.first()
        val launchItem = WorkspaceItem.AppShortcut(app.componentId)
        val alreadyPinned = runBlocking { repository.settings.first().sidebar.any { it.id == launchItem.id } }
        runBlocking { repository.setSidebarItem(launchItem, true) }
        runBlocking { repository.setOverlay(OverlaySettings()) }
        runBlocking {
            repository.setPanel(PanelSide.LEFT, PanelsSettings().left)
            repository.setPanel(PanelSide.RIGHT, PanelSettings(scope = PanelScope.EVERYWHERE, activation = PanelActivation.TAP_SWIPE))
        }
        permission("deny")
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { assertFalse(OverlaySession.start(it)) }
            assertFalse(OverlaySession.running.value)
            permission("allow")
            assertTrue(Settings.canDrawOverlays(context))
            runBlocking { repository.setOverlay(OverlaySettings(enabled = true)) }
            scenario.onActivity { assertTrue(OverlaySession.start(it)) }
            waitFor { OverlaySession.running.value }
            assertFalse(device.hasObject(By.desc("Открыть глобальную Sidebar")))
            val before = runBlocking { repository.settings.first().sidebar }
            context.startActivity(Intent().setClassName(context.packageName + ".test", OverlayTestHostActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(By.pkg(context.packageName + ".test")), 8_000))
            val edge = device.wait(Until.findObject(By.desc("Открыть глобальную Sidebar")), 8_000)
            assertNotNull("The bounded overlay zone must appear over another app", edge)
            val y = edge!!.visibleBounds.centerY()
            val distance = (90 * context.resources.displayMetrics.density).toInt()
            device.swipe(device.displayWidth - 2, y, device.displayWidth - distance, y, 25)
            assertTrue("Native right-edge swipe should open overlay on the test emulator", device.wait(Until.hasObject(By.text("Quick Launch")), 5_000))
            captureShellScreen("v062-overlay-test-host")
            device.pressBack()
            assertTrue(device.wait(Until.hasObject(By.desc("Открыть глобальную Sidebar")), 5_000))
            // Tap is an accessible fallback when an OEM prioritizes system Back over exclusion.
            device.findObject(By.desc("Открыть глобальную Sidebar")).click()
            assertTrue(device.wait(Until.hasObject(By.desc("Закрыть Sidebar")), 5_000))
            device.findObject(By.desc("Закрыть Sidebar")).click()
            assertTrue(device.wait(Until.hasObject(By.desc("Открыть глобальную Sidebar")), 5_000))
            assertEquals(before, runBlocking { repository.settings.first().sidebar })
            device.findObject(By.desc("Открыть глобальную Sidebar")).click()
            // The overlay process may still label apps in the language it started with; accept the label in
            // the app's current locale or in Russian, which the suite sets before any test.
            val ru = context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply {
                setLocales(android.os.LocaleList.forLanguageTags("ru-RU"))
            })
            val labels = (listOf(app.label) + LauncherCatalog(ru).load().filter { it.componentId == app.componentId }.map { it.label }).distinct()
            val tile = device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile(labels.joinToString("|") { java.util.regex.Pattern.quote(it) }))), 8_000)
            assertNotNull("The existing launcher catalogue must provide an icon and label; expected one of $labels, visible: ${device.findObjects(By.textContains("")).map { it.text }.filter { !it.isNullOrBlank() }}", tile)
            tile!!.click()
            waitFor { device.currentPackageName == app.componentId.substringBefore('/') }
            context.startActivity(Intent().setClassName(context.packageName + ".test", OverlayTestHostActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(By.desc("Открыть глобальную Sidebar")), 8_000))
            device.findObject(By.desc("Открыть глобальную Sidebar")).click()
            val stop = device.wait(Until.findObject(By.text("Отключить overlay")), 5_000)
            assertNotNull(stop)
            stop!!.click()
            waitFor { !OverlaySession.running.value }
            assertFalse(runBlocking { repository.settings.first().overlay.enabled })
            // A disabled session can be started again only from an explicitly visible launcher.
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor { device.currentPackageName == context.packageName }
            runBlocking { repository.setOverlay(OverlaySettings(enabled = true)) }
            scenario.onActivity { assertTrue(OverlaySession.start(it)) }
            waitFor { OverlaySession.running.value }
            context.startActivity(Intent().setClassName(context.packageName + ".test", OverlayTestHostActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(By.desc("Открыть глобальную Sidebar")), 8_000))
            permission("deny")
            waitFor { !OverlaySession.running.value }
            assertFalse(device.hasObject(By.desc("Открыть глобальную Sidebar")))
        } finally {
            runBlocking { repository.setOverlay(OverlaySettings()) }
            if (!alreadyPinned) runBlocking { repository.removeSidebarItem(launchItem.id) }
            scenario.onActivity { OverlaySession.stop(it) }
            scenario.close()
            permission("default")
        }
    }
}
