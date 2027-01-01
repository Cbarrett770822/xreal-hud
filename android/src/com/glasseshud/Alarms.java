package com.glasseshud;

import android.app.*;
import android.content.*;
import android.net.Uri;
import java.io.File;
import java.text.DateFormat;
import java.util.Date;
import org.json.JSONObject;

/** Wakes up for the next calendar alert. With the display open the page shows it; otherwise it becomes an Android notification. */
public final class Alarms extends BroadcastReceiver {
    private static final String CHANNEL = "calendar";
    static volatile boolean visible;

    static SafeFile file(Context c) { return new SafeFile(new File(c.getFilesDir(), "calendar.json")); }
    private static SharedPreferences notes(Context c) { return c.getSharedPreferences("alarms", Context.MODE_PRIVATE); }

    @Override public void onReceive(Context c, Intent i) {
        long now = System.currentTimeMillis();
        if (!visible) for (JSONObject e : Due.between(file(c).read(), notes(c).getLong("last", now), now)) show(c, e);
        handled(c, now);
        schedule(c);
    }

    /** Everything up to this moment has been shown. */
    static void handled(Context c, long now) { notes(c).edit().putLong("last", now).commit(); }

    static void schedule(Context c) {
        AlarmManager alarms = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent ring = PendingIntent.getBroadcast(c, 1, new Intent(c, Alarms.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long next = Due.next(file(c).read(), System.currentTimeMillis());
        try {
            // Android's alarm clock kind: the only one that battery saving leaves alone.
            if (next == 0) alarms.cancel(ring); else alarms.setAlarmClock(new AlarmManager.AlarmClockInfo(next, open(c)), ring);
        } catch (RuntimeException e) {
            if (next != 0) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring);
        }
    }

    private static PendingIntent open(Context c) {
        return PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void show(Context c, JSONObject e) {
        try {
            channel(c);
            // The build library is older than notification channels, so this constructor is called by name.
            Notification.Builder b = (Notification.Builder) Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, CHANNEL);
            String when = e.optBoolean("allDay") ? "Today" : DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(e.optLong("at")));
            b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(e.optString("text")).setContentText(when).setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open(c));
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1000 + e.optInt("id"), b.build());
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    /** Creating the channel is also what makes newer Android versions ask whether notifications are allowed. */
    static void channel(Context c) throws ReflectiveOperationException {
        Class<?> kind = Class.forName("android.app.NotificationChannel");
        Object channel = kind.getConstructor(String.class, CharSequence.class, int.class).newInstance(CHANNEL, "Calendar alerts", 4);
        NotificationManager.class.getMethod("createNotificationChannel", kind).invoke(c.getSystemService(Context.NOTIFICATION_SERVICE), channel);
    }

    static boolean allowed(Context c) {
        try { return (Boolean) NotificationManager.class.getMethod("areNotificationsEnabled").invoke(c.getSystemService(Context.NOTIFICATION_SERVICE)); }
        catch (ReflectiveOperationException | RuntimeException e) { return true; }
    }

    static void clear(Context c) { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancelAll(); }
}
