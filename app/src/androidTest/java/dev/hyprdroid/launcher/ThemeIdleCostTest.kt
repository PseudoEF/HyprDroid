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
        // (style, fps): fps 0 means a static theme wallpaper (the default); null style is the system wallpaper.
        val cases = listOf<Pair<WallpaperStyle?, Int>>(null to 0, WallpaperStyle.RAIN to 0, WallpaperStyle.RAIN to 12, WallpaperStyle.RAIN to 30,
            WallpaperStyle.GLOW to 12, WallpaperStyle.GRID to 12, WallpaperStyle.STARS to 12)
        try {
            for ((style, fps) in cases) {
                runBlocking {
                    val wallpaper = HyprWallpaper(style ?: WallpaperStyle.SOLID, animated = fps > 0, fps = fps.coerceAtLeast(1))
                    shell.setTheme(HyprPresets.MONOLITH.copy(wallpaper = wallpaper), useThemeWallpaper = style != null)
                }
                ActivityScenario.launch(MainActivity::class.java).use {
                    SystemClock.sleep(4_000) // first frames, catalogue and icon rendering settle
                    val cpuStart = Process.getElapsedCpuTime()
                    val wallStart = SystemClock.elapsedRealtime()
                    SystemClock.sleep(15_000)
                    val cpu = Process.getElapsedCpuTime() - cpuStart
                    val wall = SystemClock.elapsedRealtime() - wallStart
                    rows += "${style?.name ?: "SYSTEM_WALLPAPER"}${if (fps > 0) "@${fps}fps" else " static"}\t${cpu * 60_000 / wall}\t${Debug.getPss()}"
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
