package dev.hyprdroid.launcher

import android.content.ComponentName
import android.content.Intent
import dev.hyprdroid.launcher.widgets.PanelWidgetHost

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.hyprdroid.launcher.data.*
import dev.hyprdroid.launcher.model.*
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit fixture for the isolated CI emulator; never resets data in production code. */
@RunWith(AndroidJUnit4::class)
class UpgradePersistenceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun verifyInPlaceUpgrade(): Unit = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val phase = arguments.getString("phase")
        assumeTrue("Run explicitly with seed/verify/digest on an isolated emulator", phase == "seed" || phase == "verify" || phase == "digest")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (phase == "digest") {
            // Distributed APKs are not debuggable, so the update check hashes DataStore here instead
            // of with adb run-as. Only reads files; never opens DataStore.
            val lines = listOf("workspaces", "shell").map { name ->
                val file = File(context.filesDir, "datastore/$name.preferences_pb")
                val digest = java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
                "$digest  files/datastore/${file.name}"
            }
            InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply { putString("datastore", lines.joinToString(";")) })
            return@runBlocking
        }
        val identity = readBuildIdentity(context)
        assertEquals(arguments.getString("expectedCode")!!.toLong(), identity.versionCode)
        assertEquals(arguments.getString("expectedName"), identity.versionName)
        assertEquals(arguments.getString("expectedCommit"), identity.commit)
        assertEquals(arguments.getString("expectedCertificate"), identity.certificateSha256)
        assertTrue(identity.distribution)
        val repository = WorkspaceRepository(context)
        val shell = ShellRepository(context)
        val baseline = File(context.filesDir, "upgrade-fixture.json")
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val appearance = WorkspaceAppearance(false, 60, GridDensity.RELAXED, 20)
        val wallpaperFile = File(context.filesDir, "upgrade-static-wallpaper.png")
        val wallpaper = android.net.Uri.fromFile(wallpaperFile).toString()
        if (phase == "seed") {
            // The runner is fresh. Refuse to seed over any existing test/user data.
            assertFalse(baseline.exists())
            assertTrue(repository.settings.first().workspaces.all { it.items.isEmpty() })
            assertTrue(shell.settings.first().sidebar.isEmpty())
            val apps = LauncherCatalog(context).load().take(3).map { it.componentId }
            assertEquals(3, apps.size)
            apps.forEach { repository.setPinned(0, it, true) }
            repository.placeBefore(0, "app:${apps[2]}", "app:${apps[0]}")
            repository.setPinned(2, apps[1], true)
            repository.setPinned(2, apps[0], true)
            repository.setAppearance(0, appearance)
            repository.selectWorkspace(2)
            shell.setFavorite(apps[0], true)
            shell.setFavorite(apps[2], true)
            shell.placeFavoriteBefore(apps[2], apps[0])
            shell.setSidebarItem(WorkspaceItem.AppShortcut(apps[1]), true)
            shell.setSidebarItem(WorkspaceItem.AppShortcut(apps[0]), true)
            shell.reorderSidebar("app:${apps[0]}", -1)
            shell.setSidebarItem(WorkspaceItem.AppShortcut(apps[1], "upgrade-shortcut-fixture"), true)
            shell.setPresentation(ShellPresentation(DesktopMode.CLEAN, DockVisibility.AUTO, SidebarModule.entries.toSet()))
            shell.setOverlay(OverlaySettings(true, 67, 144, 24))
            shell.reorderPanelModule(PanelSide.RIGHT, "QUICK_LAUNCH", -1)
            shell.setQuickSettings(QuickSettingsConfig(listOf("QS_VOLUME", "QS_WIFI", "QS_BRIGHTNESS")))
            shell.setTopbar { TopbarSettings(TopbarMode.ALWAYS, appRules = mapOf("example.legacy" to AppBarRule.SHOW)) }
            // Seed also runs against the pinned old APK: avoid generated copy signatures
            // when the current PanelSettings adds optional fields.
            val panelDocument = JSONObject(PanelsCodec.encode(shell.settings.first().panels))
            panelDocument.getJSONObject("right").getJSONArray("modules").put("QS_TORCH")
            panelDocument.getJSONObject("right").put("activation", PanelActivation.TAP_SWIPE.name).put("swipeThresholdDp", 72)
            shell.setPanel(PanelSide.RIGHT, PanelsCodec.decode(panelDocument.toString()).right)
            val image = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
            image.eraseColor(android.graphics.Color.rgb(30, 70, 100))
            wallpaperFile.outputStream().use { assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            image.recycle()
            shell.setWallpaper(wallpaper)
            context.startActivity(Intent().setClassName(context.packageName + ".test", OverlayTestHostActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val host = PanelWidgetHost.get(context)
            val widgetId = host.host.allocateAppWidgetId()
            val provider = ComponentName(context.packageName + ".test", FixtureWidgetProvider::class.java.name)
            assertTrue(host.manager.bindAppWidgetIdIfAllowed(widgetId, provider))
            shell.savePendingWidget(PendingPanelWidget(PanelSide.LEFT, PanelWidget(widgetId, provider.flattenToString(), "Upgrade widget", 85, 180), WidgetBindingStage.COMMIT))
            shell.commitPendingWidget(widgetId)
            baseline.writeText(JSONObject().put("apps", JSONArray(apps)).put("uid", context.applicationInfo.uid)
                .put("firstInstallTime", packageInfo.firstInstallTime).put("code", identity.versionCode)
                .put("widgetId", widgetId).put("certificate", identity.certificateSha256).toString())
        } else {
            val original = JSONObject(baseline.readText())
            val apps = original.getJSONArray("apps").let { array -> List(array.length()) { array.getString(it) } }
            assertEquals(original.getInt("uid"), context.applicationInfo.uid)
            assertEquals(original.getLong("firstInstallTime"), packageInfo.firstInstallTime)
            assertEquals(original.getString("certificate"), identity.certificateSha256)
            assertTrue(identity.versionCode > original.getLong("code"))
            assertEquals(TopbarMode.ALWAYS, shell.topbar.first().mode) // retained, never used to create windows
            assertEquals(AppBarRule.SHOW, shell.topbar.first().appRules["example.legacy"])
            val saved = repository.settings.first()
            assertEquals(2, saved.selectedWorkspace)
            assertEquals(listOf(apps[2], apps[0], apps[1]).map { "app:$it" }, saved.workspaces[0].items.map { it.id })
            assertTrue(saved.workspaces[1].items.isEmpty())
            assertEquals(listOf(apps[1], apps[0]).map { "app:$it" }, saved.workspaces[2].items.map { it.id })
            assertEquals(appearance, saved.workspaces[0].appearance)
            assertEquals(setOf(apps[0], apps[2]), shell.settings.first().favorites)
            assertEquals(listOf(apps[2], apps[0]), shell.settings.first().dockComponents)
            val shortcut = WorkspaceItem.AppShortcut(apps[1], "upgrade-shortcut-fixture")
            assertEquals(listOf(WorkspaceItem.AppShortcut(apps[0]), WorkspaceItem.AppShortcut(apps[1]), shortcut), shell.settings.first().sidebar)
            assertEquals(wallpaper, shell.settings.first().wallpaperUri)
            assertTrue(wallpaperFile.isFile)
            dev.hyprdroid.launcher.ui.decodeWallpaper(context, android.net.Uri.parse(wallpaper), 64).recycle()
            assertEquals(DesktopMode.CLEAN, shell.settings.first().presentation.desktopMode)
            assertEquals(DockVisibility.AUTO, shell.settings.first().presentation.dockVisibility)
            assertEquals(SidebarModule.entries.toSet(), shell.settings.first().presentation.sidebarModules)
            assertEquals(OverlaySettings(true, 67, 144, 24), shell.settings.first().overlay)
            assertTrue("Android overlay permission must survive install -r", android.provider.Settings.canDrawOverlays(context))
            assertEquals(PanelScope.EVERYWHERE, shell.settings.first().panels.right.scope)
            assertEquals(PanelActivation.TAP_SWIPE, shell.settings.first().panels.right.activation)
            assertEquals(72, shell.settings.first().panels.right.swipeThresholdDp)
            assertEquals(144, shell.settings.first().panels.right.heightDp)
            assertEquals(67, shell.settings.first().panels.right.positionPercent)
            assertEquals(24, shell.settings.first().panels.right.insetDp)
            assertEquals(PanelScope.HOME, shell.settings.first().panels.left.scope)
            val widgetId = original.getInt("widgetId")
            assertEquals(listOf("CLOCK", "DATE", "BATTERY", "ANDROID_WIDGET:$widgetId"), shell.settings.first().panels.left.modules)
            assertEquals(listOf("QUICK_LAUNCH", "SYSTEM_STATUS", "QS_TORCH"), shell.settings.first().panels.right.modules)
            assertEquals(listOf("QS_VOLUME", "QS_WIFI", "QS_BRIGHTNESS"), shell.quickSettings.first().topbar)
            assertEquals(listOf(widgetId), shell.settings.first().panels.left.widgets.map { it.appWidgetId })
            assertEquals(80, shell.settings.first().panels.left.widthPercent)
            assertNotNull(PanelWidgetHost.get(context).info(widgetId))
            assertNull(shell.settings.first().pendingWidget)
            dismissBackgroundPixelLauncherAnr()
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Меню оболочки").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Меню оболочки").performClick()
                compose.onNodeWithText("О приложении", substring = false).performScrollTo().performClick()
                compose.onNodeWithTag("about-version-name").assertTextEquals(identity.versionName)
                compose.onNodeWithTag("about-version-code").assertTextEquals(identity.versionCode.toString())
                compose.onNodeWithTag("about-commit").assertTextEquals(identity.commit)
                compose.waitForIdle()
                captureShellScreen("v052-about")
                compose.onNodeWithTag("about-certificate").performScrollTo().assertTextEquals(identity.certificateSha256)
                UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
                compose.onNodeWithTag("about-screen").assertDoesNotExist()
                compose.onNodeWithContentDescription("Меню оболочки").performClick()
                compose.onNodeWithText("Левая панель", substring = false).performScrollTo().performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("left-panel").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("sidebar-items").performScrollToIndex(3)
                assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).wait(
                    androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text("Fixture #$widgetId · 0")), 10_000))
                captureShellScreen("v071-widget-upgrade")
                val old = shell.settings.first().panels.left
                shell.setPanel(PanelSide.LEFT, old.copy(widthPercent = 90), old)
                assertEquals(widgetId, shell.settings.first().panels.left.widgets.single().appWidgetId)
                assertEquals(90, shell.settings.first().panels.left.widthPercent)
            } finally { scenario.close() }
        }
    }
}
