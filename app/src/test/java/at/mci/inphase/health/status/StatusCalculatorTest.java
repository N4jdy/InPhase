package at.mci.inphase.health.status;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import at.mci.inphase.health.DailyStatus;

public class StatusCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private final StatusCalculator calc = new StatusCalculator();

    // ------------------------------------------------------------ helpers

    /** 40 stable days before today: HRV 60, RHR 50, sleep 450 min, SRSS 4 / 2, load 300. */
    private static List<DayInput> stableHistory() {
        List<DayInput> days = new ArrayList<>();
        for (int i = 40; i >= 0; i--) {
            DayInput d = new DayInput(TODAY.minusDays(i));
            d.hrvRmssd = 60.0;
            d.restingHr = 50.0;
            d.sleepMinutes = 450;
            d.load = 300.0;
            for (KebItem item : KebItem.values()) {
                d.keb.put(item, item.isRecovery ? 4 : 2);
            }
            days.add(d);
        }
        return days;
    }

    private static DayInput day(List<DayInput> days, int daysAgo) {
        LocalDate date = TODAY.minusDays(daysAgo);
        for (DayInput d : days) {
            if (d.date.equals(date)) return d;
        }
        throw new IllegalArgumentException("no day " + date);
    }

    /** Sets today and the two days before to the same HRV value. */
    private static void setLastThreeHrv(List<DayInput> days, double hrv) {
        for (int i = 0; i < 3; i++) day(days, i).hrvRmssd = hrv;
    }

    // ------------------------------------------------------------ baseline

    @Test
    public void stableData_isGreenEverywhere() {
        StatusResult r = calc.compute(stableHistory(), TODAY);
        assertEquals(StatusLevel.GREEN, r.domain(Domain.VITAL).level);
        assertEquals(StatusLevel.GREEN, r.domain(Domain.SUBJECTIVE).level);
        assertEquals(StatusLevel.GREEN, r.domain(Domain.LOAD).level);
        assertEquals(StatusLevel.GREEN, r.overall);
        assertTrue(r.flags.isEmpty());
    }

    @Test
    public void lessThan14DaysOfHistory_isGrey() {
        List<DayInput> days = new ArrayList<>();
        for (int i = 10; i >= 0; i--) {
            DayInput d = new DayInput(TODAY.minusDays(i));
            d.hrvRmssd = 60.0;
            days.add(d);
        }
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.GREY, r.domain(Domain.VITAL).level);
        assertEquals(StatusLevel.GREY, r.overall);
    }

    @Test
    public void baselineIgnoresMissingDays_butNeeds14Values() {
        StatusConfig config = StatusConfig.defaults();
        StatusCalculator c = new StatusCalculator(config);
        List<DayInput> days = stableHistory();
        // remove HRV on every other day of the 28-day window -> exactly 14 values left
        for (int i = 1; i <= 28; i += 2) day(days, i).hrvRmssd = null;
        Map<LocalDate, DayInput> byDate = new java.util.HashMap<>();
        for (DayInput d : days) byDate.put(d.date, d);
        assertEquals(60.0, c.baselineMean(byDate, TODAY, 1, d -> d.hrvRmssd), 1e-9);

        day(days, 2).hrvRmssd = null; // 13 values left
        byDate.clear();
        for (DayInput d : days) byDate.put(d.date, d);
        assertNull(c.baselineMean(byDate, TODAY, 1, d -> d.hrvRmssd));
    }

    // ------------------------------------------------------------ vital thresholds

    @Test
    public void hrv7PercentBelow_isYellow() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 55.8); // -7 %
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.YELLOW, r.domain(Domain.VITAL).level);
        assertEquals(1, r.domain(Domain.VITAL).findings.size());
        assertEquals(StatusLevel.YELLOW, r.overall);
    }

    @Test
    public void hrvExactly10PercentBelow_isRed() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 54.0);
        assertEquals(StatusLevel.RED, calc.compute(days, TODAY).domain(Domain.VITAL).level);
    }

    @Test
    public void hrvExactly5PercentBelow_isYellow() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 57.0);
        assertEquals(StatusLevel.YELLOW, calc.compute(days, TODAY).domain(Domain.VITAL).level);
    }

    @Test
    public void hrvHigherThanUsual_staysGreen() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 80.0);
        assertEquals(StatusLevel.GREEN, calc.compute(days, TODAY).domain(Domain.VITAL).level);
    }

    @Test
    public void restingHrHigherIsWorse_lowerIsFine() {
        List<DayInput> days = stableHistory();
        for (int i = 0; i < 3; i++) day(days, i).restingHr = 56.0; // +12 %
        assertEquals(StatusLevel.RED, calc.compute(days, TODAY).domain(Domain.VITAL).level);

        days = stableHistory();
        for (int i = 0; i < 3; i++) day(days, i).restingHr = 44.0; // -12 %
        assertEquals(StatusLevel.GREEN, calc.compute(days, TODAY).domain(Domain.VITAL).level);
    }

    @Test
    public void shortSleep_isRed() {
        List<DayInput> days = stableHistory();
        for (int i = 0; i < 3; i++) day(days, i).sleepMinutes = 390; // -13 %
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.RED, r.domain(Domain.VITAL).level);
        assertEquals("Sleep duration", r.domain(Domain.VITAL).findings.get(0).label);
    }

    @Test
    public void singleBadDay_isSmoothedByThreeDayAverage() {
        List<DayInput> days = stableHistory();
        day(days, 0).hrvRmssd = 51.0; // -15 % today, 3-day average -5 % -> yellow
        assertEquals(StatusLevel.YELLOW, calc.compute(days, TODAY).domain(Domain.VITAL).level);

        days = stableHistory();
        day(days, 0).hrvRmssd = 54.0; // -10 % today, 3-day average -3.3 %
        assertEquals(StatusLevel.GREEN, calc.compute(days, TODAY).domain(Domain.VITAL).level);
    }

    @Test
    public void vitalTakesWorstMetric() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 57.0);                                 // yellow
        for (int i = 0; i < 3; i++) day(days, i).sleepMinutes = 400; // -11 %, red
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.RED, r.domain(Domain.VITAL).level);
        assertEquals(2, r.domain(Domain.VITAL).findings.size());
    }

    // ------------------------------------------------------------ subjective (SRSS)

    @Test
    public void itemSeries_comparesEachItemWithItsOwnAverage() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.put(KebItem.OVERALL_RECOVERY, 2);   // 2 points below its average of 4
        day(days, 0).keb.put(KebItem.MUSCULAR_STRESS, 3);    // 1 point above its average of 2
        List<StatusCalculator.SeriesPoint> recovery = calc.srssItemSeries(days, KebItem.OVERALL_RECOVERY, TODAY, TODAY);
        List<StatusCalculator.SeriesPoint> stress = calc.srssItemSeries(days, KebItem.MUSCULAR_STRESS, TODAY, TODAY);
        assertEquals(2.0, recovery.get(0).value, 1e-9);
        assertEquals(4.0, recovery.get(0).baseline, 1e-9);
        assertEquals(StatusLevel.RED, recovery.get(0).level);
        assertEquals(StatusLevel.YELLOW, stress.get(0).level);
        assertEquals(StatusLevel.GREEN,
                calc.srssItemSeries(days, KebItem.EMOTIONAL_BALANCE, TODAY, TODAY).get(0).level);
    }

    @Test
    public void oneItemOnePointWorse_staysGreen() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.put(KebItem.OVERALL_RECOVERY, 3);
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.GREEN, r.domain(Domain.SUBJECTIVE).level);
        assertTrue(r.domain(Domain.SUBJECTIVE).findings.isEmpty());
    }

    @Test
    public void twoItemsOnePointWorse_isYellow() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.put(KebItem.OVERALL_RECOVERY, 3);   // recovery: lower is worse
        day(days, 0).keb.put(KebItem.MUSCULAR_STRESS, 3);    // stress: higher is worse
        assertEquals(StatusLevel.YELLOW, calc.compute(days, TODAY).domain(Domain.SUBJECTIVE).level);
    }

    @Test
    public void oneItemTwoPointsWorse_isYellow() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.put(KebItem.OVERALL_STRESS, 4);
        assertEquals(StatusLevel.YELLOW, calc.compute(days, TODAY).domain(Domain.SUBJECTIVE).level);
    }

    @Test
    public void twoItemsTwoPointsWorse_isRed() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.put(KebItem.PHYSICAL_PERFORMANCE, 2);
        day(days, 0).keb.put(KebItem.LACK_OF_ACTIVATION, 4);
        assertEquals(StatusLevel.RED, calc.compute(days, TODAY).domain(Domain.SUBJECTIVE).level);
    }

    @Test
    public void stressItemLower_isNotWorse() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.put(KebItem.MUSCULAR_STRESS, 0);
        day(days, 0).keb.put(KebItem.OVERALL_STRESS, 0);
        assertEquals(StatusLevel.GREEN, calc.compute(days, TODAY).domain(Domain.SUBJECTIVE).level);
    }

    @Test
    public void noCheckinToday_isGreyWithFlag() {
        List<DayInput> days = stableHistory();
        day(days, 0).keb.clear();
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.GREY, r.domain(Domain.SUBJECTIVE).level);
        assertTrue(r.flags.contains(StatusCalculator.FLAG_NO_CHECKIN));
        assertEquals(StatusLevel.GREEN, r.overall); // the other domains still count
    }

    // ------------------------------------------------------------ load

    @Test
    public void loadSpike_yellowAndRed() {
        List<DayInput> days = stableHistory();
        // acute 7 days at 450 -> chronic = (21*300 + 7*450)/28 = 337.5, ratio 1.33
        for (int i = 0; i < 7; i++) day(days, i).load = 450.0;
        assertEquals(StatusLevel.YELLOW, calc.compute(days, TODAY).domain(Domain.LOAD).level);

        days = stableHistory();
        // acute 7 days at 600 -> chronic = (21*300 + 7*600)/28 = 375, ratio 1.6
        for (int i = 0; i < 7; i++) day(days, i).load = 600.0;
        assertEquals(StatusLevel.RED, calc.compute(days, TODAY).domain(Domain.LOAD).level);
    }

    @Test
    public void noLoadData_isGrey() {
        List<DayInput> days = stableHistory();
        for (DayInput d : days) d.load = null;
        assertEquals(StatusLevel.GREY, calc.compute(days, TODAY).domain(Domain.LOAD).level);
    }

    // ------------------------------------------------------------ overall

    @Test
    public void singleRedDomain_isOnlyYellowOverall() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 50.0); // vital red, everything else green
        StatusResult r = calc.compute(days, TODAY);
        assertEquals(StatusLevel.RED, r.domain(Domain.VITAL).level);
        assertEquals(StatusLevel.YELLOW, r.overall);
    }

    @Test
    public void redConfirmedByYellow_isRedOverall() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 50.0);                        // vital red
        day(days, 0).keb.put(KebItem.OVERALL_STRESS, 4);    // subjective yellow
        assertEquals(StatusLevel.RED, calc.compute(days, TODAY).overall);
    }

    @Test
    public void overallRules() {
        assertEquals(StatusLevel.RED, overallOf(StatusLevel.RED, StatusLevel.RED, StatusLevel.GREEN));
        assertEquals(StatusLevel.RED, overallOf(StatusLevel.RED, StatusLevel.YELLOW, StatusLevel.GREY));
        assertEquals(StatusLevel.YELLOW, overallOf(StatusLevel.RED, StatusLevel.GREEN, StatusLevel.GREY));
        assertEquals(StatusLevel.YELLOW, overallOf(StatusLevel.YELLOW, StatusLevel.YELLOW, StatusLevel.GREEN));
        assertEquals(StatusLevel.GREEN, overallOf(StatusLevel.GREEN, StatusLevel.GREY, StatusLevel.GREY));
        assertEquals(StatusLevel.GREY, overallOf(StatusLevel.GREY, StatusLevel.GREY, StatusLevel.GREY));
    }

    private static StatusLevel overallOf(StatusLevel s, StatusLevel v, StatusLevel l) {
        List<DomainResult> list = new ArrayList<>();
        list.add(new DomainResult(Domain.SUBJECTIVE, s, new ArrayList<>()));
        list.add(new DomainResult(Domain.VITAL, v, new ArrayList<>()));
        list.add(new DomainResult(Domain.LOAD, l, new ArrayList<>()));
        return StatusCalculator.overall(list);
    }

    // ------------------------------------------------------------ coach view / privacy

    @Test
    public void privateDomain_feedsOverallButIsHiddenFromCoach() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 50.0);                        // vital red
        day(days, 0).keb.put(KebItem.OVERALL_STRESS, 4);    // subjective yellow
        StatusResult r = calc.compute(days, TODAY);

        Map<Domain, SharingLevel> sharing = new EnumMap<>(Domain.class);
        sharing.put(Domain.VITAL, SharingLevel.PRIVATE);
        sharing.put(Domain.SUBJECTIVE, SharingLevel.WARNING_ONLY);
        sharing.put(Domain.LOAD, SharingLevel.SHARED);

        DailyStatus coach = r.toDailyStatus("u1", "t1", sharing);
        assertEquals("red", coach.getOverall());                 // private vital still counts
        assertFalse(coach.getDomains().containsKey("vital"));    // ...but is not shown
        assertEquals("yellow", coach.getDomains().get("subjective"));
        assertEquals("green", coach.getDomains().get("load"));
        assertTrue(coach.getReasons().isEmpty());                // warning-only: no values
        assertEquals("2026-11-30", coach.getDate());
    }

    @Test
    public void sharedDomain_includesReasons() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 50.0);
        StatusResult r = calc.compute(days, TODAY);

        Map<Domain, SharingLevel> sharing = new EnumMap<>(Domain.class);
        sharing.put(Domain.VITAL, SharingLevel.SHARED);
        DailyStatus coach = r.toDailyStatus("u1", "t1", sharing);

        assertEquals(1, coach.getReasons().size());
        assertEquals("HRV 17% below 4-week average (3-day average)", coach.getReasons().get(0));
        // domains missing from the sharing map count as private
        assertFalse(coach.getDomains().containsKey("subjective"));
    }

    // ------------------------------------------------------------ statistics series

    @Test
    public void vitalSeries_coversRangeWithBaselineAndLevels() {
        List<DayInput> days = stableHistory();
        setLastThreeHrv(days, 50.0);
        List<StatusCalculator.SeriesPoint> series =
                calc.vitalSeries(days, VitalMetric.HRV, TODAY.minusDays(27), TODAY);

        assertEquals(28, series.size());
        assertEquals(TODAY, series.get(27).date);
        assertEquals(50.0, series.get(27).value, 1e-9);
        assertEquals(60.0, series.get(27).baseline, 1e-9);
        assertEquals(StatusLevel.RED, series.get(27).level);
        assertEquals(StatusLevel.GREEN, series.get(15).level);   // 12 days ago
        assertEquals(StatusLevel.GREY, series.get(0).level);     // too little history yet
    }

    @Test
    public void vitalSeries_withoutValue_isGrey() {
        List<DayInput> days = stableHistory();
        day(days, 0).hrvRmssd = null;
        StatusCalculator.SeriesPoint today =
                calc.vitalSeries(days, VitalMetric.HRV, TODAY, TODAY).get(0);
        assertNull(today.value);
        assertEquals(StatusLevel.GREY, today.level);
    }

    @Test
    public void srssSeries_averagesRecoveryAndStressItemsSeparately() {
        List<DayInput> days = stableHistory();
        DayInput today = day(days, 0);
        for (KebItem item : KebItem.values()) {
            today.keb.put(item, item.isRecovery ? 2 : 3);
        }
        StatusCalculator.SeriesPoint recovery = calc.srssSeries(days, true, TODAY, TODAY).get(0);
        StatusCalculator.SeriesPoint stress = calc.srssSeries(days, false, TODAY, TODAY).get(0);

        assertEquals(2.0, recovery.value, 1e-9);
        assertEquals(4.0, recovery.baseline, 1e-9);
        assertEquals(StatusLevel.RED, recovery.level);     // 2 points lower
        assertEquals(3.0, stress.value, 1e-9);
        assertEquals(StatusLevel.YELLOW, stress.level);    // 1 point higher
    }

    @Test
    public void loadSeries_usesDailyAverageAndLoadRatio() {
        List<DayInput> days = stableHistory();
        StatusCalculator.SeriesPoint today = calc.loadSeries(days, TODAY, TODAY).get(0);
        assertEquals(300.0, today.value, 1e-9);
        assertEquals(300.0, today.baseline, 1e-9);
        assertEquals(StatusLevel.GREEN, today.level);
    }
}
