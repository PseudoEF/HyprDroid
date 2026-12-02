package dev.hyprdroid.launcher

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.model.DesktopMode
import dev.hyprdroid.launcher.model.ShellPresentation
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprWallpaper
import dev.hyprdroid.launcher.ui.theme.WallpaperStyle
import dev.hyprdroid.launcher.workspaceengine.WorkspaceEngine
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * VF-7: idle cost of theme wallpapers on the visible home. Records process CPU time and PSS over a
 * fixed idle window per style into idle-cost.txt. Emulator numbers are indicative only; they are
 * compared against the still baseline, never against a phone, and nothing is asserted on them.
 */
@RunWith(AndroidJUnit4::class)
class ThemeIdleCostTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun recordIdleCostPerWallpaperStyle() {
        dismissBackgroundPixelLauncherAnr()
        val shell = ShellRepository(context)
        runBlocking {
            shell.setPresentation(ShellPresentation(desktopMode = DesktopMode.CLEAN, wallpaperMotion = true))
            WorkspaceEngineStore(context).apply { save("0", WorkspaceEngine(), open = false) }
        }
        val rows = mutableListOf("style\tcpu_ms_per_min\tpss_kib")
        val cases = listOf<WallpaperStyle?>(null) + WallpaperStyle.entries.filter { it != WallpaperStyle.NONE }
        try {
            for (style in cases) {
                runBlocking {
                    shell.setTheme(HyprPresets.MONOLITH.copy(wallpaper = HyprWallpaper(style ?: WallpaperStyle.SOLID)), useThemeWallpaper = style != null)
                }
                ActivityScenario.launch(MainActivity::class.java).use {
                    SystemClock.sleep(4_000) // first frames, catalogue and icon rendering settle
                    val cpuStart = Process.getElapsedCpuTime()
                    val wallStart = SystemClock.elapsedRealtime()
                    SystemClock.sleep(15_000)
                    val cpu = Process.getElapsedCpuTime() - cpuStart
                    val wall = SystemClock.elapsedRealtime() - wallStart
                    rows += "${style?.name ?: "SYSTEM_WALLPAPER"}\t${cpu * 60_000 / wall}\t${Debug.getPss()}"
                }
            }
        } finally {
            runBlocking { shell.setTheme(HyprPresets.MOCHA, useThemeWallpaper = false) }
            val text = rows.joinToString("\n")
            android.util.Log.i("HyprIdleCost", "\n$text")
            val automation = instrumentation.uiAutomation
            automation.executeShellCommand("mkdir -p /sdcard/Download/hyprdroid-shell").close()
            context.openFileOutput("idle-cost.txt", 0).use { it.write(text.toByteArray()) }
            automation.executeShellCommand("cp ${context.filesDir}/idle-cost.txt /sdcard/Download/hyprdroid-shell/idle-cost.txt").close()
        }
    }
}
