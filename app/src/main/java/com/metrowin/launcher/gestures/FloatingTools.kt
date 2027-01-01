package com.metrowin.launcher.gestures

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.metrowin.launcher.R
import com.metrowin.launcher.data.CalcEngine
import com.metrowin.launcher.notes.Note
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.ui.actioncenter.MetroToast
import java.util.UUID

/** Small tools that float over the other apps: a music remote, a calculator, a quick note. One of each, dragged by the title bar. */
object FloatingTools {
    enum class Tool { Player, Calculator, Note }

    /** The tool for a mini app, or null. */
    fun of(miniId: String?): Tool? = when (miniId) {
        "musichub", "nowplaying" -> Tool.Player
        "calculator" -> Tool.Calculator
        "notes" -> Tool.Note
        else -> null
    }

    private val shown = HashMap<Tool, View>()

    /** The calculator key [key] on [text]: the new text. Pure. */
    fun press(text: String, key: String): String = when (key) {
        "C" -> ""
        "⌫" -> text.dropLast(1)
        "=" -> when (val r = CalcEngine.evaluate(text)) {
            is CalcEngine.Result.Value -> CalcEngine.format(r.number)
            is CalcEngine.Result.Failed -> text
        }
        else -> text + key
    }

    /** Opens [tool]; asks for "draw over other apps" first when neither that nor the accessibility service is there. */
    fun show(context: Context, tool: Tool) {
        val host: Context = LockAccessibilityService.host() ?: context.applicationContext
        if (host === context.applicationContext && !Settings.canDrawOverlays(host)) {
            MetroToast.show(context, R.string.tablet_float_permission)
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        close(host, tool)
        add(host, tool)
    }

    private fun close(context: Context, tool: Tool) {
        shown.remove(tool)?.let { runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(it) } }
    }

    private fun add(context: Context, tool: Tool) {
        fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()
        val manager = context.getSystemService(WindowManager::class.java)
        val params = WindowManager.LayoutParams(
            dp(280), WindowManager.LayoutParams.WRAP_CONTENT,
            if (context is LockAccessibilityService) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Only the note needs the keyboard: the others never take the focus from the app under them.
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or if (tool == Tool.Note) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(40 + 40 * tool.ordinal); y = dp(80 + 40 * tool.ordinal) }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF2202020.toInt()); setStroke(dp(1), Color.GRAY) }
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        fun label(text: CharSequence, size: Float) = TextView(context).apply { this.text = text; textSize = size; setTextColor(Color.WHITE) }
        fun button(text: String, description: Int? = null, action: () -> Unit) = Button(context).apply {
            this.text = text
            isAllCaps = false
            textSize = 18f
            description?.let { contentDescription = context.getString(it) }
            setOnClickListener { action() }
        }
        var note: EditText? = null
        fun end() {
            val text = note?.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                // The note is kept as one more note; what cannot be written stays on screen.
                val store = NoteStore(context)
                val now = System.currentTimeMillis()
                val saved = synchronized(NoteStore.changes) { store.save(store.load() + Note(UUID.randomUUID().toString(), text = text, created = now, updated = now)) }
                if (!saved) return MetroToast.show(context, R.string.notes_save_failed)
            }
            close(context, tool)
        }
        val title = when (tool) {
            Tool.Player -> R.string.tablet_float_player
            Tool.Calculator -> R.string.tablet_float_calculator
            Tool.Note -> R.string.tablet_float_note
        }
        val bar = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label(context.getString(title), 16f), LinearLayout.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, 1f))
            addView(button("✕", R.string.tablet_float_close) { end() }, LinearLayout.LayoutParams(dp(56), dp(48)))
        }
        var downX = 0f
        var downY = 0f
        bar.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX - params.x; downY = event.rawY - params.y }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (event.rawX - downX).toInt()
                    params.y = (event.rawY - downY).toInt()
                    runCatching { manager.updateViewLayout(root, params) }
                }
            }
            true
        }
        root.addView(bar)
        when (tool) {
            Tool.Player -> {
                // The media keys go to whatever is playing: no permission, any player.
                val audio = context.getSystemService(AudioManager::class.java)
                fun key(code: Int) {
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                }
                root.addView(LinearLayout(context).apply {
                    val part = LinearLayout.LayoutParams(0, dp(56), 1f)
                    addView(button("⏮", R.string.tablet_float_previous) { key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }, part)
                    addView(button("⏯", R.string.tablet_float_play) { key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }, part)
                    addView(button("⏭", R.string.tablet_float_next) { key(KeyEvent.KEYCODE_MEDIA_NEXT) }, part)
                })
            }
            Tool.Calculator -> {
                val screen = label("0", 26f).apply { gravity = Gravity.END; setPadding(dp(8), 0, dp(8), dp(4)) }
                var text = ""
                root.addView(screen)
                root.addView(GridLayout(context).apply {
                    columnCount = 4
                    listOf("C", "⌫", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ".", "(", "=").forEach { k ->
                        addView(button(k) { text = press(text, k); screen.text = text.ifEmpty { "0" } }, GridLayout.LayoutParams().apply { width = dp(66); height = dp(52) })
                    }
                    addView(button(")") { text = press(text, ")"); screen.text = text }, GridLayout.LayoutParams().apply { width = dp(66); height = dp(52) })
                })
            }
            Tool.Note -> root.addView(
                EditText(context).apply {
                    note = this
                    hint = context.getString(R.string.tablet_float_note_hint)
                    minLines = 5
                    maxLines = 10
                    gravity = Gravity.TOP
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.GRAY)
                },
            )
        }
        if (runCatching { manager.addView(root, params) }.isSuccess) shown[tool] = root
    }
}
