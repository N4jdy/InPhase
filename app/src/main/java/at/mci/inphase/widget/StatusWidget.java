package at.mci.inphase.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import com.google.firebase.auth.FirebaseAuth;

import java.time.LocalDate;

import at.mci.inphase.AthleteMainActivity;
import at.mci.inphase.AthleteTodayFragment;
import at.mci.inphase.DailyReadinessActivity;
import at.mci.inphase.MainActivity;
import at.mci.inphase.R;
import at.mci.inphase.health.status.StatusLevel;

/**
 * Home screen widget for athletes: today's status colour and whether the check-in is done.
 * One tap opens the check-in (or the app once it is done). Shows only what the athlete
 * already sees in the app; the values come from the last status calculation on this phone.
 */
public class StatusWidget extends AppWidgetProvider {

    private static final String PREFS = "inphase_widget";
    private static final String KEY_DATE = "date";
    private static final String KEY_LEVEL = "level";
    private static final String KEY_CHECKED_IN = "checked_in";

    /** Called after every status calculation. */
    public static void save(Context context, StatusLevel level, boolean checkedIn) {
        prefs(context).edit()
                .putString(KEY_DATE, LocalDate.now().toString())
                .putString(KEY_LEVEL, level.name())
                .putBoolean(KEY_CHECKED_IN, checkedIn)
                .apply();
        updateAll(context);
    }

    /** On logout or account deletion: nothing of her status stays on the home screen. */
    public static void clear(Context context) {
        prefs(context).edit().clear().apply();
        updateAll(context);
    }

    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, StatusWidget.class));
        if (ids.length == 0) return;
        RemoteViews views = build(context);
        for (int id : ids) manager.updateAppWidget(id, views);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        RemoteViews views = build(context);
        for (int id : appWidgetIds) manager.updateAppWidget(id, views);
    }

    private static RemoteViews build(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_status);
        SharedPreferences prefs = prefs(context);
        boolean loggedIn = FirebaseAuth.getInstance().getCurrentUser() != null;
        boolean today = LocalDate.now().toString().equals(prefs.getString(KEY_DATE, null));

        StatusLevel level = StatusLevel.GREY;
        if (loggedIn && today) {
            try {
                level = StatusLevel.valueOf(prefs.getString(KEY_LEVEL, StatusLevel.GREY.name()));
            } catch (IllegalArgumentException ignored) {
                // Unknown value: grey
            }
        }
        boolean checkedIn = loggedIn && today && prefs.getBoolean(KEY_CHECKED_IN, false);

        views.setInt(R.id.imgWidgetDot, "setColorFilter", AthleteTodayFragment.statusColor(context, level));
        views.setTextViewText(R.id.tvWidgetStatus, context.getString(titleOf(level, loggedIn, today)));
        views.setTextViewText(R.id.tvWidgetCheckin, context.getString(!loggedIn
                ? R.string.widget_sign_in : checkedIn ? R.string.widget_checkin_done : R.string.widget_checkin_missing));

        Class<?> target = !loggedIn ? MainActivity.class
                : checkedIn ? AthleteMainActivity.class : DailyReadinessActivity.class;
        Intent intent = new Intent(context, target).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widgetRoot, pending);
        return views;
    }

    private static int titleOf(StatusLevel level, boolean loggedIn, boolean today) {
        if (!loggedIn) return R.string.widget_title_logged_out;
        if (!today) return R.string.widget_title_open_app;
        switch (level) {
            case GREEN: return R.string.widget_title_green;
            case YELLOW: return R.string.widget_title_yellow;
            case RED: return R.string.widget_title_red;
            default: return R.string.widget_title_grey;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
