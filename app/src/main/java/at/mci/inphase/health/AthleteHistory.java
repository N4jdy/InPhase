package at.mci.inphase.health;

import android.content.Context;

import androidx.annotation.Nullable;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.KebItem;

/**
 * Collects everything the status calculation needs for one athlete, per day:
 * vitals from Health Connect (manual check-in values as fallback), SRSS answers from the
 * check-ins and the daily training load from the session ratings.
 * Runs on the athlete's own device; only she can read her check-ins.
 */
public final class AthleteHistory {

    /** Enough for a 28-day baseline plus up to 1 year of statistics. */
    public static final int DEFAULT_DAYS = 365;

    private AthleteHistory() {
    }

    /** Days from [days - 1] days ago up to today, oldest first. Days without data are included. */
    public static CompletableFuture<List<DayInput>> load(Context context, String userId, int days) {
        LocalDate today = LocalDate.now();
        LocalDate first = today.minusDays(days - 1L);
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        CompletableFuture<QuerySnapshot> checkins = FirestoreFutures.of(
                db.collection("readiness").whereEqualTo("userID", userId).get());
        CompletableFuture<QuerySnapshot> workloads = FirestoreFutures.of(
                db.collection("workloads").whereEqualTo("userID", userId).get());
        CompletableFuture<List<WearableDay>> wearable = readWearable(context, days);

        String userEmail = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser() != null
                ? com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getEmail()
                : null;

        return CompletableFuture.allOf(checkins, workloads, wearable).thenApply(ignored -> {
            Map<LocalDate, DayInput> byDate = new TreeMap<>();
            for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
                byDate.put(d, new DayInput(d));
            }
            applyWearable(byDate, wearable.join());
            applyCheckins(byDate, checkins.join());
            applyWorkloads(byDate, workloads.join(), first);
            List<DayInput> list = new ArrayList<>(byDate.values());
            return AthleteMockData.populateIfMockActive(context, userEmail, list, days);
        });
    }

    /** Wearable data only if Health Connect is available and permitted; otherwise no days. */
    private static CompletableFuture<List<WearableDay>> readWearable(Context context, int days) {
        HealthConnectManager hc = new HealthConnectManager(context);
        if (hc.getStatus() != HealthConnectManager.STATUS_AVAILABLE) {
            return CompletableFuture.completedFuture(Collections.emptyList());
        }
        return hc.getGrantedPermissions()
                .thenCompose(granted -> granted.containsAll(HealthConnectManager.READ_PERMISSIONS)
                        ? hc.readDays(days)
                        : CompletableFuture.completedFuture(Collections.<WearableDay>emptyList()))
                .exceptionally(error -> Collections.emptyList());
    }

    private static void applyWearable(Map<LocalDate, DayInput> byDate, List<WearableDay> days) {
        for (WearableDay w : days) {
            DayInput d = byDate.get(LocalDate.parse(w.getDate()));
            if (d == null) continue;
            d.restingHr = w.getRestingHr();
            d.hrvRmssd = w.getHrvRmssd();
            d.sleepMinutes = w.getSleepMinutes();
        }
    }

    private static void applyCheckins(Map<LocalDate, DayInput> byDate, QuerySnapshot snapshot) {
        for (DocumentSnapshot doc : snapshot.getDocuments()) {
            String date = doc.getString("date");
            DayInput d = date == null ? null : byDate.get(parseDate(date));
            if (d == null) continue;

            Object srss = doc.get("srss");
            if (srss instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) srss).entrySet()) {
                    KebItem item = kebItem(String.valueOf(e.getKey()));
                    if (item != null && e.getValue() instanceof Number) {
                        d.keb.put(item, ((Number) e.getValue()).intValue());
                    }
                }
            }

            String flow = doc.getString("cycleFlow");
            if (flow != null) d.cycleFlow = flow;
            String periodStart = doc.getString("periodStartDate");
            if (periodStart != null) d.periodStartDate = periodStart;
            Long pain = doc.getLong("physicalPain");
            if (pain != null) d.physicalPain = pain.intValue();
            String phase = doc.getString("menstrualCyclePhase");
            if (phase != null) d.cyclePhase = phase;
            String availability = doc.getString("availability");
            if (availability != null) d.availability = availability;

            // Values typed in by hand fill the gaps when there is no wearable data
            Long rhr = doc.getLong("restingHeartRate");
            if (d.restingHr == null && rhr != null && rhr > 0) d.restingHr = rhr.doubleValue();
            Double hrv = doc.getDouble("hrvRmssd");
            if (d.hrvRmssd == null && hrv != null && hrv > 0) d.hrvRmssd = hrv;
            Double sleepHours = doc.getDouble("sleepDurationHours");
            if (d.sleepMinutes == null && sleepHours != null && sleepHours > 0) {
                d.sleepMinutes = (int) Math.round(sleepHours * 60);
            }
        }
    }

    /**
     * Daily load = sum of RPE × minutes. From the first ever rating on, days without a
     * rating count as rest days (0); before that the load is unknown (null).
     */
    private static void applyWorkloads(Map<LocalDate, DayInput> byDate, QuerySnapshot snapshot, LocalDate first) {
        Map<LocalDate, Double> loadByDate = new HashMap<>();
        LocalDate firstRating = null;
        for (DocumentSnapshot doc : snapshot.getDocuments()) {
            Long sessionDate = doc.getLong("sessionDate");
            Long workload = doc.getLong("workload");
            if (sessionDate == null || sessionDate <= 0 || workload == null) continue;
            LocalDate day = Instant.ofEpochMilli(sessionDate).atZone(ZoneId.systemDefault()).toLocalDate();
            loadByDate.merge(day, workload.doubleValue(), Double::sum);
            if (firstRating == null || day.isBefore(firstRating)) firstRating = day;
        }
        if (firstRating == null) return;
        for (DayInput d : byDate.values()) {
            if (d.date.isBefore(firstRating)) continue;
            Double load = loadByDate.get(d.date);
            d.load = load == null ? 0.0 : load;
        }
    }

    @Nullable
    private static LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(date);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private static KebItem kebItem(String name) {
        try {
            return KebItem.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
