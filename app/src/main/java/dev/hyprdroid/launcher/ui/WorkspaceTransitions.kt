package dev.hyprdroid.launcher.ui

import android.provider.Settings
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import dev.hyprdroid.launcher.ui.theme.HyprTokens
import dev.hyprdroid.launcher.ui.theme.WorkspaceTransition
import kotlin.math.abs

/**
 * Theme transition between workspaces. Motion scale 0 or Android's "remove animations"
 * (animator duration scale 0) turn transitions off.
 */
@Composable
internal fun HyprTokens.workspaceTransitionOrReduced(): WorkspaceTransition {
    val context = LocalContext.current
    val systemOff = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    return if (systemOff || motion.scale == 0f) WorkspaceTransition.NONE else motion.workspaceTransition
}

/** Fade keeps pages in place and cross-fades them by the pager offset; slide and none use the pager as is. */
internal fun Modifier.workspaceTransition(pager: PagerState, page: Int, transition: WorkspaceTransition): Modifier =
    if (transition != WorkspaceTransition.FADE) this else graphicsLayer {
        val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
        translationX = offset * size.width
        alpha = (1f - abs(offset)).coerceIn(0f, 1f)
    }
