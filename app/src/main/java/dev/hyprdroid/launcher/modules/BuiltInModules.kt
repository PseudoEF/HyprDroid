package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.BuildConfig
import dev.hyprdroid.launcher.packages.helloTileAllowed
import dev.hyprdroid.launcher.packages.officialV2Packages
import dev.hyprdroid.launcher.packages.v2FixtureIds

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
                when {
                    BuildConfig.V2_OFFICIAL_LUA -> officialV2Packages.map { ExternalV2TileModule(it.id, it.title) }
                    BuildConfig.V2_FIXTURE_LUA -> officialV2Packages.filter { it.id in v2FixtureIds }.map { ExternalV2TileModule(it.id, it.title) }
                    else -> emptyList()
                },
        )
    }
}
