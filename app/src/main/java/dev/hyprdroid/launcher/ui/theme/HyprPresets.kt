package dev.hyprdroid.launcher.ui.theme

/**
 * Built-in presets. They are ordinary token sets: the same renderer draws all of them.
 * [MOCHA] reproduces the pre-token look exactly and stays the fallback for existing installs.
 */
object HyprPresets {
    val MOCHA = HyprTokens(
        id = "mocha",
        palette = HyprPalette(
            background = 0x1E1E2E, surface = 0x181825, surfaceAlt = 0x313244, outline = 0x585B70,
            text = 0xCDD6F4, textMuted = 0xBAC2DE, accent = 0xCBA6F7, accent2 = 0xB4BEFE, onAccent = 0x1E1E2E,
            success = 0xA6E3A1, warning = 0xF9E2AF, error = 0xF38BA8,
        ),
        alpha = HyprAlphas(surface = .92f, panelOutline = .7f, tileOutline = .5f, dock = .92f, tile = 1f),
        space = HyprSpacing(gapInnerDp = 0, gapOuterDp = 12, tilePaddingDp = 12),
    )

    val MONOLITH = HyprTokens(
        id = "monolith",
        palette = HyprPalette(
            background = 0x0A0A0A, surface = 0x111111, surfaceAlt = 0x1D1D1D, outline = 0x2A2A2A,
            text = 0xEDEDED, textMuted = 0x8A8A8A, accent = 0xF2F2F2, accent2 = 0x9A9A9A, onAccent = 0x0A0A0A,
            success = 0x9BD5A0, warning = 0xE6C86E, error = 0xF08080,
        ),
        alpha = HyprAlphas(surface = 1f, panelOutline = 1f, tileOutline = 1f, dock = 1f, tile = 1f),
        shape = HyprShapes(tileDp = 6, panelDp = 8, sheetDp = 10, itemDp = 6, controlDp = 6, chipDp = 4),
        space = HyprSpacing(gapInnerDp = 6, gapOuterDp = 10, tilePaddingDp = 12),
        type = HyprType(clockWeight = 300),
        icons = HyprIcons(IconShape.SQUIRCLE, IconStyle.MONOCHROME, IconTint.TEXT),
        wallpaper = HyprWallpaper(WallpaperStyle.RAIN),
    )

    val VELVET = HyprTokens(
        id = "velvet",
        palette = HyprPalette(
            background = 0x15121F, surface = 0x1D1930, surfaceAlt = 0x2C2545, outline = 0x3D3559,
            text = 0xECE6F8, textMuted = 0xA99FC8, accent = 0xC7A4FF, accent2 = 0x7FB6FF, onAccent = 0x15121F,
            success = 0x9FE2B4, warning = 0xF5D58A, error = 0xFF8FA8,
        ),
        alpha = HyprAlphas(surface = .8f, panelOutline = .8f, tileOutline = .7f, dock = .7f, tile = .8f),
        border = HyprBorders(activeDp = 2, inactiveDp = 1, activeStyle = BorderStyle.GRADIENT, gradientAngle = 135),
        shape = HyprShapes(tileDp = 16, panelDp = 18, sheetDp = 24, itemDp = 14, controlDp = 12, chipDp = 8),
        space = HyprSpacing(gapInnerDp = 10, gapOuterDp = 14, tilePaddingDp = 12),
        type = HyprType(clockWeight = 600),
        icons = HyprIcons(IconShape.CIRCLE, IconStyle.ORIGINAL),
        wallpaper = HyprWallpaper(WallpaperStyle.GLOW),
    )

    val FORGE = HyprTokens(
        id = "forge",
        palette = HyprPalette(
            background = 0x0F1011, surface = 0x17191B, surfaceAlt = 0x25282B, outline = 0x3A3D40,
            text = 0xE7E2D7, textMuted = 0x8D897F, accent = 0xFF6A1A, accent2 = 0x3DDC97, onAccent = 0x0F1011,
            success = 0x3DDC97, warning = 0xFFC14D, error = 0xFF5050,
        ),
        alpha = HyprAlphas(surface = .96f, panelOutline = 1f, tileOutline = 1f, dock = .96f, tile = .96f),
        border = HyprBorders(activeDp = 2, inactiveDp = 2),
        shape = HyprShapes(tileDp = 0, panelDp = 0, sheetDp = 0, itemDp = 0, controlDp = 0, chipDp = 0),
        space = HyprSpacing(gapInnerDp = 4, gapOuterDp = 8, tilePaddingDp = 10),
        type = HyprType(ui = FontChoice.JETBRAINS_MONO, mono = FontChoice.JETBRAINS_MONO, clockWeight = 600),
        icons = HyprIcons(IconShape.SQUARE, IconStyle.MONOCHROME, IconTint.ACCENT),
        wallpaper = HyprWallpaper(WallpaperStyle.GRID),
    )

    val ALL: List<HyprTokens> = listOf(MONOLITH, VELVET, FORGE, MOCHA)

    /** Style for fresh installations, chosen by the project owner on 2026-11-30. */
    val FRESH_INSTALL_DEFAULT: HyprTokens get() = MONOLITH

    /** Installations that existed before theme tokens keep their exact previous look. */
    val LEGACY_DEFAULT: HyprTokens get() = MOCHA

    fun byId(id: String): HyprTokens? = ALL.firstOrNull { it.id == id }
}
