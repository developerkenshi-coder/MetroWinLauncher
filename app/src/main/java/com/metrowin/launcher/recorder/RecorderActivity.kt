package com.metrowin.launcher.recorder

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import com.metrowin.launcher.R
import com.metrowin.launcher.data.VoiceRecorder
import com.metrowin.launcher.files.FileOps
import com.metrowin.launcher.files.FilesSupport
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.mini.MiniActivity

/** The voice recorder of the launcher: records, plays, cuts a piece into a new recording, writes down what is said and sends it to the notes. */
class RecorderActivity : MiniActivity() {
    @Composable
    override fun Content() = RecorderScreen()

    /** While recording, with the switch on, a volume key puts a marker (the volume does not change); held down it does not repeat. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (volume && VoiceRecorder.active && !VoiceRecorder.paused && RecorderPrefs.on(this, Opt.VOLUME_MARK) && RecorderPrefs.on(this, Opt.MARKS)) {
            if (event.repeatCount == 0) {
                VoiceRecorder.addMark()
                MetroToast.show(this, R.string.rec_announce_marked)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

/** "Record a sound" for another app (MediaStore RECORD_SOUND): the recorder, and the recording is given back, with the right to read it, once it is stopped. The recording stays in the list too. */
class RecordSoundActivity : MiniActivity() {
    @Composable
    override fun Content() = RecorderScreen(onSound = { file ->
        setResult(RESULT_OK, Intent().setDataAndType(FilesSupport.uri(this, file), FileOps.mime(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        finish()
    })
}
