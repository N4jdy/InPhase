package at.mci.inphase;

import at.mci.inphase.health.status.Acwr;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.health.DailyStatus;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.model.Workload;
import at.mci.inphase.model.WorkloadItem;

/**
 * Coach view of one athlete: today's shared status, the overall status of the last 14 days and
 * the rated sessions (RPE). Reads only dailyStatus and workloads, both filtered by the coach's
 * team so the security rules can verify access. Check-ins (readiness) stay private.
 */
public class AthleteDetailActivity extends AppCompatActivity {

    private static final String TAG = "AthleteDetail";
    private static final int HISTORY_DAYS = 14;

    private TextView tvDetailStatusPill, tvDetailStatusText, tvDetailDomains, tvDetailReasons;
    private TextView tvDetailKpiCheckins, tvDetailKpiRpe, tvDetailKpiLoad, tvDetailNoSessions;
    private LinearLayout layoutStatusHistory;

    private WorkloadAdapter workloadAdapter;
    private final List<WorkloadItem> workloadList = new ArrayList<>();

    private FirebaseFirestore db;
    private String athleteId;
    private String athleteName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_athlete_detail);

        db = FirebaseFirestore.getInstance();
        athleteId = getIntent().getStringExtra("athleteId");
        athleteName = getIntent().getStringExtra("athleteName");

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        TextView tvDetailInitials = findViewById(R.id.tvDetailInitials);
        TextView tvAthleteDetailName = findViewById(R.id.tvAthleteDetailName);
        TextView tvDetailSub = findViewById(R.id.tvDetailSub);
        tvDetailStatusPill = findViewById(R.id.tvDetailStatusPill);
        tvDetailStatusText = findViewById(R.id.tvDetailStatusText);
        tvDetailDomains = findViewById(R.id.tvDetailDomains);
        tvDetailReasons = findViewById(R.id.tvDetailReasons);
        tvDetailKpiCheckins = findViewById(R.id.tvDetailKpiCheckins);
        tvDetailKpiRpe = findViewById(R.id.tvDetailKpiRpe);
        tvDetailKpiLoad = findViewById(R.id.tvDetailKpiLoad);
        tvDetailNoSessions = findViewById(R.id.tvDetailNoSessions);
        layoutStatusHistory = findViewById(R.id.layoutStatusHistory);

        if (athleteName != null && !athleteName.isEmpty()) {
            tvAthleteDetailName.setText(athleteName);
            tvDetailInitials.setText(AthleteAdapter.getInitials(athleteName));
        }
        tvDetailSub.setText(R.string.role_athlete_label);

        RecyclerView rvAthleteWorkloads = findViewById(R.id.rvAthleteWorkloads);
        rvAthleteWorkloads.setLayoutManager(new LinearLayoutManager(this));
        workloadAdapter = new WorkloadAdapter(workloadList);
        rvAthleteWorkloads.setAdapter(workloadAdapter);

        renderToday(null);
        renderHistory(new HashMap<>());
        loadAthleteData();
    }

    private void loadAthleteData() {
        FirebaseUser coach = FirebaseAuth.getInstance().getCurrentUser();
        if (athleteId == null || coach == null) return;

        db.collection("users").document(coach.getUid()).get().addOnSuccessListener(coachDoc -> {
            String teamId = coachDoc.getString("teamID");
            if (teamId == null) return;
            loadStatus(teamId);
            loadWorkloads(teamId);
        });
    }

    private void loadStatus(String teamId) {
        db.collection("dailyStatus")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("userID", athleteId)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing()) return;
                    Map<String, DailyStatus> byDate = new HashMap<>();
                    for (DocumentSnapshot doc : snapshot) {
                        DailyStatus status = doc.toObject(DailyStatus.class);
                        if (status != null && status.getDate() != null) byDate.put(status.getDate(), status);
                    }
                    renderToday(byDate.get(LocalDate.now().toString()));
                    renderHistory(byDate);
                })
                .addOnFailureListener(e -> Log.w(TAG, "Could not load daily status", e));
    }

    private void loadWorkloads(String teamId) {
        db.collection("workloads")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("userID", athleteId)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing()) return;
                    List<Workload> workloads = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot) {
                        Workload w = doc.toObject(Workload.class);
                        if (w != null) workloads.add(w);
                    }
                    workloads.sort((a, b) -> Long.compare(b.getSessionDate(), a.getSessionDate()));

                    workloadList.clear();
                    for (Workload w : workloads) workloadList.add(new WorkloadItem(athleteName, w));
                    workloadAdapter.notifyDataSetChanged();
                    tvDetailNoSessions.setVisibility(workloads.isEmpty() ? View.VISIBLE : View.GONE);
                    renderWorkloadKpis(workloads);
                })
                .addOnFailureListener(e -> Log.w(TAG, "Could not load workloads", e));
    }

    // ---------------------------------------------------------------- Rendering

    private void renderToday(@Nullable DailyStatus status) {
        StatusLevel level = status == null ? StatusLevel.GREY : AthleteAdapter.levelOf(status.getOverall());
        tvDetailStatusPill.setText(AthleteAdapter.pillText(level));
        tvDetailStatusPill.setBackgroundTintList(ColorStateList.valueOf(getColor(AthleteAdapter.statusBackground(level))));

        if (status == null) {
            tvDetailStatusText.setText(R.string.status_checkin_pending);
            tvDetailDomains.setText(R.string.detail_no_status);
            tvDetailReasons.setVisibility(View.GONE);
            return;
        }
        boolean unavailable = status.getFlags() != null
                && status.getFlags().contains(at.mci.inphase.health.status.StatusCalculator.FLAG_UNAVAILABLE);
        tvDetailStatusText.setText(unavailable ? R.string.coach_athlete_unavailable
                : level == StatusLevel.GREY ? R.string.coach_status_baseline : AthleteAdapter.statusText(level));
        tvDetailDomains.setText(AthleteAdapter.domainSummary(this, status));

        List<String> lines = new ArrayList<>();
        if (status.getReasons() != null) {
            for (String reason : status.getReasons()) lines.add("• " + reason);
        }
        boolean anyShared = status.getDomains() != null && !status.getDomains().isEmpty();
        tvDetailReasons.setVisibility(anyShared ? View.VISIBLE : View.GONE);
        if (!lines.isEmpty()) {
            tvDetailReasons.setText(TextUtils.join("\n", lines));
        } else if (anyShared) {
            // Either nothing unusual, or the shared domains are colour-only
            tvDetailReasons.setText(level == StatusLevel.GREEN
                    ? R.string.detail_reasons_none : R.string.detail_warning_only);
        }
    }

    /** One dot per day, oldest left; a dot with a ring means no check-in that day. */
    private void renderHistory(Map<String, DailyStatus> byDate) {
        layoutStatusHistory.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        LocalDate today = LocalDate.now();
        int checkins = 0;

        for (int i = HISTORY_DAYS - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            DailyStatus status = byDate.get(date.toString());
            StatusLevel level = status == null ? StatusLevel.GREY : AthleteAdapter.levelOf(status.getOverall());
            boolean checkedIn = status != null && (status.getFlags() == null
                    || !status.getFlags().contains(at.mci.inphase.health.status.StatusCalculator.FLAG_NO_CHECKIN));
            if (checkedIn) checkins++;

            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);

            View dot = new View(this);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(status == null ? Color.TRANSPARENT : AthleteTodayFragment.statusColor(this, level));
            circle.setStroke(Math.round(1.5f * density), AthleteTodayFragment.statusColor(this, level));
            dot.setBackground(circle);
            int size = Math.round(14 * density);
            column.addView(dot, new LinearLayout.LayoutParams(size, size));

            TextView day = new TextView(this);
            day.setText(date.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.ENGLISH));
            day.setTextSize(10);
            day.setTextColor(getColor(date.equals(today) ? R.color.forest_green : R.color.text_light_gray));
            day.setGravity(Gravity.CENTER);
            column.addView(day);

            column.setContentDescription(date + ": " + (status == null ? "no status" : level.key));
            layoutStatusHistory.addView(column, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        tvDetailKpiCheckins.setText(String.format(Locale.ENGLISH, "%d/%d", checkins, HISTORY_DAYS));
    }

    private void renderWorkloadKpis(List<Workload> workloads) {
        LocalDate today = LocalDate.now();
        double rpeSum = 0;
        int rpeCount = 0;
        long load7 = 0;
        for (Workload w : workloads) {
            if (w.getSessionDate() <= 0) continue;
            LocalDate day = Instant.ofEpochMilli(w.getSessionDate()).atZone(ZoneId.systemDefault()).toLocalDate();
            if (!day.isBefore(today.minusDays(27))) {
                rpeSum += w.getRpeScore();
                rpeCount++;
            }
            if (!day.isBefore(today.minusDays(6))) load7 += w.getWorkload();
        }
        tvDetailKpiRpe.setText(rpeCount == 0 ? getString(R.string.settings_value_missing)
                : String.format(Locale.ENGLISH, "%.1f", rpeSum / rpeCount));
        tvDetailKpiLoad.setText(String.format(Locale.ENGLISH, "%d", load7));
        renderAcwr(workloads, today);
    }

    /** Acute:chronic workload ratio from her session ratings (the coach always sees those). */
    private void renderAcwr(List<Workload> workloads, LocalDate today) {
        Map<LocalDate, Double> loadByDay = new HashMap<>();
        LocalDate firstRating = null;
        for (Workload w : workloads) {
            if (w.getSessionDate() <= 0) continue;
            LocalDate day = Instant.ofEpochMilli(w.getSessionDate()).atZone(ZoneId.systemDefault()).toLocalDate();
            loadByDay.merge(day, (double) w.getWorkload(), Double::sum);
            if (firstRating == null || day.isBefore(firstRating)) firstRating = day;
        }
        TextView value = findViewById(R.id.tvDetailAcwrValue);
        TextView zone = findViewById(R.id.tvDetailAcwrZone);
        TextView hint = findViewById(R.id.tvDetailAcwrHint);
        Acwr acwr = Acwr.compute(loadByDay, today, firstRating);
        if (acwr == null) {
            value.setText(R.string.settings_value_missing);
            zone.setVisibility(View.GONE);
            hint.setText(R.string.acwr_not_enough);
            return;
        }
        StatusLevel level;
        int label;
        int explanation;
        switch (acwr.zone) {
            case LOW: level = StatusLevel.GREY; label = R.string.acwr_zone_low; explanation = R.string.acwr_explain_low; break;
            case ELEVATED: level = StatusLevel.YELLOW; label = R.string.acwr_zone_elevated; explanation = R.string.acwr_explain_elevated; break;
            case HIGH: level = StatusLevel.RED; label = R.string.acwr_zone_high; explanation = R.string.acwr_explain_high; break;
            default: level = StatusLevel.GREEN; label = R.string.acwr_zone_optimal; explanation = R.string.acwr_explain_optimal; break;
        }
        value.setText(String.format(Locale.ENGLISH, "%.2f", acwr.ratio));
        zone.setVisibility(View.VISIBLE);
        zone.setText(label);
        zone.setTextColor(AthleteTodayFragment.statusColor(this, level));
        zone.setBackgroundTintList(ColorStateList.valueOf(getColor(AthleteAdapter.statusBackground(level))));
        hint.setText(getString(explanation, Math.round(acwr.acute), Math.round(acwr.chronic)));
    }
}
