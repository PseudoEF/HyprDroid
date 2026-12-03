package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.ui.theme.Hypr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.hyprdroid.launcher.workspaceengine.WindowId
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

internal class ClockState(windowId: WindowId) : ModuleState(windowId)

internal object ClockModule : TileModule {
    override val id = "hyprdroid.clock"
    override val title: String get() = tr(R.string.mod_clock)
    override val summary: String get() = tr(R.string.mod_time_and_date)
    override val glyph = ModuleGlyph.CLOCK

    override fun createState(windowId: WindowId): ModuleState = ClockState(windowId)

    @Composable
    override fun Content(state: ModuleState, modifier: Modifier) {
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(state, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    now = LocalDateTime.now()
                    delay(1_000)
                }
            }
        }
        val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
        val dateFormat = remember { DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()) }
        val weight = FontWeight(Hypr.tokens.type.clockWeight)
        val density = LocalDensity.current
        BoxWithConstraints(modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            // The time fills the tile: about 3.1 em fit "HH:mm", and it keeps room for the date line.
            val timeDp = clockTimeSizeDp(maxWidth.value, maxHeight.value)
            val showDate = maxHeight.value >= timeDp * 1.45f + 18f
            val timeSize = with(density) { timeDp.dp.toSp() }
            val dateSize = with(density) { (timeDp * 0.2f).coerceIn(12f, 22f).dp.toSp() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = now.format(timeFormat),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = timeSize, lineHeight = timeSize, fontWeight = weight),
                    color = Hypr.colors.text,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("module-clock-${state.windowId.value}"),
                )
                if (showDate) {
                    Text(
                        text = now.format(dateFormat),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = dateSize),
                        color = Hypr.colors.textMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Time glyph size in dp for a tile of [widthDp] × [heightDp]: fills the width, bounded by height. */
internal fun clockTimeSizeDp(widthDp: Float, heightDp: Float): Float =
    minOf(widthDp / 3.1f, heightDp * 0.6f, 160f).coerceAtLeast(14f)
