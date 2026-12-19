package dev.hyprdroid.launcher.packages

/**
 * Official Plugin API v2 packages admitted by this APK. Each release pins the exact reproducible
 * archive digest per version, plus the permissions, from PseudoEF/HyprDroid-Packages; a catalog entry
 * that differs in any of them is refused even with a valid publisher signature. Older releases stay
 * listed so installed copies keep running until the user updates. Adding a release needs an APK update.
 */
internal data class OfficialV2Package(
    val id: String,
    val title: String,
    /** version to archive SHA-256 */
    val releases: Map<String, String>,
    val permissions: Set<String>,
)

private val TIME_STATE = setOf("ui.tile", "system.time", "state.local")

internal val officialV2Packages = listOf(
    OfficialV2Package("clock-tile", "Clock Tile", mapOf("1.0.0" to "b79f614321d29e1fc1f9f4590aba68db4c5d237edf8ea0264c8f1f23b2839962", "1.1.0" to "92b32620dfc43a6e2ecb280e77cf63384ce02404138f24a38114ddb4ec0a8ae8"), TIME_STATE),
    OfficialV2Package("battery-tile", "Battery Tile", mapOf("1.0.0" to "2b611ffa2ce602cf46a3a89452994c4fa19fbc4efbfef5eb5b550b4f13e56258", "1.1.0" to "6b0b088fc986a2172fa7776d3adc527ec6411be5c3b013e53cb1d9d926395b8d"), setOf("ui.tile", "system.battery")),
    OfficialV2Package("pomodoro-tile", "Pomodoro", mapOf("1.0.0" to "e857c27c5e626ff914a3cde60620dc64d2862c88c5463557d7f822fbda6d7f35", "1.1.0" to "2deed7dd93d59876676071ae46938bfadfea4458bd63566977ed1735b9b1ad47"), TIME_STATE),
    OfficialV2Package("todo-tile", "Todo", mapOf("1.0.0" to "fc9840eeb993e41444a071d4d4748d6fc9100e18d91d93559ea9c87a3570eed7", "1.1.0" to "c3902ee2017f55cfa6e9fd237387d554dece651d65b8251c9b0cebeae33a3903"), setOf("ui.tile", "state.local")),
    OfficialV2Package("countdown-tile", "Countdown", mapOf("1.0.0" to "49239eae357e8856be7269872d9fd001ea61468126a8e4e52701b321671606b4", "1.1.0" to "f432a04bebcc4418d07b136fac0e243f4bd3e6b1b4b5ca69c4a1adf8a699e0ec"), TIME_STATE),
    OfficialV2Package("droidfetch-tile", "DroidFetch", mapOf("1.0.0" to "e92e068790036f175e78316f59a2c55184c823dd2c32dc92aced649990743da8", "1.1.0" to "5af1920d4382c04d80bbdd97106996e2270a47be01faee07563e681dd97bef3f"),
        setOf("ui.tile", "system.device", "system.battery")),
    OfficialV2Package("counter-tile", "Counter", mapOf("1.0.0" to "300b13a05e62aca637b9c2e56198d836039f8a7be66a91416fba94a03817e8ce", "1.1.0" to "79ebd08a1bd704c5d054fc89d4490db22b7633cb2bf70da7f954156bb2da11ef"), TIME_STATE),
    OfficialV2Package("stopwatch-tile", "Stopwatch", mapOf("1.0.0" to "43a3adce680be6df4a7f3410bd864104a37bc1589c2c8bb5598ce60ee0a96dee"), TIME_STATE),
    OfficialV2Package("calculator-tile", "Calculator", mapOf("1.0.0" to "745ce84673d7ceb2a1ab789cbdcaaf7ba6dd6d4b479ecd51081721548ee94d7a"), setOf("ui.tile", "state.local")),
    OfficialV2Package("note-tile", "Note", mapOf("1.0.0" to "81a6162197892fa6a7f6e7b95e087d165f40df2af487fff74a1b9d5aa9f5e528"), setOf("ui.tile", "state.local")),
    OfficialV2Package("worldclock-tile", "World clock", mapOf("1.0.0" to "08c507456781faa6d9c16df2b7d5164f3aaf3175cbf0d3427914b3fbd652453a"), TIME_STATE),
    OfficialV2Package("weather-tile", "Weather", mapOf("1.0.0" to "81bdb410d6e72d518772f84d03bdcb5145334857e11947448a8df69877162be4"), setOf("ui.tile", "system.weather")),
    OfficialV2Package("media-tile", "Media", mapOf("1.0.0" to "2d4bc81005ec454a34fe225e96e4984d0f2bcb3ae414e2f6440d6ae1cc535d5c", "1.1.0" to "36488d45edb9a71196788935afbb87b7b12714e2434da3cbaca1204d01f14808"), setOf("ui.tile", "system.media")),
)

internal val officialV2Ids: Set<String> = officialV2Packages.mapTo(linkedSetOf()) { it.id }
