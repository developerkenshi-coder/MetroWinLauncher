package com.metrowin.launcher.power

import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.actioncenter.MetroToast
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.metrowin.launcher.data.BatteryOptions
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.pageBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The curtain at the top follows the finger; past [POWER_OFF_AT] of the screen it is let go and the phone switches off, short of it it springs back. */
private const val POWER_OFF_AT = 0.4f

/** `svc power shutdown` returns at once when it works; past this it is stuck and the screen says so. */
private const val SHUTDOWN_TIMEOUT_MS = 10_000L

/** How many taps of confirmation a command needs: a restart none (the button was already the main one), a power off one, the two that leave Android two. */
internal fun confirmsNeeded(kind: PowerKind): Int = when (kind) {
    PowerKind.Restart -> 0
    PowerKind.Shutdown -> 1
    PowerKind.Recovery, PowerKind.Bootloader -> 2
}

private fun nameOf(kind: PowerKind) = when (kind) {
    PowerKind.Shutdown -> R.string.bx_pw_shutdown
    PowerKind.Restart -> R.string.pw_restart
    PowerKind.Recovery -> R.string.bx_pw_recovery
    PowerKind.Bootloader -> R.string.bx_pw_bootloader
}

private fun infoOf(kind: PowerKind) = when (kind) {
    PowerKind.Shutdown -> R.string.bx_pw_info_shutdown
    PowerKind.Restart -> R.string.bx_pw_info_shutdown
    PowerKind.Recovery -> R.string.bx_pw_info_recovery
    PowerKind.Bootloader -> R.string.bx_pw_info_bootloader
}

@Composable
fun PowerScreen(finish: () -> Unit) {
    var height by remember { mutableStateOf(1) }
    val drag = remember { Animatable(0f) }
    var going by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val rest = with(LocalDensity.current) { 140.dp.toPx() }
    // A power off that does not need a drag (TalkBack, a switch) and the two reboots that leave Android: each behind its own confirmation.
    var asking by remember { mutableStateOf<PowerKind?>(null) }
    var step by remember { mutableStateOf(0) }
    val ask = { kind: PowerKind -> asking = kind; step = 1 }
    val spoken = remember { context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    val advanced = remember { BatteryOptions.advancedReboot(context) }
    val shutdownLabel = stringResource(R.string.bx_pw_shutdown)
    Box(
        Modifier.fillMaxSize().pageBackground().onSizeChanged { height = it.height }.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    scope.launch {
                        if (drag.value > height * POWER_OFF_AT && !going) {
                            going = true
                            val result = withContext(Dispatchers.IO) { ShizukuShell.run(PowerKind.Shutdown.args, timeoutMs = SHUTDOWN_TIMEOUT_MS) }
                            // A phone that really switches off never gets here; failing or timing out, the curtain goes back up with a reason.
                            if (!result.ok) {
                                going = false
                                MetroToast.show(context, R.string.pw_failed)
                                drag.animateTo(0f)
                            }
                        } else if (!going) drag.animateTo(0f)
                    }
                },
                onDragCancel = { scope.launch { if (!going) drag.animateTo(0f) } },
            ) { _, amount -> if (!going) scope.launch { drag.snapTo((drag.value + amount).coerceAtLeast(0f)) } }
        },
    ) {
        Box(
            Modifier.fillMaxWidth().height(with(LocalDensity.current) { (rest + drag.value).toDp() }).background(LocalAccent.current)
                .semantics { customActions = listOf(CustomAccessibilityAction(shutdownLabel) { ask(PowerKind.Shutdown); true }) },
            contentAlignment = Alignment.BottomStart,
        ) {
            MetroText(stringResource(if (going) R.string.pw_going else R.string.pw_swipe), size = 28.sp, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(24.dp))
        }
        if (!going && asking == null) {
            Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().cutoutSidesPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (advanced) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MetroButton(stringResource(R.string.bx_pw_recovery), Modifier.testTag("power:recovery")) { ask(PowerKind.Recovery) }
                        MetroButton(stringResource(R.string.bx_pw_bootloader), Modifier.testTag("power:bootloader")) { ask(PowerKind.Bootloader) }
                    }
                }
                if (spoken) MetroButton(stringResource(R.string.bx_pw_shutdown), Modifier.testTag("power:shutdown")) { ask(PowerKind.Shutdown) }
                MetroButton(stringResource(R.string.pw_restart)) {
                    ShizukuShell.async(listOf(PowerKind.Restart.args))
                    finish()
                }
            }
        }
        asking?.let { kind ->
            Column(Modifier.fillMaxSize().pageBackground().navigationBarsPadding().cutoutSidesPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                MetroText(stringResource(nameOf(kind)), size = 28.sp, color = LocalAccent.current)
                MetroText(stringResource(if (step < confirmsNeeded(kind)) infoOf(kind) else R.string.bx_pw_sure, stringResource(nameOf(kind))), size = 16.sp, weight = androidx.compose.ui.text.font.FontWeight.Normal, maxLines = Int.MAX_VALUE)
                if (step < confirmsNeeded(kind)) MetroButton(stringResource(R.string.bx_pw_continue), Modifier.testTag("power:next")) { step++ }
                else MetroButton(stringResource(nameOf(kind)), Modifier.testTag("power:do")) {
                    ShizukuShell.async(listOf(kind.args)) { ok -> if (!ok) android.os.Handler(android.os.Looper.getMainLooper()).post { MetroToast.show(context, R.string.pw_failed) } }
                    asking = null
                    finish()
                }
                MetroButton(stringResource(R.string.bx_pw_back), Modifier.testTag("power:back")) { asking = null }
            }
        }
    }
}
