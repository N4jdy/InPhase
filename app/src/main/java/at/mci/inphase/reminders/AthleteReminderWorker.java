package at.mci.inphase.reminders;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import at.mci.inphase.AthleteMainActivity;
import at.mci.inphase.DailyReadinessActivity;
import at.mci.inphase.R;
import at.mci.inphase.WeeklyCheckinActivity;
import at.mci.inphase.model.User;
import at.mci.inphase.model.WeeklyCheckin;

/**
 * Athlete reminders. KIND_CHECKIN: today's SRSS check-in is missing.
 * KIND_RATING: a session of today has already started and is not rated yet.
 * KIND_WEEKLY: this week's ARSS questionnaire is missing.
 */
public class AthleteReminderWorker extends Worker {

    static final String KEY_KIND = "kind";
    static final String KIND_CHECKIN = "checkin";
    static final String KIND_RATING = "rating";
    static final String KIND_WEEKLY = "weekly";

    private static final String TAG = "AthleteReminder";

    public AthleteReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !Reminders.isEnabled(getApplicationContext())) return Result.success();
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        try {
            DocumentSnapshot profile = Tasks.await(db.collection("users").document(user.getUid()).get());
            if (!User.ROLE_ATHLETE.equals(profile.getString("role"))) return Result.success();

            String kind = getInputData().getString(KEY_KIND);
            if (KIND_RATING.equals(kind)) {
                remindUnratedSessions(db, user.getUid(), profile.getString("teamID"));
            } else if (KIND_WEEKLY.equals(kind)) {
                remindMissingWeekly(db, user.getUid());
            } else {
                remindMissingCheckin(db, user.getUid());
            }
            return Result.success();
        } catch (Exception e) {
            Log.w(TAG, "Reminder check failed", e);
            return Result.success(); // try again at the next regular time, not right away
        }
    }

    private void remindMissingCheckin(FirebaseFirestore db, String userId) throws Exception {
        DocumentSnapshot checkin = Tasks.await(db.collection("readiness")
                .document(userId + "_" + LocalDate.now()).get());
        Object srss = checkin.exists() ? checkin.get("srss") : null;
        if (srss instanceof Map && !((Map<?, ?>) srss).isEmpty()) return; // done

        Context context = getApplicationContext();
        Reminders.notify(context, Reminders.NOTIFICATION_CHECKIN,
                context.getString(R.string.reminder_checkin_title),
                context.getString(R.string.reminder_checkin_text),
                new Intent(context, DailyReadinessActivity.class));
    }

    private void remindMissingWeekly(FirebaseFirestore db, String userId) throws Exception {
        DocumentSnapshot weekly = Tasks.await(db.collection(WeeklyCheckin.COLLECTION)
                .document(WeeklyCheckin.documentId(userId, WeeklyCheckin.weekStart(LocalDate.now()))).get());
        if (weekly.exists()) return; // done

        Context context = getApplicationContext();
        Reminders.notify(context, Reminders.NOTIFICATION_WEEKLY,
                context.getString(R.string.reminder_weekly_title),
                context.getString(R.string.reminder_weekly_text),
                new Intent(context, WeeklyCheckinActivity.class));
    }

    private void remindUnratedSessions(FirebaseFirestore db, String userId, String teamId) throws Exception {
        if (teamId == null) return;
        LocalDate today = LocalDate.now();
        long now = System.currentTimeMillis();
        List<String> titles = new ArrayList<>();

        for (DocumentSnapshot session : Tasks.await(db.collection("trainings").whereEqualTo("teamID", teamId).get())) {
            Long start = session.getLong("dateTime");
            if (start == null || start > now) continue;
            LocalDate day = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate();
            if (!day.equals(today)) continue;
            DocumentSnapshot rating = Tasks.await(db.collection("workloads")
                    .document(session.getId() + "_" + userId).get());
            if (!rating.exists()) {
                String title = session.getString("title");
                titles.add(title == null ? "" : title);
            }
        }
        if (titles.isEmpty()) return;

        Context context = getApplicationContext();
        String text = titles.size() == 1
                ? context.getString(R.string.reminder_rating_text_one, titles.get(0))
                : context.getString(R.string.reminder_rating_text_many, titles.size());
        Reminders.notify(context, Reminders.NOTIFICATION_RATING,
                context.getString(R.string.reminder_rating_title), text,
                new Intent(context, AthleteMainActivity.class));
    }
}
