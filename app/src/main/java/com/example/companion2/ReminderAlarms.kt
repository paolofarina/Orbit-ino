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
import androidx.core.content.edit

// The only source of truth for pending reminders, shared between the activity and the receiver.
// Expiry delegates audio to a short-lived foreground service, without Gemini or microphone access.
internal object ReminderAlarms {
    private const val CHANNEL = "orbitino_timer_alarm_v1"
    private const val EVENT_CHANNEL = "orbitino_calendar_v1"
    private const val EVENT_ID = 27104
    private const val LATE_MS = 3_000L
    private const val REQUEST = 27101
    const val FIRE = "io.github.paolofarina.orbitino.REMINDER_DUE"
    private val current = mutableStateOf<List<ReminderRecord>>(emptyList())
    private var loaded = false
    @Volatile private var lastAlert = -100_000L

    // Whether the eyes are on screen (set by MainActivity). The app then shows its own STOP window,
    // so Android's banner, which looks like the phone's own clock, would only cover it.
    @Volatile var appOnScreen = false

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

    // What happened to the latest alarms (set, delivered, played), kept on the phone and shown in
    // settings: when one doesn't ring, this says which step failed.
    @Synchronized
    fun trace(context: Context, step: String) {
        Log.i("OrbitAlarm", step)
        val time = java.time.LocalTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        val lines = traceLines(context) + "$time  $step"
        prefs(context).edit { putString("alarmTrace", lines.takeLast(12).joinToString("\n")) }
    }

    fun traceLines(context: Context): List<String> =
        (prefs(context).getString("alarmTrace", "") ?: "").lines().filter { it.isNotBlank() }

    fun exactAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || alarms(context).canScheduleExactAlarms()

    private fun channel(context: Context) {
        val manager = notifications(context)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val channel = NotificationChannel(CHANNEL, tr("Timer e promemoria"), NotificationManager.IMPORTANCE_HIGH)
        channel.description = tr("Avviso locale alla scadenza, anche con schermo spento")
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

    // Only what truly stops an alarm from ringing. The ringing service plays without notification
    // permission, so missing notifications are a warning (below), not a reason to refuse.
    fun permissionIssue(context: Context): String? =
        if (exactAllowed(context)) null
        else tr("Autorizza Sveglie e promemoria nelle impostazioni di Orbit-ino prima di impostare il timer.")

    fun warning(context: Context): String? = when {
        notifications(context).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE ->
            tr("Il telefono è in silenzio totale (Non disturbare): l'allarme non si sentirà finché resta attivo.")
        !notificationsAllowed(context) ->
            tr("Le notifiche di Orbit-ino sono disattivate: l'allarme suona, ma STOP si trova soltanto dentro l'app.")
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
        if (!exactAllowed(context)) return false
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
    fun add(context: Context, at: Long, what: String, isTimer: Boolean = false, isEvent: Boolean = false): String? {
        permissionIssue(context)?.let { return it }
        val clean = what.replace("\n", " ").replace("|", "/").trim().ifBlank { "Timer" }.take(500)
        val old = records(context)
        // Already set (e.g. the same calendar event, after the app was reopened): once is enough
        if (old.any { it.at == at && it.what == clean }) return null
        if (!save(context, old + ReminderRecord(at, System.currentTimeMillis(), clean, isTimer, isEvent))) {
            return tr("Non sono riuscito a salvare il timer.")
        }
        if (reschedule(context)) {
            trace(context, tr("Impostato, tra {1} secondi", (at - System.currentTimeMillis()) / 1000))
            return null
        }
        save(context, old)
        reschedule(context)
        return tr("Non sono riuscito a programmare l'allarme di sistema. Verifica le autorizzazioni.")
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

    // Safety net while the app is on screen: if Android dropped or held back the alarm (permission
    // withdrawn, battery manager), ring anyway. Normally the alarm has already been delivered.
    fun deliverIfLate(context: Context) {
        val now = System.currentTimeMillis()
        if (records(context).none { it.at <= now - LATE_MS }) return
        trace(context, tr("Android non ha avvisato in tempo: ci pensa l'app"))
        deliver(context)
    }

    // A calendar event is starting: one notification with its short sound, no ringing
    @SuppressLint("MissingPermission") // notificationsAllowed includes the runtime permission.
    private fun announceEvents(context: Context, events: List<ReminderRecord>) {
        val manager = notifications(context)
        manager.createNotificationChannel(
            NotificationChannel(EVENT_CHANNEL, tr("Eventi del calendario"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("Un breve suono all'inizio di ogni evento")
            }
        )
        if (!notificationsAllowed(context)) {
            AlarmRingingService.showFallback(events.map { it.what })
            return
        }
        events.forEach {
            try {
                manager.notify(it.what, EVENT_ID, NotificationCompat.Builder(context, EVENT_CHANNEL)
                    .setSmallIcon(R.drawable.ic_timer_notification)
                    .setContentTitle(tr("Orbit-ino · Calendario"))
                    .setContentText(it.what)
                    .setCategory(NotificationCompat.CATEGORY_EVENT)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setAutoCancel(true)
                    .setContentIntent(showIntent(context))
                    .build())
            } catch (e: SecurityException) {
                Log.w("OrbitAlarm", "Calendar notification refused", e)
            }
        }
    }

    @SuppressLint("MissingPermission") // notificationsAllowed includes the runtime permission.
    @Synchronized
    fun deliver(context: Context) {
        val old = records(context)
        val due = dueReminders(old, System.currentTimeMillis())
        if (due.isEmpty()) {
            reschedule(context)
            return
        }
        trace(context, tr("Scaduto ({1})", due.size))
        val (events, ringing) = due.partition { it.isEvent }
        if (events.isNotEmpty()) {
            lastAlert = SystemClock.elapsedRealtime()
            announceEvents(context, events)
        }
        if (ringing.isEmpty()) {
            if (save(context, old - due.toSet())) reschedule(context)
            else Log.e("Orbit", "Could not persist event delivery")
            return
        }
        val labels = ringing.map { if (it.what == FOCUS_LABEL) tr("Sessione di concentrazione terminata") else it.what }
        val text = labels.joinToString("\n")
        val title = if (labels.size == 1) tr("Orbit-ino: tempo scaduto") else tr("Orbit-ino: {1} scadenze", labels.size)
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
            fun postFallback() {
                try {
                    if (notificationsAllowed(context)) notifications(context).notify(AlarmRingingService.FALLBACK_ID, notification)
                } catch (e: Exception) {
                    Log.w("OrbitAlarm", "Fallback notification unavailable", e)
                }
            }
            val onScreen = appOnScreen
            if (!onScreen) postFallback()
            try {
                AlarmRingingService.begin(context, labels)
            } catch (e: Exception) {
                Log.e("OrbitAlarm", "Could not start alarm playback service", e)
                trace(context, tr("Suoneria bloccata da Android: {1}", e.javaClass.simpleName))
                if (onScreen) postFallback()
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
        Words.start(context)
        when (intent.action) {
            ReminderAlarms.FIRE -> {
                ReminderAlarms.trace(context, tr("Avviso ricevuto da Android"))
                ReminderAlarms.deliver(context)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" ->
                ReminderAlarms.reschedule(context)
        }
    }
}
