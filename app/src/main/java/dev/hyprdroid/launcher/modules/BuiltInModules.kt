package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.BuildConfig
import dev.hyprdroid.launcher.packages.helloTileAllowed

/**
 * The fixed set of internal modules shipped with HyprDroid; no dynamic code loading.
 * Public builds are a clean base (Apps, Commands); everything else installs as signed Lua
 * packages from the GitHub catalog. Kotlin extras remain in developer/experimental builds.
 */
internal object BuiltInModules {
    val registry: ModuleRegistry by lazy {
        ModuleRegistry(
            (listOf(AppLauncherModule, CommandPanelModule) +
                if (BuildConfig.BUILTIN_EXTRAS) listOf(ClockModule, SystemMonitorModule, DroidFetchModule, DroidFetchTileModule) else emptyList<TileModule>()
            ) + listOfNotNull(ExternalHelloTileModule.takeIf { helloTileAllowed }) +
                if (BuildConfig.V2_FIXTURE_LUA || BuildConfig.V2_OFFICIAL_LUA) listOf(
                    ExternalV2TileModule("clock-tile", "Clock Tile"),
                    ExternalV2TileModule("battery-tile", "Battery Tile"),
                ) else emptyList(),
        )
    }
}
