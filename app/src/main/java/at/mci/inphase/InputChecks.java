package at.mci.inphase;

import androidx.annotation.Nullable;

/** Parsing of numbers typed in by users: never throws, accepts a decimal comma. */
public final class InputChecks {

    private InputChecks() {
    }

    /** The number in [text], or null if it is empty, too long or not a number. */
    @Nullable
    public static Double parseNumber(@Nullable String text) {
        if (text == null) return null;
        String trimmed = text.trim().replace(',', '.');
        if (trimmed.isEmpty() || trimmed.length() > 12) return null;
        try {
            double value = Double.parseDouble(trimmed);
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A whole number within [min, max], or null. */
    @Nullable
    public static Integer parseInt(@Nullable String text, int min, int max) {
        Double value = parseNumber(text);
        if (value == null || value != Math.rint(value) || value < min || value > max) return null;
        return value.intValue();
    }
}
