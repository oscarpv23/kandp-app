package family.kandp.app.care

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import family.kandp.app.KandpApplication
import family.kandp.app.MainActivity
import family.kandp.app.R
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZonedDateTime

/** One notification in the morning when something is due. Made on the phone, so it works offline. */
class Reminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(NotificationManager::class.java)

    var on: Boolean
        get() = prefs.getBoolean("remind_on", true)
        set(v) { prefs.edit().putBoolean("remind_on", v).apply(); schedule() }

    var minuteOfDay: Int
        get() = prefs.getInt("remind_minute", 8 * 60)
        set(v) { prefs.edit().putInt("remind_minute", v).apply(); schedule() }

    val allowed: Boolean get() = manager.areNotificationsEnabled()

    fun schedule() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 1, Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!on) { alarms.cancel(intent); return }
        val at = nextReminder(ZonedDateTime.now(), minuteOfDay).toInstant().toEpochMilli()
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    fun remind(tasks: List<CareTask>, today: LocalDate = LocalDate.now()) {
        if (!on || !allowed) return
        val last = LocalDate.ofEpochDay(prefs.getLong("remind_last", today.toEpochDay() - 1))
        prefs.edit().putLong("remind_last", today.toEpochDay()).apply()
        val (title, text) = reminderFor(tasks, last, today) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Home care reminders", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "Care")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(1, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }

    companion object {
        const val ACTION_REMIND = "family.kandp.app.REMIND"
        private const val CHANNEL = "care"
    }
}

/** The morning alarm; also sets it again after a restart, an app update or a clock change. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = Reminders(context.applicationContext)
        reminders.schedule()
        if (intent.action != Reminders.ACTION_REMIND) return
        val app = context.applicationContext as KandpApplication
        val pending = goAsync()
        app.scope.launch {
            try {
                // Fresh list if the house happens to be reachable; otherwise the saved one.
                withTimeoutOrNull(7_000) { runCatching { app.ha.refreshCareQuietly() } }
                reminders.remind(app.ha.care.value.orEmpty())
            } finally {
                pending.finish()
            }
        }
    }
}
