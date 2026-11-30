package at.mci.inphase.health.status;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Weekly Acute Recovery and Stress Scale (ARSS; German original: AEB, Akutmaß Erholung und
 * Beanspruchung). Kellmann, M. &amp; Kölling, S. (2019). Recovery and Stress in Sport: A Manual
 * for Testing and Assessment. Routledge.
 *
 * Same eight dimensions as the daily SRSS ({@link KebItem}), each measured with four items on the
 * 0-6 scale. Scale score = mean of its four items. Like the SRSS, a scale is only judged against the
 * athlete's own previous weeks, never against fixed cut-offs. Plain Java for unit tests.
 */
public final class ArssEvaluator {

    public static final int ITEMS_PER_SCALE = 4;
    /** Weeks the personal average is taken from */
    public static final int BASELINE_WEEKS = 4;
    /** Previous weeks needed before a scale gets a colour */
    public static final int MIN_BASELINE_WEEKS = 2;

    private ArssEvaluator() {
    }

    /** One scale this week compared with the athlete's previous weeks. */
    public static final class ScaleResult {
        public final KebItem scale;
        public final double value;
        @Nullable public final Double baseline;
        public final StatusLevel level;

        ScaleResult(KebItem scale, double value, @Nullable Double baseline, StatusLevel level) {
            this.scale = scale;
            this.value = value;
            this.baseline = baseline;
            this.level = level;
        }
    }

    /** Firestore key of one item, e.g. "PHYSICAL_PERFORMANCE_1" (index 1..4). */
    public static String itemKey(KebItem scale, int index) {
        return scale.name() + "_" + index;
    }

    /** Position of an item in the item text array: scales in {@link KebItem} order, 4 items each. */
    public static int itemPosition(KebItem scale, int index) {
        return scale.ordinal() * ITEMS_PER_SCALE + (index - 1);
    }

    /** Mean of the four items per scale; a scale with a missing item is left out. */
    public static Map<KebItem, Double> scaleScores(Map<String, ? extends Number> items) {
        Map<KebItem, Double> scores = new EnumMap<>(KebItem.class);
        if (items == null) return scores;
        for (KebItem scale : KebItem.values()) {
            double sum = 0;
            boolean complete = true;
            for (int i = 1; i <= ITEMS_PER_SCALE; i++) {
                Number value = items.get(itemKey(scale, i));
                if (value == null) {
                    complete = false;
                    break;
                }
                sum += value.doubleValue();
            }
            if (complete) scores.put(scale, sum / ITEMS_PER_SCALE);
        }
        return scores;
    }

    /**
     * Compares this week's scale scores with the mean of up to {@link #BASELINE_WEEKS} previous
     * weeks (newest first). Yellow from [yellowPoints], red from [redPoints] less favourable.
     */
    public static List<ScaleResult> compare(Map<KebItem, Double> current, List<Map<KebItem, Double>> previousWeeks,
                                            double yellowPoints, double redPoints) {
        List<ScaleResult> results = new ArrayList<>();
        for (KebItem scale : KebItem.values()) {
            Double value = current.get(scale);
            if (value == null) continue;

            double sum = 0;
            int n = 0;
            for (int w = 0; w < previousWeeks.size() && w < BASELINE_WEEKS; w++) {
                Double previous = previousWeeks.get(w).get(scale);
                if (previous == null) continue;
                sum += previous;
                n++;
            }
            Double baseline = n >= MIN_BASELINE_WEEKS ? sum / n : null;

            StatusLevel level = StatusLevel.GREY;
            if (baseline != null) {
                double worse = scale.pointsWorse(value, baseline);
                if (worse + 1e-9 >= redPoints) level = StatusLevel.RED;
                else if (worse + 1e-9 >= yellowPoints) level = StatusLevel.YELLOW;
                else level = StatusLevel.GREEN;
            }
            results.add(new ScaleResult(scale, value, baseline, level));
        }
        return results;
    }

    public static List<ScaleResult> compare(Map<KebItem, Double> current, List<Map<KebItem, Double>> previousWeeks) {
        StatusConfig config = StatusConfig.defaults();
        return compare(current, previousWeeks, config.kebYellowPoints, config.kebRedPoints);
    }
}
