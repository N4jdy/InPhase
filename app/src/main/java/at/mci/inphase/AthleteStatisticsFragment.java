package at.mci.inphase;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.health.AthleteHistory;
import at.mci.inphase.health.status.CycleInsights;
import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.KebItem;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusCalculator.SeriesPoint;
import at.mci.inphase.health.status.StatusConfig;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.health.status.VitalMetric;
import at.mci.inphase.ui.ProfileChartView;
import at.mci.inphase.ui.TrendChartView;

/**
 * Athlete tab 3: the last four weeks of HRV, resting heart rate, sleep, SRSS and training load,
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

        addSrssProfileCard(history, from, to, config);
        addSrssTrendCard(history, from, to, config);
        addPeriodAndPainCard(history, from, to);
        addCyclePhaseCard(history);
        addCard(R.string.stats_hrv_title, R.string.stats_hrv_hint,
                calculator.vitalSeries(history, VitalMetric.HRV, from, to),
                config.vitalYellow, 0, false, v -> fmt("%.0f ms", v));
        addCard(R.string.stats_rhr_title, R.string.stats_rhr_hint,
                calculator.vitalSeries(history, VitalMetric.RESTING_HR, from, to),
                config.vitalYellow, 0, false, v -> fmt("%.0f bpm", v));
        addCard(R.string.stats_sleep_title, R.string.stats_sleep_hint,
                calculator.vitalSeries(history, VitalMetric.SLEEP, from, to),
                config.vitalYellow, 0, false, AthleteStatisticsFragment::formatSleep);
        addLoadCard(calculator.loadSeries(history, from, to), config);
    }

    private void addCard(@StringRes int title, @StringRes int hint, List<SeriesPoint> series,
                         double bandRelative, double bandAbsolute, boolean bars, TrendChartView.Formatter format) {
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_stat_card, layoutStatCards, false);
        bindCard(card, getString(title), getString(hint), series, bandRelative, bandAbsolute, bars, format);
        layoutStatCards.addView(card);
    }

    private void bindCard(View card, String title, String hint, List<SeriesPoint> series,
                          double bandRelative, double bandAbsolute, boolean bars, TrendChartView.Formatter format) {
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
            chart.setVisibility(View.VISIBLE);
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
            chart.setContentDescription(title + ": " + tvValue.getText() + ", " + tvBaseline.getText());
            tvHint.setText(hint);
        }
    }

    // ---------------------------------------------------------------- SRSS (daily check-in)

    /** Evaluation plot: the latest check-in of the last 4 weeks, each item vs. its own 4-week average. */
    private void addSrssProfileCard(List<DayInput> history, LocalDate from, LocalDate to, StatusConfig config) {
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_profile_card, layoutStatCards, false);
        TextView chip = card.findViewById(R.id.tvProfileChip);
        TextView subtitle = card.findViewById(R.id.tvProfileSubtitle);
        ProfileChartView chart = card.findViewById(R.id.chartProfile);

        Map<KebItem, List<SeriesPoint>> series = new EnumMap<>(KebItem.class);
        for (KebItem item : KebItem.values()) series.put(item, calculator.srssItemSeries(history, item, from, to));

        // Latest day with an answer
        int index = -1;
        int days = series.get(KebItem.PHYSICAL_PERFORMANCE).size();
        for (int i = days - 1; i >= 0 && index < 0; i--) {
            for (KebItem item : KebItem.values()) {
                if (series.get(item).get(i).value != null) {
                    index = i;
                    break;
                }
            }
        }

        if (index < 0) {
            subtitle.setText(R.string.srss_profile_empty);
            chart.setVisibility(View.GONE);
            setChip(chip, StatusLevel.GREY, R.string.stats_chip_no_data);
            View button = card.findViewById(R.id.btnProfileCheckin);
            button.setVisibility(View.VISIBLE);
            button.setOnClickListener(v -> startActivity(new Intent(requireContext(), DailyReadinessActivity.class)));
            layoutStatCards.addView(card);
            return;
        }

        List<ProfileChartView.Row> rows = new ArrayList<>();
        StatusLevel worst = StatusLevel.GREY;
        StringBuilder description = new StringBuilder(getString(R.string.srss_profile_title));
        for (KebItem item : KebItem.values()) {
            SeriesPoint p = series.get(item).get(index);
            rows.add(new ProfileChartView.Row(item.shortLabel, p.value, p.baseline, p.level, item.isRecovery));
            if (p.value != null && p.level.ordinal() > worst.ordinal()) worst = p.level;
            description.append(", ").append(item.shortLabel).append(' ')
                    .append(p.value == null ? "–" : fmt("%.0f", p.value));
        }
        chart.setData(rows, config.kebYellowPoints,
                getString(R.string.srss_recovery_section), getString(R.string.srss_stress_section));
        chart.setContentDescription(description);

        LocalDate date = series.get(KebItem.PHYSICAL_PERFORMANCE).get(index).date;
        subtitle.setText(date.equals(to) ? getString(R.string.srss_profile_today)
                : getString(R.string.srss_profile_last, date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))));
        setChip(chip, worst, chipText(worst));
        layoutStatCards.addView(card);
    }

    private void addPeriodAndPainCard(List<DayInput> history, LocalDate defaultFrom, LocalDate defaultTo) {
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_stat_card, layoutStatCards, false);
        TextView tvTitle = card.findViewById(R.id.tvStatTitle);
        TextView tvValue = card.findViewById(R.id.tvStatValue);
        TextView tvBaseline = card.findViewById(R.id.tvStatBaseline);
        TextView tvChip = card.findViewById(R.id.tvStatChip);
        TextView tvHint = card.findViewById(R.id.tvStatHint);
        TrendChartView chart = card.findViewById(R.id.chartStat);

        tvTitle.setText(R.string.cycle_card_title);
        tvChip.setText(R.string.cycle_card_chip);

        // 1. Latest period start and, from her own cycle length, the expected next one
        CycleInsights.Result cycle = CycleInsights.compute(history);
        LocalDate lastPeriodDate = cycle.lastPeriodStart;

        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ENGLISH);

        if (lastPeriodDate == null) {
            tvValue.setText(R.string.settings_value_missing);
            tvBaseline.setText(R.string.cycle_card_no_data_value);
            addDetailText(card, getString(R.string.cycle_card_no_data));
        } else {
            long daysAgo = java.time.temporal.ChronoUnit.DAYS.between(lastPeriodDate, LocalDate.now());
            LocalDate predictedNext = cycle.expectedNextPeriod();

            tvValue.setText(getResources().getQuantityString(R.plurals.cycle_days_ago, (int) daysAgo, (int) daysAgo));
            tvBaseline.setText(R.string.cycle_card_since_start);
            addDetailText(card, getString(R.string.cycle_card_last_and_next,
                    lastPeriodDate.format(dateFmt), predictedNext.format(dateFmt)));
        }

        // 2. Setup Time Range Filter Chips: "30 Days", "6 Months", "1 Year"
        ChipGroup group = new ChipGroup(requireContext());
        group.setSingleLine(true);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);

        Chip chip30Days = selectorChip(getString(R.string.range_30_days));
        Chip chip6Months = selectorChip(getString(R.string.range_6_months));
        Chip chip1Year = selectorChip(getString(R.string.range_1_year));

        group.addView(chip30Days);
        group.addView(chip6Months);
        group.addView(chip1Year);

        Runnable updatePainChart = () -> {
            LocalDate toDate = LocalDate.now();
            LocalDate fromDate;
            if (chip1Year.isChecked()) {
                fromDate = toDate.minusYears(1);
            } else if (chip6Months.isChecked()) {
                fromDate = toDate.minusMonths(6);
            } else {
                fromDate = toDate.minusDays(29);
            }

            List<SeriesPoint> painSeries = new ArrayList<>();
            double totalPain = 0;
            int painCount = 0;

            for (DayInput d : history) {
                if (d.date.isBefore(fromDate) || d.date.isAfter(toDate)) continue;
                Double painVal = d.physicalPain != null ? d.physicalPain.doubleValue() : null;
                if (painVal != null) {
                    totalPain += painVal;
                    painCount++;
                }
            }

            Double baselinePain = painCount > 0 ? totalPain / painCount : null;

            for (DayInput d : history) {
                if (d.date.isBefore(fromDate) || d.date.isAfter(toDate)) continue;
                Double painVal = d.physicalPain != null ? d.physicalPain.doubleValue() : null;
                StatusLevel level = painVal == null ? StatusLevel.GREY
                        : (painVal <= 1 ? StatusLevel.GREEN : (painVal <= 3 ? StatusLevel.YELLOW : StatusLevel.RED));
                painSeries.add(new StatusCalculator.SeriesPoint(d.date, painVal, baselinePain, level));
            }

            chart.setVisibility(View.VISIBLE);
            chart.setFixedRange(0.0, 6.0);
            chart.setData(painSeries, 0, 1.0, true, v -> String.format(Locale.US, "%.0f", v));
        };

        chip30Days.setOnCheckedChangeListener((btn, checked) -> { if (checked) updatePainChart.run(); });
        chip6Months.setOnCheckedChangeListener((btn, checked) -> { if (checked) updatePainChart.run(); });
        chip1Year.setOnCheckedChangeListener((btn, checked) -> { if (checked) updatePainChart.run(); });

        HorizontalScrollView scroll = new HorizontalScrollView(requireContext());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(group);

        LinearLayout content = (LinearLayout) ((ViewGroup) card).getChildAt(0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(6 * getResources().getDisplayMetrics().density);
        content.addView(scroll, content.indexOfChild(chart), params);

        chip30Days.setChecked(true);
        updatePainChart.run();

        tvHint.setText(R.string.cycle_card_hint);
        layoutStatCards.addView(card);
    }

    /** How recovery, stress and vitals differ between her cycle phases (private, on the device). */
    private void addCyclePhaseCard(List<DayInput> history) {
        CycleInsights.Result cycle = CycleInsights.compute(history);
        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_stat_card, layoutStatCards, false);
        ((TextView) card.findViewById(R.id.tvStatTitle)).setText(R.string.cycle_phase_card_title);
        TextView tvValue = card.findViewById(R.id.tvStatValue);
        TextView tvBaseline = card.findViewById(R.id.tvStatBaseline);
        TextView tvChip = card.findViewById(R.id.tvStatChip);
        TextView tvHint = card.findViewById(R.id.tvStatHint);
        card.findViewById(R.id.chartStat).setVisibility(View.GONE);

        tvChip.setText(R.string.cycle_phase_card_chip);
        tvValue.setText(cycle.currentPhase == null
                ? getString(R.string.settings_value_missing) : cycle.currentPhase.label);
        tvBaseline.setText(cycle.currentPhase == null
                ? R.string.cycle_phase_unknown : R.string.cycle_phase_current);

        List<String> lines = new ArrayList<>();
        CycleInsights.Means all = cycle.overall;
        // A comparison with the overall average only makes sense with at least two phases
        int phasesWithData = 0;
        for (CycleInsights.Means m : cycle.byPhase.values()) {
            if (m.days >= CycleInsights.MIN_DAYS) phasesWithData++;
        }
        boolean compare = phasesWithData >= 2;
        for (CycleInsights.Phase phase : CycleInsights.Phase.values()) {
            CycleInsights.Means m = cycle.byPhase.get(phase);
            if (m == null || m.days < CycleInsights.MIN_DAYS) {
                lines.add(getString(R.string.cycle_phase_line_no_data, phase.label));
                continue;
            }
            List<String> parts = new ArrayList<>();
            if (m.recovery != null && all.recovery != null) {
                parts.add(withDelta(getString(R.string.cycle_phase_recovery, m.recovery), compare, signed(m.recovery - all.recovery, "%.1f")));
            }
            if (m.stress != null && all.stress != null) {
                parts.add(withDelta(getString(R.string.cycle_phase_stress, m.stress), compare, signed(m.stress - all.stress, "%.1f")));
            }
            if (m.hrv != null && all.hrv != null && all.hrv > 0) {
                parts.add(withDelta(getString(R.string.cycle_phase_hrv, m.hrv), compare, signed((m.hrv / all.hrv - 1) * 100, "%.0f") + " %"));
            }
            if (m.restingHr != null && all.restingHr != null) {
                parts.add(withDelta(getString(R.string.cycle_phase_rhr, m.restingHr), compare, signed(m.restingHr - all.restingHr, "%.0f")));
            }
            if (compare && m.sleepMinutes != null && all.sleepMinutes != null) {
                parts.add(getString(R.string.cycle_phase_sleep, signed(m.sleepMinutes - all.sleepMinutes, "%.0f")));
            }
            String values = parts.isEmpty() ? getString(R.string.cycle_phase_no_values) : TextUtils.join(" · ", parts);
            lines.add(getResources().getQuantityString(R.plurals.cycle_phase_line, m.days, phase.label, m.days, values));
        }
        addDetailText(card, TextUtils.join("\n\n", lines));
        tvHint.setText(R.string.cycle_phase_card_hint);
        layoutStatCards.addView(card);
    }

    /** Full-width text below the value row, for details that do not fit next to the number. */
    private void addDetailText(View card, CharSequence text) {
        LinearLayout content = (LinearLayout) ((ViewGroup) card).getChildAt(0);
        View valueRow = (View) card.findViewById(R.id.tvStatValue).getParent();
        TextView detail = new TextView(requireContext());
        detail.setText(text);
        detail.setTextSize(13);
        detail.setTextColor(requireContext().getColor(R.color.text_dark));
        detail.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(6 * getResources().getDisplayMetrics().density);
        content.addView(detail, content.indexOfChild(valueRow) + 1, params);
    }

    private static String withDelta(String value, boolean compare, String delta) {
        return compare ? value + " (" + delta + ")" : value;
    }

    /** "+0.4" / "−0.6" with a real minus sign; "±0" if it rounds to zero. */
    private static String signed(double value, String format) {
        String abs = String.format(Locale.US, format, Math.abs(value));
        if (Double.parseDouble(abs) == 0) return "±" + abs;
        return (value > 0 ? "+" : "\u2212") + abs;
    }

    /** Trend plot: the recovery and stress averages and every single item over the last 4 weeks. */
    private void addSrssTrendCard(List<DayInput> history, LocalDate from, LocalDate to, StatusConfig config) {
        List<String> labels = new ArrayList<>();
        List<List<SeriesPoint>> options = new ArrayList<>();
        labels.add(getString(R.string.srss_trend_recovery_avg));
        options.add(calculator.srssSeries(history, true, from, to));
        labels.add(getString(R.string.srss_trend_stress_avg));
        options.add(calculator.srssSeries(history, false, from, to));
        for (KebItem item : KebItem.values()) {
            labels.add(item.shortLabel);
            options.add(calculator.srssItemSeries(history, item, from, to));
        }

        View card = LayoutInflater.from(requireContext()).inflate(R.layout.item_stat_card, layoutStatCards, false);
        ((TrendChartView) card.findViewById(R.id.chartStat)).setFixedRange(KebItem.MIN, KebItem.MAX);
        String title = getString(R.string.srss_trend_title);
        String hint = getString(R.string.srss_trend_hint);
        TrendChartView.Formatter format = v -> fmt("%.1f", v);

        ChipGroup group = new ChipGroup(requireContext());
        group.setSingleLine(true);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        int checkedId = View.NO_ID;
        for (int i = 0; i < labels.size(); i++) {
            List<SeriesPoint> optionSeries = options.get(i);
            Chip chip = selectorChip(labels.get(i));
            chip.setOnCheckedChangeListener((button, checked) -> {
                if (checked) bindCard(card, title, hint, optionSeries, 0, config.kebYellowPoints, false, format);
            });
            group.addView(chip);
            if (i == 0) checkedId = chip.getId();
        }
        HorizontalScrollView scroll = new HorizontalScrollView(requireContext());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(group);
        LinearLayout content = (LinearLayout) ((ViewGroup) card).getChildAt(0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(6 * getResources().getDisplayMetrics().density);
        content.addView(scroll, 1, params);

        group.check(checkedId);
        layoutStatCards.addView(card);
    }

    /** Checkable chip in the app colours (green when selected). */
    private Chip selectorChip(String label) {
        Chip chip = new Chip(requireContext());
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setCheckedIconVisible(false);
        chip.setChipStrokeWidth(0);
        int[][] states = {{android.R.attr.state_checked}, {}};
        chip.setChipBackgroundColor(new ColorStateList(states, new int[]{
                requireContext().getColor(R.color.forest_green), requireContext().getColor(R.color.pastel_green_light)}));
        chip.setTextColor(new ColorStateList(states, new int[]{
                requireContext().getColor(R.color.white), requireContext().getColor(R.color.text_dark)}));
        return chip;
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
