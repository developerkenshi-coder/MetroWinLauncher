package com.metrowin.launcher.clock

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.notifications.OverlayTheme
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniActivity
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.delay

/** The clock of the launcher: alarms, timers, a stopwatch with laps and a world clock. */
class ClockActivity : MiniActivity() {
    @Composable
    override fun Content() = ClockScreen()
}

/** The screen of an alarm that rings: over the lock screen, with the time, its label, and the way to stop it or to ring later. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // shortcut: API 26 has no such call (the manifest attributes are API 27 too); the alarm then rings behind the lock, until a window flag is added.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) { setShowWhenLocked(true); setTurnScreenOn(true) }
        val id = intent.getLongExtra(ClockAlerts.EXTRA_ID, 0L)
        val label = intent.getStringExtra(ClockAlerts.EXTRA_LABEL).orEmpty()
        setContent {
            OverlayTheme(SettingsStore.of(this).load(), remember { IconLoader(applicationContext) }) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
                // As the lock screen: dragged up, the alarm screen goes with the finger; past a quarter of it, the alarm stops.
                var lift by remember { mutableFloatStateOf(0f) }
                var height by remember { mutableIntStateOf(1) }
                Column(
                    Modifier.fillMaxSize()
                        .onSizeChanged { height = it.height.coerceAtLeast(1) }
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { lift = (lift + it).coerceAtMost(0f) },
                            onDragStopped = {
                                if (lift < -height * SWIPE_STOPS) { ClockAlerts.stopRinging(this@RingActivity, id, true); finish() } else lift = 0f
                            },
                        )
                        .graphicsLayer { translationY = lift }
                        .testTag("ring:screen")
                        .background(LocalMetroColors.current.background).padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MetroText(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(now)), size = 72.sp, tabular = true)
                    MetroText(label.ifBlank { stringResource(R.string.clk_alarm_title) }, size = 28.sp, weight = FontWeight.Normal)
                    MetroButton(stringResource(R.string.timer_stop), Modifier.padding(top = 24.dp), role = ButtonRole.Primary) { ClockAlerts.stopRinging(this@RingActivity, id, true); finish() }
                    MetroButton(stringResource(R.string.clk_snooze)) { ClockAlerts.snooze(this@RingActivity, id, label); finish() }
                }
            }
        }
    }
}

/** How far up (share of the screen) the alarm screen is dragged to stop it: more than a brush of the hand. */
private const val SWIPE_STOPS = 0.25f
