package at.mci.inphase.health.status;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import at.mci.inphase.model.WeeklyCheckin;

public class ArssEvaluatorTest {

    /** All four items of every scale set to [recovery] or [stress]. */
    private static Map<String, Integer> answers(int recovery, int stress) {
        Map<String, Integer> items = new HashMap<>();
        for (KebItem scale : KebItem.values()) {
            for (int i = 1; i <= ArssEvaluator.ITEMS_PER_SCALE; i++) {
                items.put(ArssEvaluator.itemKey(scale, i), scale.isRecovery ? recovery : stress);
            }
        }
        return items;
    }

    private static Map<KebItem, Double> week(double recovery, double stress) {
        Map<KebItem, Double> scores = new EnumMap<>(KebItem.class);
        for (KebItem scale : KebItem.values()) scores.put(scale, scale.isRecovery ? recovery : stress);
        return scores;
    }

    @Test
    public void itemPositions_coverAll32ItemsInOrder() {
        assertEquals(0, ArssEvaluator.itemPosition(KebItem.PHYSICAL_PERFORMANCE, 1));
        assertEquals(3, ArssEvaluator.itemPosition(KebItem.PHYSICAL_PERFORMANCE, 4));
        assertEquals(31, ArssEvaluator.itemPosition(KebItem.OVERALL_STRESS, 4));
    }

    @Test
    public void scaleScore_isMeanOfItsFourItems() {
        Map<String, Integer> items = answers(4, 2);
        items.put(ArssEvaluator.itemKey(KebItem.MUSCULAR_STRESS, 1), 6); // 6,2,2,2 -> 3.0
        Map<KebItem, Double> scores = ArssEvaluator.scaleScores(items);
        assertEquals(8, scores.size());
        assertEquals(4.0, scores.get(KebItem.OVERALL_RECOVERY), 1e-9);
        assertEquals(3.0, scores.get(KebItem.MUSCULAR_STRESS), 1e-9);
    }

    @Test
    public void incompleteScale_isLeftOut() {
        Map<String, Integer> items = answers(4, 2);
        items.remove(ArssEvaluator.itemKey(KebItem.EMOTIONAL_BALANCE, 3));
        Map<KebItem, Double> scores = ArssEvaluator.scaleScores(items);
        assertFalse(scores.containsKey(KebItem.EMOTIONAL_BALANCE));
        assertEquals(7, scores.size());
    }

    @Test
    public void lessThanTwoPreviousWeeks_isGrey() {
        List<ArssEvaluator.ScaleResult> results =
                ArssEvaluator.compare(week(4, 2), Collections.singletonList(week(4, 2)));
        assertEquals(StatusLevel.GREY, results.get(0).level);
        assertNull(results.get(0).baseline);
    }

    @Test
    public void lowerRecoveryAndHigherStress_areWorse() {
        List<Map<KebItem, Double>> previous = new ArrayList<>();
        for (int i = 0; i < 4; i++) previous.add(week(4, 2));
        Map<KebItem, Double> current = week(2, 3); // recovery 2 points lower, stress 1 point higher

        for (ArssEvaluator.ScaleResult r : ArssEvaluator.compare(current, previous)) {
            assertEquals(r.scale.isRecovery ? 4.0 : 2.0, r.baseline, 1e-9);
            assertEquals(r.scale.isRecovery ? StatusLevel.RED : StatusLevel.YELLOW, r.level);
        }
    }

    @Test
    public void betterThanUsual_staysGreen() {
        List<Map<KebItem, Double>> previous = new ArrayList<>();
        for (int i = 0; i < 3; i++) previous.add(week(3, 3));
        for (ArssEvaluator.ScaleResult r : ArssEvaluator.compare(week(5, 1), previous)) {
            assertEquals(StatusLevel.GREEN, r.level);
        }
    }

    @Test
    public void onlyLastFourWeeksCount() {
        List<Map<KebItem, Double>> previous = new ArrayList<>();
        for (int i = 0; i < 4; i++) previous.add(week(4, 2));
        previous.add(week(0, 6)); // fifth week back is ignored
        ArssEvaluator.ScaleResult r = ArssEvaluator.compare(week(4, 2), previous).get(0);
        assertEquals(4.0, r.baseline, 1e-9);
    }

    @Test
    public void weekStartsOnMonday() {
        assertEquals(LocalDate.of(2026, 11, 30), WeeklyCheckin.weekStart(LocalDate.of(2026, 11, 30))); // Monday
        assertEquals(LocalDate.of(2026, 11, 30), WeeklyCheckin.weekStart(LocalDate.of(2026, 12, 6)));  // Sunday
        assertTrue(WeeklyCheckin.documentId("u1", LocalDate.of(2026, 11, 30)).equals("u1_2026-11-30"));
    }
}
