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
import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.DomainResult;
import at.mci.inphase.health.status.Finding;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.health.status.StatusResult;
import at.mci.inphase.model.WeeklyCheckin;
import at.mci.inphase.model.TrainingSession;

/**
 * Athlete home screen: recovery card (status from {@link DailyStatusSync}), last night's
 * vitals, the week strip, today's check-in and the sessions to rate.
 */
public class AthleteTodayFragment extends Fragment {

    private static final String TAG = "AthleteToday";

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
    private MaterialCardView cardWeeklyCheckin;
    private TextView tvWeeklyCheckinSubtitle;
    private FrameLayout boxWeeklyStatus;
    private TextView tvWeeklyCheckmark;

    private LinearLayout layoutTrainingsList;
    private LinearLayout layoutRatingsList;
    private MaterialCardView cardEmptyState;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private String currentTeamId;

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

        rvCalendarStrip = view.findViewById(R.id.rvCalendarStrip);

        cardDailyCheckin = view.findViewById(R.id.cardDailyCheckin);
        tvDailyCheckinSubtitle = view.findViewById(R.id.tvDailyCheckinSubtitle);
        boxCheckinStatus = view.findViewById(R.id.boxCheckinStatus);
        tvCheckinCheckmark = view.findViewById(R.id.tvCheckinCheckmark);
        cardWeeklyCheckin = view.findViewById(R.id.cardWeeklyCheckin);
        tvWeeklyCheckinSubtitle = view.findViewById(R.id.tvWeeklyCheckinSubtitle);
        boxWeeklyStatus = view.findViewById(R.id.boxWeeklyStatus);
        tvWeeklyCheckmark = view.findViewById(R.id.tvWeeklyCheckmark);
        cardWeeklyCheckin.setOnClickListener(v ->
                startActivity(new Intent(getActivity(), WeeklyCheckinActivity.class)));

        layoutTrainingsList = view.findViewById(R.id.layoutTrainingsList);
        layoutRatingsList = view.findViewById(R.id.layoutRatingsList);
        cardEmptyState = view.findViewById(R.id.cardEmptyState);

        setupCalendarStrip();

        // The check-in always belongs to today; it can be changed during the day
        cardDailyCheckin.setOnClickListener(v -> {
            if (!isToday(selectedDate)) return;
            Intent intent = new Intent(getActivity(), DailyReadinessActivity.class);
            startActivity(intent);
        });

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadDashboardData();
        refreshStatus();
    }

    /** Recomputes today's status on the device (and updates what the coach sees). */
    private void refreshStatus() {
        if (mAuth.getCurrentUser() == null || getContext() == null) return;
        statusLoading = true;
        renderStatus();
        Handler main = new Handler(Looper.getMainLooper());
        DailyStatusSync.sync(requireContext()).whenComplete((result, error) -> main.post(() -> {
            statusLoading = false;
            if (error != null) Log.w(TAG, "Status sync failed", error);
            if (result != null) snapshot = result;
            if (isAdded()) renderStatus();
        }));
    }

    private void setupCalendarStrip() {
        List<Calendar> weekDays = new ArrayList<>();
        Calendar cal = Calendar.getInstance();

        // Start from Monday of current week
        cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);

        for (int dayIndex = 0; dayIndex < 7; dayIndex++) {
            Calendar day = (Calendar) cal.clone();
            weekDays.add(day);
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }

        rvCalendarStrip.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        CalendarStripAdapter calendarAdapter = new CalendarStripAdapter(weekDays, selectedDate, clickedDate -> {
            selectedDate = clickedDate;
            updateDateHeader();
            loadDateSpecificData();
            renderStatus();
        });
        rvCalendarStrip.setAdapter(calendarAdapter);

        updateDateHeader();
    }

    private void updateDateHeader() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEEE, MMM d", Locale.ENGLISH);
        String formattedDate = sdf.format(selectedDate.getTime());

        if (isToday(selectedDate)) {
            tvSelectedDateSubtitle.setText(getString(R.string.today_date_format, formattedDate));
        } else {
            tvSelectedDateSubtitle.setText(formattedDate);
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
            if (!doc.exists()) return;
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
        checkWeeklyForSelectedDate(userId);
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

        if (date.isAfter(today)) {
            showCheckinState(false, getString(R.string.checkin_future_sub), false);
            return;
        }
        db.collection("readiness").document(readinessDocId).get().addOnCompleteListener(task -> {
            if (!isAdded()) return;
            boolean exists = task.isSuccessful() && task.getResult() != null && task.getResult().exists();
            boolean isToday = date.equals(today);
            // Today only the new SRSS questionnaire counts (same rule as the status); an entry from
            // the old 1-5 check-in has to be redone, otherwise card and status would contradict
            Object srss = exists ? task.getResult().get("srss") : null;
            boolean hasSrss = srss instanceof Map && !((Map<?, ?>) srss).isEmpty();
            boolean done = exists && (!isToday || hasSrss);
            String subtitle;
            if (done) subtitle = getString(isToday ? R.string.checkin_done_edit_sub : R.string.checkin_done_past_sub);
            else subtitle = getString(isToday ? R.string.checkin_pending_sub : R.string.checkin_missed_sub);
            showCheckinState(done, subtitle, isToday);
        });
    }

    /** The weekly questionnaire card is shown on the days of the current week. */
    private void checkWeeklyForSelectedDate(String userId) {
        LocalDate weekStart = WeeklyCheckin.weekStart(LocalDate.now());
        if (!WeeklyCheckin.weekStart(selectedLocalDate()).equals(weekStart)) {
            cardWeeklyCheckin.setVisibility(View.GONE);
            return;
        }
        cardWeeklyCheckin.setVisibility(View.VISIBLE);
        db.collection(WeeklyCheckin.COLLECTION).document(WeeklyCheckin.documentId(userId, weekStart)).get()
                .addOnCompleteListener(task -> {
                    if (!isAdded()) return;
                    boolean done = task.isSuccessful() && task.getResult() != null && task.getResult().exists();
                    tvWeeklyCheckinSubtitle.setText(done ? R.string.arss_card_done : R.string.arss_card_pending);
                    cardWeeklyCheckin.setAlpha(done ? 0.85f : 1.0f);
                    boxWeeklyStatus.setBackgroundResource(done ? R.drawable.bg_checkbox_done : R.drawable.bg_checkbox_pending);
                    tvWeeklyCheckmark.setVisibility(done ? View.VISIBLE : View.GONE);
                });
    }

    private void showCheckinState(boolean done, String subtitle, boolean clickable) {
        tvDailyCheckinSubtitle.setText(subtitle);
        cardDailyCheckin.setClickable(clickable);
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
        layoutTrainingsList.removeAllViews();
        layoutRatingsList.removeAllViews();

        db.collection("trainings")
            .whereEqualTo("teamID", teamId)
            .get()
            .addOnSuccessListener(querySnaps -> {
                List<TrainingSession> matchingSessions = new ArrayList<>();

                for (DocumentSnapshot doc : querySnaps) {
                    TrainingSession session = doc.toObject(TrainingSession.class);
                    if (session != null) {
                        Calendar sessionCal = Calendar.getInstance();
                        sessionCal.setTimeInMillis(session.getDateTime());

                        if (sessionCal.get(Calendar.YEAR) == selectedDate.get(Calendar.YEAR) &&
                            sessionCal.get(Calendar.DAY_OF_YEAR) == selectedDate.get(Calendar.DAY_OF_YEAR)) {
                            matchingSessions.add(session);
                        }
                    }
                }

                if (matchingSessions.isEmpty()) {
                    cardEmptyState.setVisibility(View.VISIBLE);
                } else {
                    cardEmptyState.setVisibility(View.GONE);
                    for (TrainingSession session : matchingSessions) {
                        addTrainingCardToPlan(session);
                        addRatingCardToPlan(session, userId);
                    }
                }
            });
    }

    private void addTrainingCardToPlan(TrainingSession session) {
        if (getContext() == null) return;
        View cardView = LayoutInflater.from(getContext()).inflate(R.layout.item_athlete_plan_training, layoutTrainingsList, false);

        ImageView imgIcon = cardView.findViewById(R.id.imgPlanTrainingIcon);
        TextView tvTitle = cardView.findViewById(R.id.tvPlanTrainingTitle);
        TextView tvType = cardView.findViewById(R.id.tvPlanTrainingType);
        TextView tvTime = cardView.findViewById(R.id.tvPlanTrainingTime);
        TextView tvNotes = cardView.findViewById(R.id.tvPlanTrainingNotes);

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

        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm", Locale.getDefault());
        tvTime.setText(sdf.format(new Date(session.getDateTime())));

        if (session.getNotes() != null && !session.getNotes().isEmpty()) {
            tvNotes.setVisibility(View.VISIBLE);
            tvNotes.setText(session.getNotes());
        } else {
            tvNotes.setVisibility(View.GONE);
        }

        layoutTrainingsList.addView(cardView);
    }

    private void addRatingCardToPlan(TrainingSession session, String userId) {
        if (getContext() == null) return;

        float density = getResources().getDisplayMetrics().density;

        MaterialCardView ratingCard = new MaterialCardView(getContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, (int) (12 * density));
        ratingCard.setLayoutParams(params);
        ratingCard.setRadius(16 * density);
        ratingCard.setCardElevation(2 * density);
        ratingCard.setStrokeColor(Color.parseColor("#D8E2DC"));
        ratingCard.setStrokeWidth((int) density);
        ratingCard.setCardBackgroundColor(Color.WHITE);

        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setPadding((int) (16 * density), (int) (16 * density), (int) (16 * density), (int) (16 * density));
        content.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(getContext());
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams((int) (28 * density), (int) (28 * density));
        icon.setLayoutParams(iconParams);
        icon.setImageResource(android.R.drawable.ic_menu_recent_history);
        icon.setColorFilter(Color.parseColor("#2D6A4F"));

        LinearLayout textLayout = new LinearLayout(getContext());
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        textParams.setMargins((int) (14 * density), 0, 0, 0);
        textLayout.setLayoutParams(textParams);
        textLayout.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(getContext());
        tvTitle.setText(getString(R.string.rate_session_title, session.getTitle()));
        tvTitle.setTextSize(16);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#212529"));

        TextView tvSub = new TextView(getContext());
        tvSub.setText(getString(R.string.rate_pending_sub));
        tvSub.setTextSize(13);
        tvSub.setTextColor(Color.parseColor("#6C757D"));

        textLayout.addView(tvTitle);
        textLayout.addView(tvSub);

        // Uniform 26dp Checkbox Status Box
        FrameLayout boxRatingStatus = new FrameLayout(getContext());
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams((int) (26 * density), (int) (26 * density));
        boxRatingStatus.setLayoutParams(boxParams);
        boxRatingStatus.setBackgroundResource(R.drawable.bg_checkbox_pending);

        TextView tvCheckmark = new TextView(getContext());
        FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        checkParams.gravity = Gravity.CENTER;
        tvCheckmark.setLayoutParams(checkParams);
        tvCheckmark.setText(getString(R.string.checkmark_symbol));
        tvCheckmark.setTextColor(Color.WHITE);
        tvCheckmark.setTextSize(14);
        tvCheckmark.setTypeface(null, android.graphics.Typeface.BOLD);
        tvCheckmark.setVisibility(View.GONE);

        boxRatingStatus.addView(tvCheckmark);

        content.addView(icon);
        content.addView(textLayout);
        content.addView(boxRatingStatus);
        ratingCard.addView(content);

        // Check if workload already exists for this training
        String workloadId = session.getSessionID() + "_" + userId;
        db.collection("workloads").document(workloadId).get().addOnCompleteListener(task -> {
            if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                Long rpe = task.getResult().getLong("rpeScore");
                int rpeVal = rpe != null ? rpe.intValue() : 0;

                ratingCard.setClickable(false);
                ratingCard.setAlpha(0.85f);
                tvSub.setText(getString(R.string.rate_done_sub, rpeVal));

                boxRatingStatus.setBackgroundResource(R.drawable.bg_checkbox_done);
                tvCheckmark.setVisibility(View.VISIBLE);
            } else {
                ratingCard.setAlpha(1.0f);
                ratingCard.setClickable(true);
                tvSub.setText(getString(R.string.rate_pending_sub));

                boxRatingStatus.setBackgroundResource(R.drawable.bg_checkbox_pending);
                tvCheckmark.setVisibility(View.GONE);

                ratingCard.setOnClickListener(v -> {
                    Intent intent = new Intent(getActivity(), RateSessionActivity.class);
                    intent.putExtra("sessionId", session.getSessionID());
                    intent.putExtra("trainingTitle", session.getTitle());
                    startActivity(intent);
                });
            }
        });

        layoutRatingsList.addView(ratingCard);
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
