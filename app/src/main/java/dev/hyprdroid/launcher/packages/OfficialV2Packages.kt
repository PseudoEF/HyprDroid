package dev.hyprdroid.launcher.packages

/**
 * Official Plugin API v2 packages admitted by this APK. Each entry pins the exact reproducible
 * archive digest, version and permissions from PseudoEF/HyprDroid-Packages; a catalog entry that
 * differs in any of them is refused even with a valid publisher signature. Adding a module therefore
 * needs an APK update, which keeps the trusted set reviewable.
 */
internal data class OfficialV2Package(
    val id: String,
    val title: String,
    val sha256: String,
    val permissions: Set<String>,
    val version: String = "1.0.0",
)

private val TIME_STATE = setOf("ui.tile", "system.time", "state.local")

internal val officialV2Packages = listOf(
    OfficialV2Package("clock-tile", "Clock Tile", "b79f614321d29e1fc1f9f4590aba68db4c5d237edf8ea0264c8f1f23b2839962", TIME_STATE),
    OfficialV2Package("battery-tile", "Battery Tile", "2b611ffa2ce602cf46a3a89452994c4fa19fbc4efbfef5eb5b550b4f13e56258", setOf("ui.tile", "system.battery")),
    OfficialV2Package("pomodoro-tile", "Pomodoro", "e857c27c5e626ff914a3cde60620dc64d2862c88c5463557d7f822fbda6d7f35", TIME_STATE),
    OfficialV2Package("todo-tile", "Todo", "fc9840eeb993e41444a071d4d4748d6fc9100e18d91d93559ea9c87a3570eed7", setOf("ui.tile", "state.local")),
    OfficialV2Package("countdown-tile", "Countdown", "49239eae357e8856be7269872d9fd001ea61468126a8e4e52701b321671606b4", TIME_STATE),
    OfficialV2Package("droidfetch-tile", "DroidFetch", "e92e068790036f175e78316f59a2c55184c823dd2c32dc92aced649990743da8",
        setOf("ui.tile", "system.device", "system.battery")),
    OfficialV2Package("counter-tile", "Counter", "300b13a05e62aca637b9c2e56198d836039f8a7be66a91416fba94a03817e8ce", TIME_STATE),
)

internal val officialV2Ids: Set<String> = officialV2Packages.mapTo(linkedSetOf()) { it.id }
