package at.mci.inphase;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Locale;

import at.mci.inphase.health.AthleteHistory;
import at.mci.inphase.health.status.ArssEvaluator;
import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.KebItem;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusCalculator.SeriesPoint;
import at.mci.inphase.health.status.StatusConfig;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.health.status.VitalMetric;
import at.mci.inphase.model.WeeklyCheckin;
import at.mci.inphase.ui.ScaleRows;
import at.mci.inphase.ui.TrendChartView;

/**
 * Athlete tab 3: the last four weeks of HRV, resting heart rate, sleep, SRSS and training load,
 * plus this week's ARSS scales vs. the previous four weeks,
 * each compared with her own 4-week average (same rules as the daily status).
 * Everything is computed on the device from her own data; nothing here is visible to the coach.
 */
public class AthleteStatisticsFragment extends Fragment {

    private static final String TAG = "AthleteStatistics";
    private static final int CHART_DAYS = 28;

    private LinearLayout layoutStatCards;
    private ProgressBar pbStatistics;
    private TextView tvStatisticsError;

    private final StatusCalculator calculator = new StatusCalculator();
    /** Bumped on every render, so a late ARSS answer never lands in a newer list. */
    private int renderGeneration;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_athlete_statistics, container, false);
        layoutStatCards = view.findViewById(R.id.layoutStatCards);
        pbStatistics = view.findViewById(R.id.pbStatistics);
        tvStatisticsError = view.findViewById(R.id.tvStatisticsError);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || getContext() == null) return;
        pbStatistics.setVisibility(layoutStatCards.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        tvStatisticsError.setVisibility(View.GONE);

        Handler main = new Handler(Looper.getMainLooper());
        AthleteHistory.load(requireContext(), user.getUid(), AthleteHistory.DEFAULT_DAYS)
                .whenComplete((history, error) -> main.post(() -> {
                    if (!isAdded()) return;
                    pbStatistics.setVisibility(View.GONE);
                    if (error != null || history == null) {
                        Log.w(TAG, "Could not load history", error);
                        tvStatisticsError.setVisibility(View.VISIBLE);
                        return;
                    }
                    render(history);
                }));
    }

    private void render(List<DayInput> history) {
        layoutStatCards.removeAllViews();
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(CHART_DAYS - 1L);
        StatusConfig config = calculator.config();

        addCard(R.string.stats_hrv_title, R.string.stats_hrv_hint,
                calculator.vitalSeries(history, VitalMetric.HRV, from, to),
                config.vitalYellow, 0, false, v -> fmt("%.0f ms", v));
        addCard(R.string.stats_rhr_title, R.string.stats_rhr_hint,
                calculator.vitalSeries(history, VitalMetric.RESTING_HR, from, to),
                config.vitalYellow, 0, false, v -> fmt("%.0f bpm", v));
        addCard(R.string.stats_sleep_title, R.string.stats_sleep_hint,
                calculator.vitalSeries(history, VitalMetric.SLEEP, from, to),
                config.vitalYellow, 0, false, AthleteStatisticsFragment::formatSleep);
        addCard(R.string.stats_recovery_title, R.string.stats_recovery_hint,
                calculator.srssSeries(history, true, from, to),
                0, config.kebYellowPoints, false, v -> fmt("%.1f", v));
        addCard(R.string.stats_stress_title, R.string.stats_stress_hint,
                calculator.srssSeries(history, false, from, to),
                0, config.kebYellowPoints, false, v -> fmt("%.1f", v));
        addLoadCard(calculator.loadSeries(history, from, to), config);
        loadArssCard(++renderGeneration);
    }

    // ---------------------------------------------------------------- Weekly ARSS

    /** Loads the weekly questionnaires and appends the ARSS card below the daily charts. */
    private void loadArssCard(int generation) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        FirebaseFirestore.getInstance().collection(WeeklyCheckin.COLLECTION)
                .whereEqualTo("userID", user.getUid())
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (!isAdded() || generation != renderGeneration) return;
                    // weekStart -> scale scores, newest week first
                    TreeMap<String, Map<KebItem, Double>> weeks = new TreeMap<>(Collections.reverseOrder());
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        String weekStart = doc.getString("weekStart");
                        Object items = doc.get("items");
                        if (weekStart == null || !(items instanceof Map)) continue;
                        Map<String, Number> answers = new HashMap<>();
                        for (Map.Entry<?, ?> e : ((Map<?, ?>) items).entrySet()) {
                            if (e.getValue() instanceof Number) answers.put(String.valueOf(e.getKey()), (Number) e.getValue());
                        }
                        weeks.put(weekStart, ArssEvaluator.scaleScores(answers));
                    }
                    addArssCard(weeks);
                })
                .addOnFailureListener(e -> Log.w(TAG, "Could not load weekly check-ins", e));
    }

    private void addArssCard(TreeMap<String, Map<KebItem, Double>> weeks) {
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_arss_card, layoutStatCards, false);
        TextView chip = card.findViewById(R.id.tvArssChip);
        LinearLayout rows = card.findViewById(R.id.layoutArssRows);
        TextView hint = card.findViewById(R.id.tvArssHint);

        String thisWeek = WeeklyCheckin.weekStart(LocalDate.now()).toString();
        Map<KebItem, Double> current = weeks.get(thisWeek);
        if (current == null || current.isEmpty()) {
            card.findViewById(R.id.tvArssEmpty).setVisibility(View.VISIBLE);
            View fill = card.findViewById(R.id.btnArssFill);
            fill.setVisibility(View.VISIBLE);
            fill.setOnClickListener(v -> startActivity(new Intent(requireContext(), WeeklyCheckinActivity.class)));
            setChip(chip, StatusLevel.GREY, R.string.stats_chip_no_data);
            layoutStatCards.addView(card);
            return;
        }

        List<Map<KebItem, Double>> previous = new ArrayList<>(weeks.tailMap(thisWeek, false).values());
        List<ArssEvaluator.ScaleResult> results = ArssEvaluator.compare(current, previous);
        StatusLevel worst = StatusLevel.GREY;
        boolean recoveryHeaderDone = false;
        boolean stressHeaderDone = false;
        for (ArssEvaluator.ScaleResult r : results) {
            if (r.scale.isRecovery && !recoveryHeaderDone) {
                ScaleRows.addHeading(rows, getString(R.string.arss_recovery_section), true);
                recoveryHeaderDone = true;
            } else if (!r.scale.isRecovery && !stressHeaderDone) {
                ScaleRows.addHeading(rows, getString(R.string.arss_stress_section), !recoveryHeaderDone);
                stressHeaderDone = true;
            }
            rows.addView(arssRow(rows, r));
            if (r.level.ordinal() > worst.ordinal()) worst = r.level;
        }
        setChip(chip, worst, chipText(worst));
        boolean anyBaseline = false;
        for (ArssEvaluator.ScaleResult r : results) anyBaseline |= r.baseline != null;
        if (!anyBaseline) hint.setText(R.string.arss_stats_no_baseline);
        layoutStatCards.addView(card);
    }

    /** One line: coloured dot, scale name, this week's value and the previous average. */
    private View arssRow(ViewGroup parent, ArssEvaluator.ScaleResult r) {
        int dp = Math.round(getResources().getDisplayMetrics().density);
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 6 * dp, 0, 6 * dp);

        View dot = new View(parent.getContext());
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(AthleteTodayFragment.statusColor(requireContext(), r.level));
        dot.setBackground(circle);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(10 * dp, 10 * dp);
        dotParams.setMarginEnd(10 * dp);
        row.addView(dot, dotParams);

        TextView name = new TextView(parent.getContext());
        name.setText(r.scale.label);
        name.setTextSize(14);
        name.setTextColor(requireContext().getColor(R.color.text_dark));
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(parent.getContext());
        value.setText(getString(R.string.arss_stats_value, r.value));
        value.setTextSize(15);
        value.setTypeface(value.getTypeface(), Typeface.BOLD);
        value.setTextColor(requireContext().getColor(R.color.text_dark));
        row.addView(value);

        TextView avg = new TextView(parent.getContext());
        avg.setText(r.baseline == null ? "" : getString(R.string.arss_stats_vs, r.baseline));
        avg.setTextSize(12);
        avg.setTextColor(requireContext().getColor(R.color.text_light_gray));
        avg.setGravity(Gravity.END);
        avg.setMinWidth(64 * dp);
        row.addView(avg);
        return row;
    }

    private void addCard(@StringRes int title, @StringRes int hint, List<SeriesPoint> series,
                         double bandRelative, double bandAbsolute, boolean bars, TrendChartView.Formatter format) {
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_stat_card, layoutStatCards, false);
        TextView tvTitle = card.findViewById(R.id.tvStatTitle);
        TextView tvValue = card.findViewById(R.id.tvStatValue);
        TextView tvBaseline = card.findViewById(R.id.tvStatBaseline);
        TextView tvChip = card.findViewById(R.id.tvStatChip);
        TextView tvHint = card.findViewById(R.id.tvStatHint);
        TrendChartView chart = card.findViewById(R.id.chartStat);

        tvTitle.setText(title);
        SeriesPoint latest = latestWithValue(series);
        SeriesPoint today = series.get(series.size() - 1);

        if (latest == null) {
            tvValue.setText(R.string.settings_value_missing);
            tvBaseline.setText("");
            setChip(tvChip, StatusLevel.GREY, R.string.stats_chip_no_data);
            chart.setVisibility(View.GONE);
            tvHint.setText(R.string.stats_no_data);
        } else {
            tvValue.setText(format.format(latest.value));
            String baseline = latest.baseline == null
                    ? getString(R.string.stats_baseline_building)
                    : getString(R.string.stats_baseline_format, format.format(latest.baseline));
            if (!latest.date.equals(today.date)) {
                baseline += " · " + getString(R.string.stats_last_value_format,
                        latest.date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)));
            }
            tvBaseline.setText(baseline);
            setChip(tvChip, latest.level, chipText(latest.level));
            chart.setData(series, bandRelative, bandAbsolute, bars, format);
            chart.setContentDescription(getString(title) + ": " + tvValue.getText() + ", " + tvBaseline.getText());
            tvHint.setText(hint);
        }
        layoutStatCards.addView(card);
    }

    /** Load: bars per day, the dashed line is the 28-day daily average; the chip shows the load ratio. */
    private void addLoadCard(List<SeriesPoint> series, StatusConfig config) {
        addCard(R.string.stats_load_title, R.string.stats_load_hint, series, 0, 0, true, v -> fmt("%.0f", v));
        View card = layoutStatCards.getChildAt(layoutStatCards.getChildCount() - 1);
        SeriesPoint today = series.get(series.size() - 1);
        if (today.baseline == null || today.baseline <= 0) return;

        double acute = 0;
        int from = Math.max(0, series.size() - config.loadAcuteDays);
        for (int i = from; i < series.size(); i++) {
            Double v = series.get(i).value;
            if (v != null) acute += v;
        }
        double ratio = (acute / config.loadAcuteDays) / today.baseline;
        TextView tvValue = card.findViewById(R.id.tvStatValue);
        TextView tvBaseline = card.findViewById(R.id.tvStatBaseline);
        TextView tvChip = card.findViewById(R.id.tvStatChip);
        tvValue.setText(fmt("%.2f", ratio));
        tvBaseline.setText(getString(R.string.stats_load_ratio_format, fmt("%.0f", today.baseline)));
        setChip(tvChip, today.level, chipText(today.level));
    }

    @Nullable
    private static SeriesPoint latestWithValue(List<SeriesPoint> series) {
        for (int i = series.size() - 1; i >= 0; i--) {
            if (series.get(i).value != null) return series.get(i);
        }
        return null;
    }

    @StringRes
    private static int chipText(StatusLevel level) {
        switch (level) {
            case GREEN: return R.string.stats_chip_green;
            case YELLOW: return R.string.stats_chip_yellow;
            case RED: return R.string.stats_chip_red;
            default: return R.string.stats_chip_grey;
        }
    }

    private void setChip(TextView chip, StatusLevel level, @StringRes int text) {
        chip.setText(text);
        int bg;
        switch (level) {
            case GREEN: bg = R.color.status_green_bg; break;
            case YELLOW: bg = R.color.status_yellow_bg; break;
            case RED: bg = R.color.status_red_bg; break;
            default: bg = R.color.status_grey_bg; break;
        }
        chip.setBackgroundTintList(ColorStateList.valueOf(requireContext().getColor(bg)));
    }

    private static String fmt(String pattern, double value) {
        return String.format(Locale.ENGLISH, pattern, value);
    }

    private static String formatSleep(double minutes) {
        long m = Math.round(minutes);
        return String.format(Locale.ENGLISH, "%d:%02d h", m / 60, m % 60);
    }
}
