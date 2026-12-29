package at.mci.inphase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class InputChecksTest {

    @Test
    public void parsesNumbersWithoutThrowing() {
        assertEquals(65.5, InputChecks.parseNumber("65,5"), 1e-9);
        assertNull(InputChecks.parseNumber("99999999999999999"));
        assertNull(InputChecks.parseNumber("abc"));
        assertNull(InputChecks.parseNumber(""));
    }

    @Test
    public void wholeNumbersMustBeInRange() {
        assertEquals(Integer.valueOf(90), InputChecks.parseInt("90", 1, 600));
        assertNull(InputChecks.parseInt("0", 1, 600));
        assertNull(InputChecks.parseInt("601", 1, 600));
        assertNull(InputChecks.parseInt("1.5", 1, 600));
        assertNull(InputChecks.parseInt("99999999999", 1, 600));
    }
}
