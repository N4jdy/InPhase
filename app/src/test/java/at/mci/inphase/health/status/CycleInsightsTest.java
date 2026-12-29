package at.mci.inphase.health.status;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class CycleInsightsTest {

    private static final LocalDate START = LocalDate.of(2026, 10, 1);

    /** Two cycles of 30 days; period on the first 4 days; HRV lower in the second half. */
    private static List<DayInput> history() {
        List<DayInput> days = new ArrayList<>();
        for (int i = 0; i < 70; i++) {
            DayInput d = new DayInput(START.plusDays(i));
            int dayOfCycle = i % 30;
            if (dayOfCycle < 4) d.cycleFlow = "Period";
            d.hrvRmssd = dayOfCycle >= 16 ? 50.0 : 70.0;
            d.keb.put(KebItem.OVERALL_RECOVERY, dayOfCycle >= 16 ? 2 : 4);
            days.add(d);
        }
        return days;
    }

    @Test
    public void findsPeriodStartsAndCycleLength() {
        CycleInsights.Result result = CycleInsights.compute(history());
        assertEquals(START.plusDays(60), result.lastPeriodStart);
        assertEquals(30.0, result.averageCycleLength, 1e-9);
        assertEquals(START.plusDays(90), result.expectedNextPeriod());
    }

    @Test
    public void lutealDaysShowLowerHrvAndRecovery() {
        CycleInsights.Result result = CycleInsights.compute(history());
        CycleInsights.Means luteal = result.byPhase.get(CycleInsights.Phase.LUTEAL);
        assertEquals(50.0, luteal.hrv, 1e-9);
        assertEquals(2.0, luteal.recovery, 1e-9);
        assertEquals(70.0, result.byPhase.get(CycleInsights.Phase.FOLLICULAR).hrv, 1e-9);
    }

    @Test
    public void selectedPhaseWinsAndSickDaysAreLeftOut() {
        List<DayInput> days = history();
        DayInput selected = days.get(5);    // estimated follicular
        selected.cyclePhase = "Luteal";
        DayInput sick = days.get(6);
        sick.availability = "sick";

        CycleInsights.Result result = CycleInsights.compute(days);
        // 2 cycles × 14 luteal days (day 17 to 30) + the selected day; the third cycle is still early
        assertEquals(14 + 14 + 1, result.byPhase.get(CycleInsights.Phase.LUTEAL).days);
        assertEquals(69, result.overall.days); // every day has a phase, minus the sick day
    }

    @Test
    public void noPeriodMeansNoPhases() {
        List<DayInput> days = new ArrayList<>();
        days.add(new DayInput(START));
        CycleInsights.Result result = CycleInsights.compute(days);
        assertNull(result.lastPeriodStart);
        assertNull(result.currentPhase);
        assertEquals(0, result.overall.days);
    }
}
