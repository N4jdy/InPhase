package at.mci.inphase.reminders;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.TimeUnit;

import at.mci.inphase.R;
import at.mci.inphase.model.User;

/**
 * Local reminders, scheduled on the device with WorkManager (no server needed):
 * athletes get one at 09:00 if today's check-in is missing and one at 20:00 if a session of
 * today is not rated yet; coaches get one at 18:00 if no session is planned for tomorrow.
 * Each worker checks Firestore first, so nobody is reminded of something already done.
 */
public final class Reminders {

    public static final String CHANNEL_ID = "reminders";

    static final String WORK_CHECKIN = "reminder_checkin";
    static final String WORK_RATING = "reminder_rating";
    static final String WORK_COACH_PLAN = "reminder_coach_plan";

    static final LocalTime CHECKIN_TIME = LocalTime.of(9, 0);
    static final LocalTime RATING_TIME = LocalTime.of(20, 0);
    static final LocalTime COACH_PLAN_TIME = LocalTime.of(18, 0);

    static final int NOTIFICATION_CHECKIN = 101;
    static final int NOTIFICATION_RATING = 102;
    static final int NOTIFICATION_COACH_PLAN = 103;

    private static final String PREFS = "inphase_reminders";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_PERMISSION_ASKED = "permission_asked";
    private static final String KEY_CHECKIN_HOUR = "checkin_hour";
    private static final String KEY_CHECKIN_MINUTE = "checkin_minute";
    private static final String KEY_RATING_HOUR = "rating_hour";
    private static final String KEY_RATING_MINUTE = "rating_minute";

    private Reminders() {
    }

    // ---------------------------------------------------------------- Settings (per device)

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled, String role) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
        if (enabled) schedule(context, role);
        else cancelAll(context);
    }

    public static LocalTime getCheckinTime(Context context) {
        int hour = prefs(context).getInt(KEY_CHECKIN_HOUR, 9);
        int minute = prefs(context).getInt(KEY_CHECKIN_MINUTE, 0);
        return LocalTime.of(hour, minute);
    }

    public static void setCheckinTime(Context context, int hour, int minute, String role) {
        prefs(context).edit()
                .putInt(KEY_CHECKIN_HOUR, hour)
                .putInt(KEY_CHECKIN_MINUTE, minute)
                .apply();
        if (isEnabled(context)) {
            reschedule(context, role);
        }
    }

    public static LocalTime getRatingTime(Context context) {
        int hour = prefs(context).getInt(KEY_RATING_HOUR, 20);
        int minute = prefs(context).getInt(KEY_RATING_MINUTE, 0);
        return LocalTime.of(hour, minute);
    }

    public static void setRatingTime(Context context, int hour, int minute, String role) {
        prefs(context).edit()
                .putInt(KEY_RATING_HOUR, hour)
                .putInt(KEY_RATING_MINUTE, minute)
                .apply();
        if (isEnabled(context)) {
            reschedule(context, role);
        }
    }

    public static void reschedule(Context context, String role) {
        if (!isEnabled(context)) return;
        createChannel(context);
        WorkManager wm = WorkManager.getInstance(context);
        if (User.ROLE_ATHLETE.equals(role) || role == null) {
            enqueueDailyReplace(wm, WORK_CHECKIN, getCheckinTime(context), AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_CHECKIN).build());
            enqueueDailyReplace(wm, WORK_RATING, getRatingTime(context), AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_RATING).build());
        }
    }

    private static void enqueueDailyReplace(WorkManager wm, String name, LocalTime time,
                                             Class<? extends androidx.work.ListenableWorker> worker, Data input) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(worker, 1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(time, LocalDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
                .setInputData(input)
                .build();
        wm.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.REPLACE, request);
    }

    /** True once the app has asked for the notification permission (only asked once automatically). */
    public static boolean permissionAsked(Context context) {
        return prefs(context).getBoolean(KEY_PERMISSION_ASKED, false);
    }

    public static void setPermissionAsked(Context context) {
        prefs(context).edit().putBoolean(KEY_PERMISSION_ASKED, true).apply();
    }

    public static boolean needsPermission(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- Scheduling

    /** Called when the main screen of a role opens; existing schedules are kept. */
    public static void schedule(Context context, String role) {
        if (!isEnabled(context)) return;
        createChannel(context);
        WorkManager wm = WorkManager.getInstance(context);
        if (User.ROLE_COACH.equals(role)) {
            wm.cancelUniqueWork(WORK_CHECKIN);
            wm.cancelUniqueWork(WORK_RATING);
            enqueueDaily(wm, WORK_COACH_PLAN, COACH_PLAN_TIME, CoachReminderWorker.class, Data.EMPTY);
        } else if (User.ROLE_ATHLETE.equals(role)) {
            wm.cancelUniqueWork(WORK_COACH_PLAN);
            enqueueDaily(wm, WORK_CHECKIN, getCheckinTime(context), AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_CHECKIN).build());
            enqueueDaily(wm, WORK_RATING, getRatingTime(context), AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_RATING).build());
        }
    }

    /**
     * Runs all reminder checks once right now (developer tools in debug builds). Each worker
     * checks the role itself, so only the reminders for the logged-in role can appear.
     */
    public static void runChecksNow(Context context) {
        createChannel(context);
        WorkManager wm = WorkManager.getInstance(context);
        wm.enqueue(new OneTimeWorkRequest.Builder(AthleteReminderWorker.class)
                .setInputData(new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_CHECKIN).build())
                .build());
        wm.enqueue(new OneTimeWorkRequest.Builder(AthleteReminderWorker.class)
                .setInputData(new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_RATING).build())
                .build());
        wm.enqueue(new OneTimeWorkRequest.Builder(CoachReminderWorker.class).build());
    }

    /** On logout or when switched off. */
    public static void cancelAll(Context context) {
        WorkManager wm = WorkManager.getInstance(context);
        wm.cancelUniqueWork(WORK_CHECKIN);
        wm.cancelUniqueWork(WORK_RATING);
        wm.cancelUniqueWork(WORK_COACH_PLAN);
        NotificationManagerCompat.from(context).cancelAll();
    }

    private static void enqueueDaily(WorkManager wm, String name, LocalTime time,
                                     Class<? extends androidx.work.ListenableWorker> worker, Data input) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(worker, 1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(time, LocalDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
                .setInputData(input)
                .build();
        wm.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    /** Time from [now] until the next [time] (today if still ahead, otherwise tomorrow). */
    static Duration delayUntil(LocalTime time, LocalDateTime now) {
        LocalDateTime next = now.toLocalDate().atTime(time);
        if (!next.isAfter(now)) next = next.plusDays(1);
        return Duration.between(now, next);
    }

    // ---------------------------------------------------------------- Notifications

    static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(context.getString(R.string.reminder_channel_description));
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static void notify(Context context, int id, String title, String text, Intent tapIntent) {
        if (needsPermission(context)) return;
        createChannel(context);
        tapIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, id, tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, R.color.forest_green))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true);
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build());
        } catch (SecurityException ignored) {
            // Permission revoked in the meantime
        }
    }
}
