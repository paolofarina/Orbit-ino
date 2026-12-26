package com.example.companion2

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

// The only source of truth for pending reminders, shared between the activity and the receiver.
// Expiry delegates audio to a short-lived foreground service, without Gemini or microphone access.
internal object ReminderAlarms {
    private const val CHANNEL = "orbitino_timer_alarm_v1"
    private const val REQUEST = 27101
    const val FIRE = "io.github.paolofarina.orbitino.REMINDER_DUE"
    private val current = mutableStateOf<List<ReminderRecord>>(emptyList())
    private var loaded = false
    @Volatile private var lastAlert = -100_000L

    private fun prefs(context: Context) =
        context.getSharedPreferences("companion_settings", Context.MODE_PRIVATE)

    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)
    private fun notifications(context: Context) = context.getSystemService(NotificationManager::class.java)

    @Synchronized
    fun records(context: Context): List<ReminderRecord> {
        if (!loaded) {
            current.value = decodeReminders(prefs(context).getString("reminders", "") ?: "")
            loaded = true
        }
        return current.value
    }

    // Persist before acknowledging a timer as set, or removing it after delivery.
    @SuppressLint("ApplySharedPref", "UseKtx") // KTX edit returns Unit; we need the commit result.
    private fun save(context: Context, records: List<ReminderRecord>): Boolean {
        if (!prefs(context).edit().putString("reminders", encodeReminders(records)).commit()) return false
        current.value = records.sortedBy { it.at }
        return true
    }

    fun exactAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || alarms(context).canScheduleExactAlarms()

    private fun channel(context: Context) {
        val manager = notifications(context)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val channel = NotificationChannel(CHANNEL, "Timer e promemoria", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "Avviso locale alla scadenza, anche con schermo spento"
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
        channel.enableVibration(true)
        manager.createNotificationChannel(channel)
    }

    fun notificationsAllowed(context: Context): Boolean {
        channel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = notifications(context)
        val c = manager.getNotificationChannel(CHANNEL)
        return manager.areNotificationsEnabled() && c != null &&
            c.importance >= NotificationManager.IMPORTANCE_DEFAULT
    }

    fun permissionIssue(context: Context): String? = when {
        !exactAllowed(context) -> "Autorizza Sveglie e promemoria nelle impostazioni di Orbit-ino prima di impostare il timer."
        !notificationsAllowed(context) -> "Abilita le notifiche sonore di Timer e promemoria nelle impostazioni di Orbit-ino."
        else -> null
    }

    private fun fireIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, ReminderAlarmReceiver::class.java).setAction(FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun showIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    // Alarm-clock semantics are appropriate for explicit user alarms: unlike inexact work or a
    // regular idle alarm, this is intended to wake the device's CPU at the requested time.
    // The show intent is only a way for the user to open the app, not an automatic activity launch.
    @Synchronized
    fun reschedule(context: Context): Boolean {
        val next = nextReminder(records(context))
        val operation = fireIntent(context)
        if (next == null) {
            alarms(context).cancel(operation)
            return true
        }
        if (!exactAllowed(context) || !notificationsAllowed(context)) return false
        return try {
            val at = maxOf(next.at, System.currentTimeMillis() + 1)
            alarms(context).setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(context)), operation)
            Log.i("OrbitAlarm", "Scheduled exact alarm at $at")
            true
        } catch (e: SecurityException) {
            Log.w("Orbit", "Exact alarm refused", e)
            false
        } catch (e: IllegalArgumentException) {
            Log.w("Orbit", "Alarm scheduling failed", e)
            false
        }
    }

    @Synchronized
    fun add(context: Context, at: Long, what: String, isTimer: Boolean = false): String? {
        permissionIssue(context)?.let { return it }
        val clean = what.replace("\n", " ").replace("|", "/").trim().ifBlank { "Timer" }.take(500)
        val old = records(context)
        if (!save(context, old + ReminderRecord(at, System.currentTimeMillis(), clean, isTimer))) {
            return "Non sono riuscito a salvare il timer."
        }
        if (reschedule(context)) return null
        save(context, old)
        reschedule(context)
        return "Non sono riuscito a programmare l'allarme di sistema. Verifica le autorizzazioni."
    }

    @Synchronized
    fun remove(context: Context, reminder: Pair<Long, String>): Boolean {
        val old = records(context)
        if (!save(context, old.filterNot { it.at == reminder.first && it.what == reminder.second })) return false
        reschedule(context)
        return true
    }

    // The notification may cause some OEMs to light the display. Never treat our own alarm as
    // a request to open the microphone and a conversation.
    fun justAlerted(): Boolean = SystemClock.elapsedRealtime() - lastAlert in 0L..12000L

    @SuppressLint("MissingPermission") // notificationsAllowed includes the runtime permission.
    @Synchronized
    fun deliver(context: Context) {
        val old = records(context)
        val due = dueReminders(old, System.currentTimeMillis())
        if (due.isEmpty()) {
            reschedule(context)
            return
        }
        Log.i("OrbitAlarm", "Exact alarm delivered: ${due.size} due")
        val labels = due.map { if (it.what == FOCUS_LABEL) "Sessione di concentrazione terminata" else it.what }
        val text = labels.joinToString("\n")
        val title = if (labels.size == 1) "Orbit-ino: tempo scaduto" else "Orbit-ino: ${labels.size} scadenze"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText(labels.joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(showIntent(context))
            .build()
        try {
            lastAlert = SystemClock.elapsedRealtime()
            // Post a fallback notification first; the playback service cancels it when it starts.
            try {
                if (notificationsAllowed(context)) notifications(context).notify(AlarmRingingService.FALLBACK_ID, notification)
            } catch (e: Exception) {
                Log.w("OrbitAlarm", "Fallback notification unavailable", e)
            }
            try {
                AlarmRingingService.begin(context, labels)
            } catch (e: Exception) {
                Log.e("OrbitAlarm", "Could not start alarm playback service", e)
                AlarmRingingService.showFallback(labels)
            }
            if (save(context, old - due.toSet())) reschedule(context)
            else Log.e("Orbit", "Could not persist alarm delivery")
        } catch (e: SecurityException) {
            Log.w("Orbit", "Alarm notification refused", e)
        }
    }
}

// Explicit, non-exported receiver. Re-arm the next stored deadline after boot or APK update.
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderAlarms.FIRE -> ReminderAlarms.deliver(context)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" ->
                ReminderAlarms.reschedule(context)
        }
    }
}
