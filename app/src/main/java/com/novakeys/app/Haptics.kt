package com.novakeys.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Key-press vibration. By default it is Android's own keyboard tap, the same one Gboard uses (it follows the
 * phone's "keyboard vibration" setting). With "Custom vibration strength" on, each tap is a short pulse whose
 * length and force follow the slider, like Gboard's "Vibration strength on keypress".
 */
object Haptics {
    private fun vibrator(c: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    /** One pulse for slider strength [s] (1..100): 5 to 40 ms, gentle to full force. */
    private fun pulse(c: Context, s: Int) {
        val v = vibrator(c) ?: return
        if (!v.hasVibrator()) return
        val ms = (5 + s * 0.35f).toLong()
        // Android 7 has no strength control: a plain pulse of the same length. (Android 8+ is unchanged.)
        if (Build.VERSION.SDK_INT < 26) { @Suppress("DEPRECATION") v.vibrate(ms); return }
        val amp = if (v.hasAmplitudeControl()) (30 + s * 2.25f).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
        v.vibrate(VibrationEffect.createOneShot(ms, amp))
    }

    /** The vibration for a key press on [view]. */
    fun keyTap(c: Context, view: View) {
        if (!Prefs.haptic(c)) return
        if (Prefs.customVibe(c)) pulse(c, Prefs.vibeStrength(c))
        else view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /**
     * Gboard 18 adds a light release tick (KEYBOARD_RELEASE, a TICK at 0.62) when you lift a finger after holding
     * a key, measured on the user's phone. Taps get only the press.
     */
    fun keyRelease(c: Context, view: View) {
        if (!Prefs.haptic(c)) return
        if (Prefs.customVibe(c)) pulse(c, (Prefs.vibeStrength(c) / 2).coerceAtLeast(1))
        else view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_RELEASE)
    }

    /** Lets you feel a slider position while choosing it. */
    fun preview(c: Context, strength: Int) = pulse(c, strength)
}
