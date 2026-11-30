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

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.TimeUnit;

import at.mci.inphase.R;
import at.mci.inphase.model.User;

/**
 * Local reminders, scheduled on the device with WorkManager (no server needed):
 * athletes get one at 09:00 if today's check-in is missing and one at 20:00 if a session of
 * today is not rated yet, plus one on Monday at 18:00 if the weekly questionnaire is missing;
 * coaches get one at 18:00 if no session is planned for tomorrow.
 * Each worker checks Firestore first, so nobody is reminded of something already done.
 */
public final class Reminders {

    public static final String CHANNEL_ID = "reminders";

    static final String WORK_CHECKIN = "reminder_checkin";
    static final String WORK_RATING = "reminder_rating";
    static final String WORK_COACH_PLAN = "reminder_coach_plan";
    static final String WORK_WEEKLY = "reminder_weekly";

    static final LocalTime CHECKIN_TIME = LocalTime.of(9, 0);
    static final LocalTime RATING_TIME = LocalTime.of(20, 0);
    static final LocalTime COACH_PLAN_TIME = LocalTime.of(18, 0);
    static final DayOfWeek WEEKLY_DAY = DayOfWeek.MONDAY;
    static final LocalTime WEEKLY_TIME = LocalTime.of(18, 0);

    static final int NOTIFICATION_CHECKIN = 101;
    static final int NOTIFICATION_RATING = 102;
    static final int NOTIFICATION_COACH_PLAN = 103;
    static final int NOTIFICATION_WEEKLY = 104;

    private static final String PREFS = "inphase_reminders";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_PERMISSION_ASKED = "permission_asked";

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
            wm.cancelUniqueWork(WORK_WEEKLY);
            enqueueDaily(wm, WORK_COACH_PLAN, COACH_PLAN_TIME, CoachReminderWorker.class, Data.EMPTY);
        } else if (User.ROLE_ATHLETE.equals(role)) {
            wm.cancelUniqueWork(WORK_COACH_PLAN);
            enqueueDaily(wm, WORK_CHECKIN, CHECKIN_TIME, AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_CHECKIN).build());
            enqueueDaily(wm, WORK_RATING, RATING_TIME, AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_RATING).build());
            enqueue(wm, WORK_WEEKLY, 7, delayUntil(WEEKLY_DAY, WEEKLY_TIME, LocalDateTime.now()),
                    AthleteReminderWorker.class,
                    new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_WEEKLY).build());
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
        wm.enqueue(new OneTimeWorkRequest.Builder(AthleteReminderWorker.class)
                .setInputData(new Data.Builder().putString(AthleteReminderWorker.KEY_KIND, AthleteReminderWorker.KIND_WEEKLY).build())
                .build());
        wm.enqueue(new OneTimeWorkRequest.Builder(CoachReminderWorker.class).build());
    }

    /** On logout or when switched off. */
    public static void cancelAll(Context context) {
        WorkManager wm = WorkManager.getInstance(context);
        wm.cancelUniqueWork(WORK_CHECKIN);
        wm.cancelUniqueWork(WORK_RATING);
        wm.cancelUniqueWork(WORK_COACH_PLAN);
        wm.cancelUniqueWork(WORK_WEEKLY);
        NotificationManagerCompat.from(context).cancelAll();
    }

    private static void enqueueDaily(WorkManager wm, String name, LocalTime time,
                                     Class<? extends androidx.work.ListenableWorker> worker, Data input) {
        enqueue(wm, name, 1, delayUntil(time, LocalDateTime.now()), worker, input);
    }

    private static void enqueue(WorkManager wm, String name, int periodDays, Duration initialDelay,
                                Class<? extends androidx.work.ListenableWorker> worker, Data input) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(worker, periodDays, TimeUnit.DAYS)
                .setInitialDelay(initialDelay.toMillis(), TimeUnit.MILLISECONDS)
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

    /** Time from [now] until the next [day] at [time] (this week if still ahead, otherwise next week). */
    static Duration delayUntil(DayOfWeek day, LocalTime time, LocalDateTime now) {
        LocalDateTime next = now.toLocalDate().with(TemporalAdjusters.nextOrSame(day)).atTime(time);
        if (!next.isAfter(now)) next = next.plusWeeks(1);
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
