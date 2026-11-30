package at.mci.inphase.health;

import android.content.Context;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.SharingLevel;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusResult;

/**
 * Computes today's status on the athlete's device and writes dailyStatus/{userID}_{date},
 * the only document the coach reads about her day (filtered by her privacy settings).
 *
 * Called after the check-in, after rating a session, after changing privacy settings and
 * when the Today tab opens.
 */
public final class DailyStatusSync {

    private static final String TAG = "DailyStatusSync";

    private DailyStatusSync() {
    }

    /** Result for the athlete herself: today's full status and the history it is based on. */
    public static final class Snapshot {
        public final StatusResult today;
        public final List<DayInput> history;

        Snapshot(StatusResult today, List<DayInput> history) {
            this.today = today;
            this.history = history;
        }
    }

    /** Fire and forget, e.g. after saving a rating. Errors are only logged. */
    public static void refreshToday(Context context) {
        sync(context).exceptionally(error -> {
            Log.w(TAG, "Could not update daily status", error);
            return null;
        });
    }

    /** Computes and writes today's status. Completes with null if nobody is logged in. */
    public static CompletableFuture<Snapshot> sync(Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return CompletableFuture.completedFuture(null);
        String userId = user.getUid();
        Context appContext = context.getApplicationContext();
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        CompletableFuture<DocumentSnapshot> profile = FirestoreFutures.of(
                db.collection("users").document(userId).get());
        CompletableFuture<Map<Domain, SharingLevel>> sharing = PrivacySettings.load(userId);
        CompletableFuture<List<DayInput>> history = AthleteHistory.load(appContext, userId, AthleteHistory.DEFAULT_DAYS);

        return CompletableFuture.allOf(profile, sharing, history).thenCompose(ignored -> {
            String teamId = profile.join().getString("teamID");
            StatusResult result = new StatusCalculator().compute(history.join(), LocalDate.now());
            Snapshot snapshot = new Snapshot(result, history.join());
            if (teamId == null) return CompletableFuture.completedFuture(snapshot);

            DailyStatus status = result.toDailyStatus(userId, teamId, sharing.join());
            return FirestoreFutures.of(db.collection("dailyStatus")
                            .document(DailyStatus.documentId(userId, status.getDate()))
                            .set(status))
                    .thenApply(done -> snapshot);
        });
    }
}
