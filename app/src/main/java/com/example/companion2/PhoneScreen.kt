package com.example.companion2

import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

// The phone's own screen: full screen, staying on, dimming beside a running timer, and turning
// over when it hangs upside down. All on the main thread.
class PhoneScreen(private val activity: ComponentActivity) {
    private var lastTimerInteraction = SystemClock.elapsedRealtime()
    private var timerBrightnessApplied = false
    private var brightnessBeforeTimer = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

    // You touched the phone (or it just came back on screen): a dimmed timer lights up again
    fun touched() {
        lastTimerInteraction = SystemClock.elapsedRealtime()
    }

    // Full screen: hide the status bar and navigation bar (swipe from an edge to see them)
    fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // Whether the screen may switch itself off, and how bright it is while only a timer keeps it on
    fun keepOn(settings: Settings, talking: Boolean, shortTimer: Boolean, alarm: Boolean) {
        val window = activity.window
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val awake = window.attributes.flags and flag != 0
        val wanted = settings.keepScreenOn || talking || shortTimer || alarm
        if (wanted && !awake) window.addFlags(flag)
        if (!wanted && awake) window.clearFlags(flag)
        val now = SystemClock.elapsedRealtime()
        if (talking) lastTimerInteraction = now
        val dim = shortTimer && !alarm && !talking && now - lastTimerInteraction >= 8_000L
        if (dim) {
            val attributes = window.attributes
            if (!timerBrightnessApplied) {
                brightnessBeforeTimer = attributes.screenBrightness
                timerBrightnessApplied = true
            }
            val level = settings.timerDim.coerceIn(0.05f, 0.30f)
            if (attributes.screenBrightness != level) {
                attributes.screenBrightness = level
                window.attributes = attributes
            }
        } else if (timerBrightnessApplied) {
            val attributes = window.attributes
            attributes.screenBrightness = brightnessBeforeTimer
            window.attributes = attributes
            timerBrightnessApplied = false
        }
    }

    // GLaDOS mode (hanging upside down from a shelf or the ceiling): the screen turns over so the
    // eyes are the right way up. The neck turns over in Neck.send, the cameras in restartIfTurned.
    fun hang(upsideDown: Boolean) {
        val wanted = if (upsideDown) ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
    }
}
