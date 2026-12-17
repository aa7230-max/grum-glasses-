package com.fersaiyan.cyanbridge.grum

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import android.widget.Toast
import com.fersaiyan.cyanbridge.shared.ui.grum.GrumMusicControl

/**
 * 음악 재생 — the glasses' own audio: the phone plays as always and the glasses hear it over Bluetooth media.
 *
 * The app does not become a music player (the owner's music apps stay his); it sends the standard media keys, which
 * whichever player is running (Samsung Music, YouTube Music, Spotify…) already answers. So "재생" continues what he
 * was listening to, and "멈춤" pauses it — through the glasses when they are the connected audio device.
 */
object GrumMusic {
    fun handle(context: Context, control: GrumMusicControl) {
        val key = when (control) {
            GrumMusicControl.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            GrumMusicControl.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            GrumMusicControl.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio == null) {
            Toast.makeText(context, "음악을 제어하지 못했어요.", Toast.LENGTH_SHORT).show()
            return
        }
        // A media key is a pair: the down tells the player what to do, the up closes it.
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }
}
