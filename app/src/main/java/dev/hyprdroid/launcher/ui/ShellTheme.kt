package dev.hyprdroid.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyprdroid.launcher.ui.theme.Hypr
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import dev.hyprdroid.launcher.ui.theme.HyprTheme

/**
 * Shell entry theme. Until the appearance setting is persisted (VF-5) every surface renders
 * the legacy Mocha preset, which reproduces the previous hard-coded colour scheme exactly.
 */
@Composable
fun ShellTheme(content: @Composable () -> Unit) = HyprTheme(HyprPresets.LEGACY_DEFAULT, content)

/** Panel-role surface used by bars, menus and floating panels. */
@Composable
fun ShellSurface(modifier: Modifier = Modifier, highlighted: Boolean = false, content: @Composable () -> Unit) {
    val colors = Hypr.colors
    val tokens = Hypr.tokens
    Surface(
        modifier = modifier,
        color = colors.surface.copy(alpha = tokens.alpha.surface),
        contentColor = colors.text,
        shape = Hypr.shapes.panel,
        border = BorderStroke(tokens.border.inactiveDp.dp, if (highlighted) colors.accent else colors.outline.copy(alpha = tokens.alpha.panelOutline)),
        content = content,
    )
}
