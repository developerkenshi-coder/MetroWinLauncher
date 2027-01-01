package com.metrowin.launcher.ui.lock

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.SecureStore
import org.json.JSONObject

/** What the owner wrote for the emergency card; [contacts] has one person per line ("Anna 333 1234567"). */
data class EmergencyCard(val name: String = "", val blood: String = "", val allergies: String = "", val contacts: String = "") {
    val isEmpty: Boolean get() = name.isBlank() && blood.isBlank() && allergies.isBlank() && contacts.isBlank()

    fun encode(): String = JSONObject().put("n", name).put("b", blood).put("a", allergies).put("c", contacts).toString()

    /** The lines of [contacts] that are not empty, each with the number to dial in it (null when the line has none). */
    fun people(): List<Pair<String, String?>> = contacts.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { it to numberOf(it) }

    companion object {
        private val NUMBER = Regex("""\+?\d[\d\s().-]{4,}\d""")

        /** The phone number written in [line] (digits, and a leading + kept), or null when there is none. */
        fun numberOf(line: String): String? = NUMBER.find(line)?.value?.filter { it.isDigit() || it == '+' }

        fun decode(json: String?): EmergencyCard = runCatching {
            val o = JSONObject(json ?: return EmergencyCard())
            EmergencyCard(o.optString("n"), o.optString("b"), o.optString("a"), o.optString("c"))
        }.getOrDefault(EmergencyCard())
    }
}

/**
 * The two extras of the lock screen, in a file of their own and both off until the user turns them on: a button for the flashlight and a
 * way to the emergency card. The card is kept encrypted (see [SecureStore]); it is shown without unlocking the phone, which is its point.
 */
class LockExtras(context: Context) {
    private val prefs = Prefs.open(context, "metrowin_lock_extras")

    var torch: Boolean
        get() = prefs.getBoolean("torch", false)
        set(value) = prefs.edit { putBoolean("torch", value) }

    var emergency: Boolean
        get() = prefs.getBoolean("emergency", false)
        set(value) = prefs.edit { putBoolean("emergency", value) }

    var card: EmergencyCard
        get() = EmergencyCard.decode(prefs.getString("card", null)?.let(SecureStore::decrypt))
        set(value) { SecureStore.putSecure(prefs, "card", value.encode()) }
}

/** The flashlight of the back camera, switched with no permission (CameraManager.setTorchMode). */
object LockTorch {
    fun id(context: Context): String? = runCatching {
        val cameras = context.getSystemService(CameraManager::class.java)
        cameras.cameraIdList.firstOrNull { id ->
            val c = cameras.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
    }.getOrNull()

    /** Whether the flashlight is on (null: this phone has none) and the way to switch it. */
    class State(val on: Boolean?, val toggle: () -> Unit)

    @Composable
    fun rememberState(): State {
        val context = LocalContext.current
        val cameras = remember { context.getSystemService(CameraManager::class.java) }
        val id = remember { id(context) }
        var on by remember { mutableStateOf(false) }
        DisposableEffect(id) {
            val callback = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) on = enabled }
            }
            if (id != null) runCatching { cameras.registerTorchCallback(callback, Handler(Looper.getMainLooper())) }
            onDispose { if (id != null) runCatching { cameras.unregisterTorchCallback(callback) } }
        }
        return State(if (id == null) null else on) { if (id != null) runCatching { cameras.setTorchMode(id, !on) } }
    }
}
