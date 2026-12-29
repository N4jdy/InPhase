package at.mci.inphase.health;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.DomainResult;
import at.mci.inphase.health.status.Finding;
import at.mci.inphase.health.status.SharingLevel;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusResult;
import at.mci.inphase.widget.StatusWidget;

/**
 * Computes today's status on the athlete's device and writes dailyStatus/{userID}_{date},
 * the only document the coach reads about her day (filtered by her privacy settings).
 *
 * Called after the check-in, after rating a session, after changing privacy settings and
 * when the Today tab opens.
 */
public final class DailyStatusSync {

    private static final String TAG = "DailyStatusSync";
    private static final int MAX_BATCH = 450;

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

    /**
     * Computes and writes today's status. Completes with null if nobody is logged in.
     * If the privacy settings cannot be read, the athlete still gets her status, but nothing
     * is written for the coach (better no update than one that shares too much).
     */
    public static CompletableFuture<Snapshot> sync(Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return CompletableFuture.completedFuture(null);
        String userId = user.getUid();
        Context appContext = context.getApplicationContext();
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        CompletableFuture<DocumentSnapshot> profile = FirestoreFutures.of(
                db.collection("users").document(userId).get());
        CompletableFuture<Map<Domain, SharingLevel>> sharing = PrivacySettings.load(userId)
                .handle((loaded, error) -> {
                    if (error != null) Log.w(TAG, "Privacy settings not readable, status not shared", error);
                    return error == null ? loaded : null;
                });
        CompletableFuture<List<DayInput>> history = AthleteHistory.load(appContext, userId, AthleteHistory.DEFAULT_DAYS);
        boolean fakeData = AthleteMockData.isFakeForRealAccount(appContext, user.getEmail());

        return CompletableFuture.allOf(profile, sharing, history).thenCompose(ignored -> {
            String teamId = profile.join().getString("teamID");
            StatusResult result = new StatusCalculator().compute(history.join(), LocalDate.now());
            Snapshot snapshot = new Snapshot(result, history.join());
            if (at.mci.inphase.model.User.ROLE_ATHLETE.equals(profile.join().getString("role"))) {
                StatusWidget.save(appContext, result.overall,
                        !result.flags.contains(StatusCalculator.FLAG_NO_CHECKIN));
            }
            Map<Domain, SharingLevel> shared = sharing.join();
            if (teamId == null || shared == null || fakeData) {
                return CompletableFuture.completedFuture(snapshot);
            }

            DailyStatus status = result.toDailyStatus(userId, teamId, shared);
            return FirestoreFutures.of(db.collection("dailyStatus")
                            .document(DailyStatus.documentId(userId, status.getDate()))
                            .set(status))
                    .thenApply(done -> snapshot);
        });
    }

    /**
     * Applies stricter privacy settings to the days already sent to the coach: a domain set to
     * PRIVATE disappears from every earlier dailyStatus, one set to WARNING_ONLY loses its
     * reasons. Nothing is ever added, so loosening a setting only affects new days.
     */
    public static CompletableFuture<Integer> restrictHistory(Context context, Map<Domain, SharingLevel> sharing) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return CompletableFuture.completedFuture(0);
        String userId = user.getUid();
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        CompletableFuture<QuerySnapshot> docs = FirestoreFutures.of(
                db.collection("dailyStatus").whereEqualTo("userID", userId).get());
        CompletableFuture<List<DayInput>> history = AthleteHistory.load(
                context.getApplicationContext(), userId, AthleteHistory.DEFAULT_DAYS);

        return CompletableFuture.allOf(docs, history).thenCompose(ignored -> {
            StatusCalculator calculator = new StatusCalculator();
            List<WriteBatch> batches = new ArrayList<>();
            WriteBatch batch = null;
            int inBatch = 0;
            int changed = 0;

            for (DocumentSnapshot doc : docs.join().getDocuments()) {
                DailyStatus status = doc.toObject(DailyStatus.class);
                if (status == null || status.getDate() == null) continue;
                LocalDate date;
                try {
                    date = LocalDate.parse(status.getDate());
                } catch (Exception e) {
                    continue;
                }
                StatusResult recomputed = calculator.compute(history.join(), date);
                Map<String, String> domains = new HashMap<>(status.getDomains());
                List<String> reasons = new ArrayList<>(status.getReasons());
                if (!restrict(domains, reasons, recomputed, sharing)) continue;

                if (batch == null || inBatch >= MAX_BATCH) {
                    batch = db.batch();
                    batches.add(batch);
                    inBatch = 0;
                }
                batch.update(doc.getReference(), "domains", domains, "reasons", reasons);
                inBatch++;
                changed++;
            }

            List<CompletableFuture<Void>> commits = new ArrayList<>();
            for (WriteBatch b : batches) commits.add(FirestoreFutures.of(b.commit()));
            int total = changed;
            return CompletableFuture.allOf(commits.toArray(new CompletableFuture[0])).thenApply(done -> total);
        });
    }

    /** Removes what [sharing] no longer allows. Returns whether anything was removed. */
    static boolean restrict(Map<String, String> domains, List<String> reasons,
                            @Nullable StatusResult recomputed, Map<Domain, SharingLevel> sharing) {
        boolean changed = false;
        for (Domain domain : Domain.values()) {
            SharingLevel level = sharing.get(domain);
            if (level == null) level = SharingLevel.PRIVATE;
            if (level == SharingLevel.SHARED) continue;

            if (level == SharingLevel.PRIVATE && domains.remove(domain.key) != null) changed = true;

            // Reasons are plain texts: remove those this domain produces for that day
            Set<String> texts = new HashSet<>();
            DomainResult result = recomputed == null ? null : recomputed.domain(domain);
            if (result != null) {
                for (Finding f : result.findings) texts.add(f.text);
            }
            if (reasons.removeAll(texts)) changed = true;
        }
        return changed;
    }
}
