package at.mci.inphase;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.Paint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.health.DailyStatusSync;
import at.mci.inphase.health.HealthConnectManager;
import java.time.format.DateTimeFormatter;
import java.time.LocalTime;
import android.widget.Toast;
import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.DomainResult;
import at.mci.inphase.health.status.Finding;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.health.status.StatusResult;
import at.mci.inphase.model.TrainingSession;


import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import java.util.Comparator;
/**
 * Athlete home screen: recovery card (status from {@link DailyStatusSync}), last night's
 * vitals, the week strip, today's check-in and the sessions to rate.
 */
public class AthleteTodayFragment extends Fragment {

    private static final String TAG = "AthleteToday";
    private static final int PAST_DAYS = 7;

    private TextView tvAthleteGreeting;
    private TextView tvSelectedDateSubtitle;

    // Top card (forecast)
    private MaterialCardView cardPrognosis;
    private TextView tvReadinessStatus;
    private TextView tvReadinessSubtext;
    private CircularProgressIndicator progressReadiness;
    private TextView tvScoreValue;
    private LinearLayout layoutDomainChips;
    private TextView tvStatusReasons;

    // Last night
    private TextView tvLastNightHeader;
    private TextView tvTodayRhr;
    private TextView tvTodayHrv;
    private TextView tvTodaySleep;
    private TextView tvLastNightHint;
    private MaterialButton btnSyncVitals;

    /** Result of the last status sync; null while loading or if it failed. */
    @Nullable
    private DailyStatusSync.Snapshot snapshot;
    private boolean statusLoading;

    // Calendar Strip
    private RecyclerView rvCalendarStrip;
    private Calendar selectedDate;

    // Plan Items
    private MaterialCardView cardDailyCheckin;
    private TextView tvDailyCheckinSubtitle;
    private FrameLayout boxCheckinStatus;
    private TextView tvCheckinCheckmark;

    private LinearLayout layoutTrainingsList;
    private MaterialCardView cardEmptyState;
    private TextView tvYourPlanHeader;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private String currentTeamId;
    /** Incremented per request: answers of an older request (other day) are dropped. */
    private int planRequest;
    private int checkinRequest;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_athlete_today, container, false);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        selectedDate = Calendar.getInstance();

        tvAthleteGreeting = view.findViewById(R.id.tvAthleteGreeting);
        tvSelectedDateSubtitle = view.findViewById(R.id.tvSelectedDateSubtitle);

        cardPrognosis = view.findViewById(R.id.cardPrognosis);
        tvReadinessStatus = view.findViewById(R.id.tvReadinessStatus);
        tvReadinessSubtext = view.findViewById(R.id.tvReadinessSubtext);
        progressReadiness = view.findViewById(R.id.progressReadiness);
        tvScoreValue = view.findViewById(R.id.tvScoreValue);
        layoutDomainChips = view.findViewById(R.id.layoutDomainChips);
        tvStatusReasons = view.findViewById(R.id.tvStatusReasons);

        tvLastNightHeader = view.findViewById(R.id.tvLastNightHeader);
        tvTodayRhr = view.findViewById(R.id.tvTodayRhr);
        tvTodayHrv = view.findViewById(R.id.tvTodayHrv);
        tvTodaySleep = view.findViewById(R.id.tvTodaySleep);
        tvLastNightHint = view.findViewById(R.id.tvLastNightHint);
        btnSyncVitals = view.findViewById(R.id.btnSyncVitals);
        // Today: read Health Connect again. Earlier days: add the values by hand.
        btnSyncVitals.setOnClickListener(v -> {
            LocalDate selected = selectedLocalDate();
            if (selected.isBefore(LocalDate.now())) {
                startActivity(new Intent(requireContext(), VitalsEntryActivity.class)
                        .putExtra(VitalsEntryActivity.EXTRA_DATE, selected.toString()));
            } else {
                syncVitalsNow();
            }
        });
        tvLastNightHint.setOnClickListener(v -> startActivity(new Intent(requireContext(), WearableHelpActivity.class)));

        rvCalendarStrip = view.findViewById(R.id.rvCalendarStrip);

        cardDailyCheckin = view.findViewById(R.id.cardDailyCheckin);
        tvDailyCheckinSubtitle = view.findViewById(R.id.tvDailyCheckinSubtitle);
        boxCheckinStatus = view.findViewById(R.id.boxCheckinStatus);
        tvCheckinCheckmark = view.findViewById(R.id.tvCheckinCheckmark);

        layoutTrainingsList = view.findViewById(R.id.layoutTrainingsList);
        cardEmptyState = view.findViewById(R.id.cardEmptyState);
        tvYourPlanHeader = view.findViewById(R.id.tvYourPlanHeader);

        setupCalendarStrip();

        // The check-in always belongs to today; it can be changed during the day
        cardDailyCheckin.setOnClickListener(v -> {
            LocalDate selected = selectedLocalDate();
            if (selected.isAfter(LocalDate.now())) {
                at.mci.inphase.ui.WarningDialog.showFutureDateWarning(requireContext(), null);
                return;
            }
            if (!isToday(selectedDate)) {
                android.widget.Toast.makeText(requireContext(), R.string.checkin_only_today,
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(getActivity(), DailyReadinessActivity.class);
            startActivity(intent);
        });

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadDashboardData();
        refreshStatus(false);
    }

    /** "Sync" button: reads Health Connect again, e.g. after the watch has synced later. */
    private void syncVitalsNow() {
        if (statusLoading || getContext() == null) return;
        HealthConnectManager hc = new HealthConnectManager(requireContext());
        int available;
        try {
            available = hc.getStatus();
        } catch (Throwable e) {
            available = HealthConnectManager.STATUS_NOT_INSTALLED;
        }
        if (available != HealthConnectManager.STATUS_AVAILABLE) {
            openWearableSettings();
            return;
        }
        btnSyncVitals.setEnabled(false);
        Handler main = new Handler(Looper.getMainLooper());
        hc.getGrantedPermissions().whenComplete((granted, error) -> main.post(() -> {
            if (!isAdded()) return;
            btnSyncVitals.setEnabled(true);
            if (granted == null || !granted.containsAll(HealthConnectManager.READ_PERMISSIONS)) {
                openWearableSettings();
            } else {
                refreshStatus(true);
            }
        }));
    }

    private void openWearableSettings() {
        Toast.makeText(requireContext(), R.string.vitals_sync_connect_first, Toast.LENGTH_LONG).show();
        startActivity(new Intent(requireContext(), WearableSettingsActivity.class));
    }

    /**
     * Recomputes today's status on the device (and updates what the coach sees).
     * Health Connect is read fresh every time; {@code manual} reports the result.
     */
    private void refreshStatus(boolean manual) {
        if (mAuth.getCurrentUser() == null || getContext() == null) return;
        statusLoading = true;
        setSyncButtonBusy(true);
        renderStatus();
        Handler main = new Handler(Looper.getMainLooper());
        DailyStatusSync.sync(requireContext()).whenComplete((result, error) -> main.post(() -> {
            statusLoading = false;
            if (error != null) Log.w(TAG, "Status sync failed", error);
            if (result != null) snapshot = result;
            if (!isAdded()) return;
            setSyncButtonBusy(false);
            renderStatus();
            if (manual) showSyncResult(result);
        }));
    }

    /** After "Sync": confirms the update, or offers the troubleshooting screen if nothing came in. */
    private void showSyncResult(@Nullable DailyStatusSync.Snapshot result) {
        View root = getView();
        if (root == null) return;
        String message;
        boolean offerHelp;
        if (result == null) {
            message = getString(R.string.vitals_sync_failed);
            offerHelp = true;
        } else if (!hasVitals(todayInput(result))) {
            message = getString(R.string.vitals_sync_none_today);
            offerHelp = true;
        } else {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH));
            message = getString(R.string.vitals_synced_at, time);
            offerHelp = false;
        }
        Snackbar bar = Snackbar.make(root, message, offerHelp ? Snackbar.LENGTH_LONG : Snackbar.LENGTH_SHORT);
        if (offerHelp) {
            bar.setAction(R.string.vitals_help_action,
                    v -> startActivity(new Intent(requireContext(), WearableHelpActivity.class)));
        }
        bar.show();
    }

    @Nullable
    private static DayInput todayInput(DailyStatusSync.Snapshot result) {
        LocalDate today = LocalDate.now();
        for (DayInput d : result.history) {
            if (today.equals(d.date)) return d;
        }
        return null;
    }

    private static boolean hasVitals(@Nullable DayInput day) {
        return day != null && (day.restingHr != null || day.hrvRmssd != null || day.sleepMinutes != null);
    }

    private void setSyncButtonBusy(boolean busy) {
        btnSyncVitals.setEnabled(!busy);
        updateSyncButton(busy);
    }

    /** "Sync" for today, "Add" for earlier days (future days: hidden). */
    private void updateSyncButton(boolean busy) {
        if (btnSyncVitals == null) return;
        LocalDate selected = selectedLocalDate();
        LocalDate today = LocalDate.now();
        btnSyncVitals.setVisibility(selected.isAfter(today) ? View.GONE : View.VISIBLE);
        if (selected.isBefore(today)) {
            btnSyncVitals.setText(R.string.vitals_add_past);
            btnSyncVitals.setIconResource(R.drawable.ic_add);
            btnSyncVitals.setEnabled(selected.isAfter(today.minusDays(VitalsEntryActivity.MAX_DAYS_BACK + 1)));
        } else {
            btnSyncVitals.setText(busy ? R.string.vitals_syncing : R.string.vitals_sync_now);
            btnSyncVitals.setIconResource(R.drawable.ic_sync);
        }
    }

    private void setupCalendarStrip() {
        List<Calendar> weekDays = new ArrayList<>();
        Calendar cal = Calendar.getInstance();

        // The last 7 days (sessions can still be rated for a week), today and the next 6 days
        cal.add(Calendar.DAY_OF_MONTH, -PAST_DAYS);
        for (int dayIndex = 0; dayIndex < PAST_DAYS + 7; dayIndex++) {
            Calendar day = (Calendar) cal.clone();
            weekDays.add(day);
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }

        LinearLayoutManager stripLayout = new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false);
        rvCalendarStrip.setLayoutManager(stripLayout);
        // Today first in view, with the day before peeking in from the left
        stripLayout.scrollToPositionWithOffset(PAST_DAYS - 1, 0);
        CalendarStripAdapter calendarAdapter = new CalendarStripAdapter(weekDays, selectedDate, clickedDate -> {
            selectedDate = clickedDate;
            updateDateHeader();
            updatePlanHeader();
            loadDateSpecificData();
            renderStatus();
        });
        rvCalendarStrip.setAdapter(calendarAdapter);

        updateDateHeader();
        updatePlanHeader();
    }

    private void updateDateHeader() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEEE, MMM d", Locale.ENGLISH);
        Calendar today = Calendar.getInstance();
        String formattedToday = sdf.format(today.getTime());
        tvSelectedDateSubtitle.setText(getString(R.string.today_date_format, formattedToday));
    }

    private void updatePlanHeader() {
        if (tvYourPlanHeader == null) return;
        if (isToday(selectedDate)) {
            tvYourPlanHeader.setText(getString(R.string.your_plan_header));
        } else {
            SimpleDateFormat sdf = new SimpleDateFormat("EEEE, dd.MM.", Locale.ENGLISH);
            String formattedDay = sdf.format(selectedDate.getTime());
            tvYourPlanHeader.setText(getString(R.string.your_plan_for_date, formattedDay));
        }
    }

    private boolean isToday(Calendar cal) {
        Calendar today = Calendar.getInstance();
        return cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
               cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR);
    }

    private void loadDashboardData() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();

        db.collection("users").document(userId).get().addOnSuccessListener(doc -> {
            if (!isAdded() || !doc.exists()) return;
            String name = doc.getString("name");
            currentTeamId = doc.getString("teamID");

            if (name != null && !name.isEmpty()) {
                tvAthleteGreeting.setText(getString(R.string.greeting_format, name));
            } else {
                tvAthleteGreeting.setText(getString(R.string.greeting_fallback));
            }

            loadDateSpecificData();
        });
    }

    private void loadDateSpecificData() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();

        checkReadinessForSelectedDate(userId);
        if (currentTeamId != null) {
            loadTrainingsAndRatingsForSelectedDate(currentTeamId, userId);
        }
    }

    private LocalDate selectedLocalDate() {
        return selectedDate.getTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private void checkReadinessForSelectedDate(String userId) {
        LocalDate date = selectedLocalDate();
        LocalDate today = LocalDate.now();
        String readinessDocId = userId + "_" + date;

        int request = ++checkinRequest;
        if (date.isAfter(today)) {
            showCheckinState(false, getString(R.string.checkin_future_sub), false);
            return;
        }
        db.collection("readiness").document(readinessDocId).get().addOnCompleteListener(task -> {
            if (!isAdded() || request != checkinRequest) return;
            boolean exists = task.isSuccessful() && task.getResult() != null && task.getResult().exists();
            boolean isToday = date.equals(today);
            // Today only the new SRSS questionnaire counts (same rule as the status); an entry from
            // the old 1-5 check-in has to be redone, otherwise card and status would contradict
            Object srss = exists ? task.getResult().get("srss") : null;
            boolean hasSrss = srss instanceof Map && !((Map<?, ?>) srss).isEmpty();
            // A day with only vitals added afterwards (VitalsEntryActivity) has no check-in
            boolean vitalsOnly = exists && Boolean.TRUE.equals(task.getResult().getBoolean("vitalsOnly"));
            boolean done = exists && !vitalsOnly && (!isToday || hasSrss);
            String subtitle;
            if (done) subtitle = getString(isToday ? R.string.checkin_done_edit_sub : R.string.checkin_done_past_sub);
            else subtitle = getString(isToday ? R.string.checkin_pending_sub : R.string.checkin_missed_sub);
            showCheckinState(done, subtitle, isToday);
        });
    }

    private void showCheckinState(boolean done, String subtitle, boolean clickable) {
        tvDailyCheckinSubtitle.setText(subtitle);
        // Stays clickable: other days explain why the check-in cannot be opened
        cardDailyCheckin.setAlpha(done || !clickable ? 0.85f : 1.0f);
        boxCheckinStatus.setBackgroundResource(done ? R.drawable.bg_checkbox_done : R.drawable.bg_checkbox_pending);
        tvCheckinCheckmark.setVisibility(done ? View.VISIBLE : View.GONE);
    }

    // ---------------------------------------------------------------- Recovery card

    /** Shows the status for the selected day; past days are recomputed from the same history. */
    private void renderStatus() {
        if (!isAdded()) return;
        LocalDate date = selectedLocalDate();
        LocalDate today = LocalDate.now();
        layoutDomainChips.removeAllViews();
        tvStatusReasons.setVisibility(View.GONE);

        if (date.isAfter(today)) {
            showStatusHeader(StatusLevel.GREY, getString(R.string.status_future_title), getString(R.string.status_future_sub));
            renderLastNight(null, date);
            return;
        }
        if (snapshot == null) {
            showStatusHeader(StatusLevel.GREY,
                    getString(statusLoading ? R.string.status_loading : R.string.prognosis_no_checkin),
                    statusLoading ? "" : getString(R.string.prognosis_no_checkin_sub));
            renderLastNight(null, date);
            return;
        }

        StatusResult status = date.equals(today)
                ? snapshot.today
                : new StatusCalculator().compute(snapshot.history, date);
        boolean noCheckin = status.flags.contains(StatusCalculator.FLAG_NO_CHECKIN);

        String title;
        String sub;
        switch (status.overall) {
            case GREEN:
                title = getString(R.string.prognosis_green);
                sub = getString(R.string.prognosis_green_sub);
                break;
            case YELLOW:
                title = getString(R.string.prognosis_yellow);
                sub = getString(R.string.prognosis_yellow_sub);
                break;
            case RED:
                title = getString(R.string.prognosis_red);
                sub = getString(R.string.prognosis_red_sub);
                break;
            default:
                boolean anyData = false;
                for (DomainResult d : status.domains.values()) anyData |= d.level.hasData();
                if (noCheckin && date.equals(today) && !anyData) {
                    title = getString(R.string.prognosis_no_checkin);
                    sub = getString(R.string.prognosis_no_checkin_sub);
                } else {
                    title = getString(R.string.status_grey_title);
                    sub = getString(R.string.status_grey_sub);
                }
                break;
        }
        if (noCheckin && date.equals(today) && status.overall.hasData()) {
            sub = getString(R.string.status_checkin_missing_sub);
        }
        showStatusHeader(status.overall, title, sub);

        // Domain chips and the reasons behind them (the athlete always sees everything)
        List<String> reasons = new ArrayList<>();
        for (Domain domain : Domain.values()) {
            DomainResult result = status.domain(domain);
            if (result == null) continue;
            layoutDomainChips.addView(domainChip(domain, result.level));
            for (Finding f : result.findings) reasons.add("• " + f.text);
        }
        if (status.overall.hasData()) {
            tvStatusReasons.setVisibility(View.VISIBLE);
            tvStatusReasons.setText(reasons.isEmpty()
                    ? getString(R.string.status_reasons_none)
                    : TextUtils.join("\n", reasons));
        }

        renderLastNight(dayInput(date), date);
    }

    private void showStatusHeader(StatusLevel level, String title, String sub) {
        tvReadinessStatus.setText(title);
        tvReadinessSubtext.setText(sub);
        tvReadinessSubtext.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
        progressReadiness.setProgressCompat(level.hasData() ? 100 : 0, true);
        progressReadiness.setIndicatorColor(statusColor(requireContext(), level));
        tvScoreValue.setText(ringLabel(level));
        int cardColor;
        switch (level) {
            case YELLOW: cardColor = Color.parseColor("#386641"); break;
            case RED: cardColor = Color.parseColor("#4A2E2B"); break;
            default: cardColor = Color.parseColor("#2D6A4F"); break;
        }
        cardPrognosis.setCardBackgroundColor(cardColor);
    }

    private int ringLabel(StatusLevel level) {
        switch (level) {
            case GREEN: return R.string.status_ring_green;
            case YELLOW: return R.string.status_ring_yellow;
            case RED: return R.string.status_ring_red;
            default: return R.string.status_ring_grey;
        }
    }

    /** Colour of a status level, shared with the coach screens and statistics. */
    public static int statusColor(Context context, StatusLevel level) {
        switch (level) {
            case GREEN: return context.getColor(R.color.status_green);
            case YELLOW: return context.getColor(R.color.status_yellow);
            case RED: return context.getColor(R.color.status_red);
            default: return context.getColor(R.color.status_grey);
        }
    }

    private View domainChip(Domain domain, StatusLevel level) {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout chip = new LinearLayout(requireContext());
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackgroundResource(R.drawable.bg_status_chip_dark);
        int padH = (int) (10 * density);
        int padV = (int) (5 * density);
        chip.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd((int) (8 * density));
        chip.setLayoutParams(params);

        View dot = new View(requireContext());
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(statusColor(requireContext(), level));
        dot.setBackground(circle);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams((int) (8 * density), (int) (8 * density));
        dotParams.setMarginEnd((int) (6 * density));
        chip.addView(dot, dotParams);

        TextView label = new TextView(requireContext());
        label.setText(domain.label);
        label.setTextColor(Color.WHITE);
        label.setTextSize(12);
        chip.addView(label);
        chip.setContentDescription(domain.label + ": " + level.key);
        return chip;
    }

    @Nullable
    private DayInput dayInput(LocalDate date) {
        if (snapshot == null) return null;
        for (DayInput d : snapshot.history) {
            if (d.date.equals(date)) return d;
        }
        return null;
    }

    private void renderLastNight(@Nullable DayInput day, LocalDate date) {
        updateSyncButton(statusLoading);
        if (date.equals(LocalDate.now())) {
            tvLastNightHeader.setText(R.string.today_last_night_header);
        } else {
            String weekday = date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            tvLastNightHeader.setText(getString(R.string.today_night_before_format, weekday.toUpperCase(Locale.ENGLISH)));
        }
        String missing = getString(R.string.settings_value_missing);
        boolean any = false;

        if (day != null && day.restingHr != null) {
            tvTodayRhr.setText(getString(R.string.settings_value_rhr_format, Math.round(day.restingHr)));
            any = true;
        } else {
            tvTodayRhr.setText(missing);
        }
        if (day != null && day.hrvRmssd != null) {
            tvTodayHrv.setText(getString(R.string.settings_value_hrv_format, day.hrvRmssd));
            any = true;
        } else {
            tvTodayHrv.setText(missing);
        }
        if (day != null && day.sleepMinutes != null) {
            tvTodaySleep.setText(getString(R.string.settings_value_sleep_format,
                    day.sleepMinutes / 60, day.sleepMinutes % 60));
            any = true;
        } else {
            tvTodaySleep.setText(missing);
        }
        boolean loaded = snapshot != null && !date.isAfter(LocalDate.now());
        tvLastNightHint.setVisibility(loaded && !any ? View.VISIBLE : View.GONE);
    }

    private void loadTrainingsAndRatingsForSelectedDate(String teamId, String userId) {
        int request = ++planRequest;
        Calendar day = (Calendar) selectedDate.clone();
        layoutTrainingsList.removeAllViews();

        db.collection("trainings")
            .whereEqualTo("teamID", teamId)
            .get()
            .addOnSuccessListener(querySnaps -> {
                // Only the latest request may fill the list (no duplicates, no other day)
                if (!isAdded() || request != planRequest) return;
                layoutTrainingsList.removeAllViews();
                List<TrainingSession> matchingSessions = new ArrayList<>();

                for (DocumentSnapshot doc : querySnaps) {
                    TrainingSession session = doc.toObject(TrainingSession.class);
                    if (session != null) {
                        Calendar sessionCal = Calendar.getInstance();
                        sessionCal.setTimeInMillis(session.getDateTime());

                        if (sessionCal.get(Calendar.YEAR) == day.get(Calendar.YEAR) &&
                            sessionCal.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)) {
                            matchingSessions.add(session);
                        }
                    }
                }

                // Sort training sessions chronologically
                matchingSessions.sort(
                        Comparator.comparingLong(TrainingSession::getDateTime)
                );

                if (matchingSessions.isEmpty()) {
                    cardEmptyState.setVisibility(View.VISIBLE);
                } else {
                    cardEmptyState.setVisibility(View.GONE);

                    for (TrainingSession session : matchingSessions) {
                        addSessionCardToPlan(session, userId);
                    }
                }
            });
    }


    private void addSessionCardToPlan(TrainingSession session, String userId) {
        if (getContext() == null) return;

        View cardView = LayoutInflater.from(getContext()).inflate(
                R.layout.item_athlete_plan_training,
                layoutTrainingsList,
                false
        );

        // 1. Connect the training information views
        ImageView imgIcon = cardView.findViewById(R.id.imgPlanTrainingIcon);
        TextView tvTitle = cardView.findViewById(R.id.tvPlanTrainingTitle);
        TextView tvType = cardView.findViewById(R.id.tvPlanTrainingType);
        TextView tvTime = cardView.findViewById(R.id.tvPlanTrainingTime);
        TextView tvNotes = cardView.findViewById(R.id.tvPlanTrainingNotes);

        // 2. Connect the rating section
        LinearLayout layoutRating = cardView.findViewById(R.id.layoutSessionRating);
        TextView tvRatingStatus = cardView.findViewById(R.id.tvSessionRatingStatus);
        MaterialButton btnRateSession = cardView.findViewById(R.id.btnRateSession);

        // 3. Display training information
        tvTitle.setText(session.getTitle());

        String type = session.getSessionType();
        tvType.setText(java.util.Objects.requireNonNullElse(type, ""));

        int iconColor = MonthCalendarAdapter.getTrainingColor(type);
        int iconBgColor = MonthCalendarAdapter.getTrainingBgColor(type);
        int iconRes = getIconForType(type);

        imgIcon.setImageResource(iconRes);
        imgIcon.setImageTintList(ColorStateList.valueOf(iconColor));

        tvType.setBackgroundTintList(ColorStateList.valueOf(iconBgColor));
        tvType.setTextColor(iconColor);

        SimpleDateFormat sdf = new SimpleDateFormat(
                "HH:mm", Locale.getDefault()
        );

        String startTime = sdf.format(new Date(session.getDateTime()));

        if (session.getPlannedDuration() > 0) {

            String endTime = sdf.format(
                    new Date(session.calculateEndTime())
            );

            tvTime.setText(getString(
                    R.string.session_time_range_duration,
                    startTime,
                    endTime,
                    session.getPlannedDuration()
            ));

        } else {
            tvTime.setText(startTime);
        }

        // Display optional training notes
        if (session.getNotes() != null && !session.getNotes().isEmpty()) {
            tvNotes.setVisibility(View.VISIBLE);
            tvNotes.setText(session.getNotes());
        } else {
            tvNotes.setVisibility(View.GONE);
        }

        // 4. Initialize rating section
        layoutRating.setVisibility(View.VISIBLE);
        tvRatingStatus.setText(R.string.session_rating_loading);
        btnRateSession.setVisibility(View.GONE);
        btnRateSession.setEnabled(false);

        layoutTrainingsList.addView(cardView);


// Cancelled sessions remain visible but cannot be rated
        if (session.isCancelled()) {

            int grey = requireContext().getColor(R.color.text_light_gray);
            int red = requireContext().getColor(R.color.error_color);

            // Visually distinguish cancelled sessions
            tvTitle.setPaintFlags(
                    tvTitle.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
            );

            tvTitle.setTextColor(grey);

            imgIcon.setImageTintList(
                    ColorStateList.valueOf(grey)
            );

            tvType.setText(R.string.session_cancelled);

            tvType.setTextColor(red);

            tvType.setBackgroundTintList(
                    ColorStateList.valueOf(
                            requireContext().getColor(R.color.status_red_bg)
                    )
            );

            // Display cancellation information
            String reason = session.getCancellationReason();

            if (reason != null && !reason.trim().isEmpty()) {

                tvRatingStatus.setText(getString(
                        R.string.session_cancelled_status,
                        reason
                ));

            } else {

                tvRatingStatus.setText(
                        R.string.session_cancelled_by_coach
                );
            }

            tvRatingStatus.setTextColor(red);

            btnRateSession.setEnabled(false);
            btnRateSession.setVisibility(View.GONE);

            return;
        }


        // 5. Check whether the session has already been rated
        String workloadId = session.getSessionID() + "_" + userId;

        db.collection("workloads")
                .document(workloadId)
                .get()
                .addOnCompleteListener(task -> {

                    if (!isAdded() || getView() == null ||
                            cardView.getParent() != layoutTrainingsList) {
                        return;
                    }

                    // Database request failed
                    if (!task.isSuccessful() || task.getResult() == null) {
                        tvRatingStatus.setText(
                                R.string.session_rating_load_error
                        );
                        return;
                    }

                    DocumentSnapshot workloadDoc = task.getResult();
                    long now = System.currentTimeMillis();

                    if (workloadDoc.exists()) {

                        // STATE 1: Already rated
                        Long rpe = workloadDoc.getLong("rpeScore");
                        Long duration = workloadDoc.getLong("duration");
                        Long workload = workloadDoc.getLong("workload");

                        if (rpe == null || duration == null || workload == null) {
                            tvRatingStatus.setText(
                                    R.string.session_rating_load_error
                            );
                            return;
                        }

                        tvRatingStatus.setText(getString(
                                R.string.session_rating_summary,
                                rpe,
                                duration,
                                workload
                        ));

                        tvRatingStatus.setTextColor(
                                requireContext().getColor(R.color.forest_green)
                        );

                        btnRateSession.setVisibility(View.GONE);

                    } else if (session.isUpcomingAt(now)) {

                        // STATE 2: Upcoming session
                        if (session.getPlannedDuration() > 0) {
                            tvRatingStatus.setText(R.string.session_rating_upcoming);
                        } else {
                            tvRatingStatus.setText(R.string.session_rating_legacy_upcoming);
                        }

                        btnRateSession.setVisibility(View.GONE);

                    } else if (session.isInProgressAt(now)) {

                        // STATE 3: Session in progress
                        tvRatingStatus.setText(R.string.session_rating_in_progress);

                        tvRatingStatus.setTextColor(
                                requireContext().getColor(R.color.text_light_gray)
                        );

                        btnRateSession.setVisibility(View.GONE);

                    } else if (session.canRateAt(now)) {

                        // STATE 4: Rating pending
                        tvRatingStatus.setText(
                                R.string.session_rating_pending
                        );

                        btnRateSession.setVisibility(View.VISIBLE);
                        btnRateSession.setEnabled(true);

                        btnRateSession.setOnClickListener(v -> {
                            Intent intent = new Intent(
                                    getActivity(),
                                    RateSessionActivity.class
                            );

                            intent.putExtra("sessionId", session.getSessionID());
                            intent.putExtra("trainingTitle", session.getTitle());

                            startActivity(intent);
                        });
                    }
                });
    }


    private int getIconForType(String type) {
        if (type == null) return R.drawable.ic_runner;
        switch (type) {
            case "Match":
                return R.drawable.ic_match;
            case "Gym":
                return R.drawable.ic_gym;
            case "Recovery":
                return R.drawable.ic_heart_pulse;
            case "Run":
            case "Team_Training":
            default:
                return R.drawable.ic_runner;
        }
    }
}
