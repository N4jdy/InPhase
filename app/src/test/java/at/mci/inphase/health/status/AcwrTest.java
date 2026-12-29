package at.mci.inphase.health.status;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

public class AcwrTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);

    @Test
    public void steadyLoadIsOptimal() {
        Map<LocalDate, Double> loads = new HashMap<>();
        for (int i = 0; i < 28; i++) loads.put(TODAY.minusDays(i), 300.0);
        Acwr acwr = Acwr.compute(loads, TODAY, TODAY.minusDays(40));
        assertEquals(1.0, acwr.ratio, 1e-9);
        assertEquals(Acwr.Zone.OPTIMAL, acwr.zone);
    }

    @Test
    public void suddenIncreaseIsHigh() {
        Map<LocalDate, Double> loads = new HashMap<>();
        for (int i = 7; i < 28; i++) loads.put(TODAY.minusDays(i), 200.0);
        for (int i = 0; i < 7; i++) loads.put(TODAY.minusDays(i), 500.0);
        Acwr acwr = Acwr.compute(loads, TODAY, TODAY.minusDays(30));
        // acute 500, chronic (21 × 200 + 7 × 500) / 28 = 275
        assertEquals(500.0 / 275.0, acwr.ratio, 1e-9);
        assertEquals(Acwr.Zone.HIGH, acwr.zone);
    }

    @Test
    public void tooLittleHistoryGivesNoRatio() {
        Map<LocalDate, Double> loads = new HashMap<>();
        loads.put(TODAY, 300.0);
        assertNull(Acwr.compute(loads, TODAY, TODAY.minusDays(10)));
        assertNull(Acwr.compute(loads, TODAY, null));
        assertNull(Acwr.compute(new HashMap<>(), TODAY, TODAY.minusDays(60)));
    }
}
