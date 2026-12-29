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

import at.mci.inphase.CoachMainActivity;
import at.mci.inphase.R;
import at.mci.inphase.model.User;

/** Coach reminder in the evening: nothing is planned for tomorrow yet. */
public class CoachReminderWorker extends Worker {

    private static final String TAG = "CoachReminder";

    public CoachReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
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
            String teamId = profile.getString("teamID");
            if (!User.ROLE_COACH.equals(profile.getString("role")) || teamId == null) return Result.success();

            LocalDate tomorrow = LocalDate.now().plusDays(1);
            for (DocumentSnapshot session : Tasks.await(db.collection("trainings").whereEqualTo("teamID", teamId).get())) {
                Long start = session.getLong("dateTime");
                // A cancelled session does not count as planned
                if (start == null || Boolean.TRUE.equals(session.getBoolean("cancelled"))) continue;
                LocalDate day = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate();
                if (day.equals(tomorrow)) return Result.success(); // something is planned
            }

            Context context = getApplicationContext();
            Reminders.notify(context, Reminders.NOTIFICATION_COACH_PLAN,
                    context.getString(R.string.reminder_coach_title),
                    context.getString(R.string.reminder_coach_text),
                    new Intent(context, CoachMainActivity.class));
            return Result.success();
        } catch (Exception e) {
            Log.w(TAG, "Reminder check failed", e);
            return Result.success();
        }
    }
}
