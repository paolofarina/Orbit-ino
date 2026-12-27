package com.example.companion2

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** Plays a real alarm, independent of notification sounds, for at most two minutes per expiry. */
class AlarmRingingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var tone: ToneGenerator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var volumeBefore = -1   // alarm volume to put back afterwards (-1 = not changed)
    private var volumeRaised = -1
    private val timeout = Runnable { finish(acknowledged = false) }
    private val beep = object : Runnable {
        override fun run() {
            if (!ringing) return
            tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 650)
            handler.postDelayed(this, 2200L)
        }
    }

    // A ringtone can start and then stop by itself (a missing or unreadable file): beep instead
    private val checkRingtone = object : Runnable {
        override fun run() {
            if (!ringing || tone != null) return
            if (ringtone?.isPlaying == true) {
                handler.postDelayed(this, 1500L)
                return
            }
            ReminderAlarms.trace(this@AlarmRingingService, tr("La suoneria si è fermata: uso il bip"))
            ringtone?.stop()
            ringtone = null
            startBeeps()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Words.start(this)
        if (intent?.action == STOP) {
            finish(acknowledged = true)
            return START_NOT_STICKY
        }
        val incoming = intent?.getStringArrayListExtra(EXTRA_LABELS).orEmpty()
        if (incoming.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("Allarme in corso"), NotificationManager.IMPORTANCE_HIGH).apply {
            description = tr("Avviso e pulsante STOP per la suoneria del timer")
            setSound(null, null)
        })
        // Without a banner, for when the app is on screen with its own STOP window
        manager.createNotificationChannel(NotificationChannel(QUIET_CHANNEL, tr("Allarme con l'app aperta"), NotificationManager.IMPORTANCE_LOW).apply {
            description = tr("Voce nella tendina, senza riquadro sopra gli occhi")
        })
        state.value = (state.value + incoming).takeLast(20)
        val notification = buildNotification(this, ringingNow = true)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Foreground alarm rejected", e)
            ReminderAlarms.trace(this, tr("Suoneria rifiutata da Android: {1}", e.javaClass.simpleName))
            stopSelf()
            return START_NOT_STICKY
        }
        manager.cancel(FALLBACK_ID)
        handler.removeCallbacks(timeout)
        if (!ringing) {
            playing.value = true
            silence = ::stopSound
            startSound()
        }
        acquireForAlarm()
        handler.postDelayed(timeout, RING_LIMIT_MS)
        val audio = getSystemService(AudioManager::class.java)
        val sound = if (ringtone != null) tr("suoneria") else if (tone != null) tr("bip") else tr("nessun suono")
        ReminderAlarms.trace(this, tr("Suona: {1}, volume {2} su {3}", sound, audio.getStreamVolume(AudioManager.STREAM_ALARM), audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)))
        return START_NOT_STICKY
    }

    // An alarm volume at or near zero is the simplest way for an alarm not to be heard
    private fun raiseVolume() {
        try {
            val audio = getSystemService(AudioManager::class.java)
            val now = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            val wanted = audibleAlarmVolume(now, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
            if (wanted == now) return
            audio.setStreamVolume(AudioManager.STREAM_ALARM, wanted, 0)
            volumeBefore = now
            volumeRaised = wanted
        } catch (e: SecurityException) {
            Log.w(TAG, "Alarm volume could not be raised", e)  // Do Not Disturb can refuse it
        }
    }

    // Put it back, unless someone changed it while it was ringing
    private fun restoreVolume() {
        if (volumeBefore < 0) return
        try {
            val audio = getSystemService(AudioManager::class.java)
            if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == volumeRaised) {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, volumeBefore, 0)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Alarm volume could not be restored", e)
        }
        volumeBefore = -1
    }

    private fun startSound() {
        raiseVolume()
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            if (uri != null) {
                val sound = RingtoneManager.getRingtone(this, uri)
                if (sound != null) {
                    ringtone = sound
                    sound.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    sound.isLooping = true
                    sound.play()
                    if (sound.isPlaying) {
                        handler.postDelayed(checkRingtone, 1500L)
                        return
                    }
                    sound.stop()
                    ringtone = null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Default alarm tone could not play", e)
        }
        startBeeps()
    }

    private fun startBeeps() {
        try {
            tone = ToneGenerator(AudioManager.STREAM_ALARM, 80)
            handler.post(beep)
        } catch (e: Exception) {
            Log.e(TAG, "Alarm fallback tone failed", e)
        }
    }

    @SuppressLint("WakelockTimeout") // Bounded by acquire(timeout), also released on stop.
    private fun acquireForAlarm() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Orbit-ino:TimerAlarm")
                .apply { setReferenceCounted(false); acquire(RING_LIMIT_MS + 5_000L) }
        } catch (e: Exception) {
            Log.w(TAG, "Alarm wake lock unavailable", e)
        }
    }

    private fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        playing.value = false
        silence = null
        ringtone?.stop()
        ringtone = null
        tone?.release()
        tone = null
        restoreVolume()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    @SuppressLint("MissingPermission") // Timer setup checks notification permission; revocation is caught.
    private fun finish(acknowledged: Boolean) {
        stopSound()
        stopForeground(STOP_FOREGROUND_REMOVE)
        val manager = getSystemService(NotificationManager::class.java)
        if (acknowledged) {
            state.value = emptyList()
            manager.cancel(NOTIFICATION_ID)
        } else {
            // Sound expires automatically; keep the visual alert (see expireMissed).
            silentSince = SystemClock.elapsedRealtime()
            try { manager.notify(NOTIFICATION_ID, buildNotification(this, ringingNow = false)) }
            catch (e: SecurityException) { Log.w(TAG, "Notification permission revoked", e) }
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopSound()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OrbitAlarm"
        private const val CHANNEL = "orbitino_ringing_v1"
        private const val QUIET_CHANNEL = "orbitino_ringing_quiet_v1"
        private const val NOTIFICATION_ID = 27102
        internal const val FALLBACK_ID = 27103
        private const val EXTRA_LABELS = "labels"
        private const val STOP = "io.github.paolofarina.orbitino.STOP_ALARM"
        private const val RING_LIMIT_MS = 120_000L
        private val state = mutableStateOf<List<String>>(emptyList())
        private val playing = mutableStateOf(false)
        val labels: List<String> get() = state.value
        val ringing: Boolean get() = playing.value

        // How long the on-screen notice stays once nothing is ringing (OLED burn-in, and it covers
        // the eyes). The notification stays until it's dismissed.
        private const val MISSED_NOTICE_MS = 10 * 60_000L
        @Volatile private var silentSince = 0L
        // Stops the sound while the service is still in the foreground: Android 17 ignores volume
        // changes from the background, so the alarm volume has to be put back before it ends
        private var silence: (() -> Unit)? = null

        // Called every second by the app: the notice goes once a conversation starts, or after a while
        fun expireMissed(talking: Boolean) {
            if (ringing || labels.isEmpty()) return
            if (talking || SystemClock.elapsedRealtime() - silentSince > MISSED_NOTICE_MS) state.value = emptyList()
        }

        fun showFallback(labels: List<String>) {
            silentSince = SystemClock.elapsedRealtime()
            state.value = (state.value + labels).takeLast(20)
        }

        fun begin(context: Context, labels: List<String>) {
            ContextCompat.startForegroundService(context, Intent(context, AlarmRingingService::class.java)
                .putStringArrayListExtra(EXTRA_LABELS, ArrayList(labels)))
        }

        fun acknowledge(context: Context) {
            state.value = emptyList()
            silence?.invoke()
            context.stopService(Intent(context, AlarmRingingService::class.java))
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.cancel(NOTIFICATION_ID)
            manager.cancel(FALLBACK_ID)
        }

        private fun buildNotification(context: Context, ringingNow: Boolean): android.app.Notification {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val show = PendingIntent.getActivity(context, NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
            val stop = PendingIntent.getBroadcast(context, NOTIFICATION_ID,
                Intent(context, AlarmStopReceiver::class.java), flags)
            return NotificationCompat.Builder(context, if (ReminderAlarms.appOnScreen) QUIET_CHANNEL else CHANNEL)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(tr("Orbit-ino · Tempo scaduto"))
                .setContentText(labels.joinToString(" · "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(labels.joinToString("\n")))
                .setContentIntent(show)
                .addAction(R.drawable.ic_timer_notification, tr("STOP"), stop)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true)
                .setOngoing(ringingNow)
                .build()
        }
    }
}

class AlarmStopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmRingingService.acknowledge(context)
    }
}
