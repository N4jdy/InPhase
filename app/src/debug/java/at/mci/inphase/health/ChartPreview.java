package at.mci.inphase.health;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import at.mci.inphase.R;
import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.KebItem;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusCalculator.SeriesPoint;
import at.mci.inphase.ui.ProfileChartView;
import at.mci.inphase.ui.TrendChartView;

/**
 * Debug builds only: shows the SRSS charts with made-up answers, so they can be checked
 * without writing test data to Firestore. Nothing is saved.
 */
final class ChartPreview {

    private ChartPreview() {
    }

    static void show(Context context) {
        StatusCalculator calculator = new StatusCalculator();
        LocalDate today = LocalDate.now();
        List<DayInput> history = sampleHistory(today);
        LocalDate from = today.minusDays(27);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * context.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);

        content.addView(title(context, "Profile (sample data, today)"));
        List<ProfileChartView.Row> rows = new ArrayList<>();
        for (KebItem item : KebItem.values()) {
            List<SeriesPoint> s = calculator.srssItemSeries(history, item, today, today);
            SeriesPoint p = s.get(0);
            rows.add(new ProfileChartView.Row(item.shortLabel, p.value, p.baseline, p.level, item.isRecovery));
        }
        ProfileChartView profile = new ProfileChartView(context);
        profile.setData(rows, calculator.config().kebYellowPoints,
                context.getString(R.string.srss_recovery_section), context.getString(R.string.srss_stress_section));
        content.addView(profile, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(title(context, "Trend: Overall recovery"));
        content.addView(chart(context, calculator.srssItemSeries(history, KebItem.OVERALL_RECOVERY, from, today),
                calculator.config().kebYellowPoints));
        content.addView(title(context, "Trend: Stress (avg)"));
        content.addView(chart(context, calculator.srssSeries(history, false, from, today),
                calculator.config().kebYellowPoints));

        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);
        new AlertDialog.Builder(context)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** 40 days: recovery around 4, stress around 2, the last three days clearly worse. */
    private static List<DayInput> sampleHistory(LocalDate today) {
        Random random = new Random(7);
        List<DayInput> days = new ArrayList<>();
        for (int i = 40; i >= 0; i--) {
            DayInput d = new DayInput(today.minusDays(i));
            if (i != 9 && i != 17) { // two days without check-in
                for (KebItem item : KebItem.values()) {
                    int base = item.isRecovery ? 4 : 2;
                    int dip = i <= 2 ? (item.isRecovery ? -1 - item.ordinal() % 2 : 1 + item.ordinal() % 2) : 0;
                    int v = base + dip + random.nextInt(3) - 1;
                    d.keb.put(item, Math.max(KebItem.MIN, Math.min(KebItem.MAX, v)));
                }
            }
            days.add(d);
        }
        return days;
    }

    private static TextView title(Context context, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextColor(context.getColor(R.color.text_dark));
        int pad = Math.round(14 * context.getResources().getDisplayMetrics().density);
        tv.setPadding(0, pad, 0, pad / 2);
        return tv;
    }

    private static TrendChartView chart(Context context, List<SeriesPoint> series, double band) {
        TrendChartView chart = new TrendChartView(context);
        chart.setData(series, 0, band, false, v -> String.format(Locale.ENGLISH, "%.0f", v));
        chart.setFixedRange(KebItem.MIN, KebItem.MAX);
        return chart;
    }
}
