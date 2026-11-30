package at.mci.inphase.health.status;

/**
 * Traffic-light level of a domain or of the overall status.
 * GREY means no statement is possible (no data, or the baseline is still being built).
 */
public enum StatusLevel {
    GREY("grey"),
    GREEN("green"),
    YELLOW("yellow"),
    RED("red");

    /** Value as stored in Firestore. */
    public final String key;

    StatusLevel(String key) {
        this.key = key;
    }

    public boolean hasData() {
        return this != GREY;
    }

    /** The less favourable of two levels; GREY counts as "no statement". */
    public static StatusLevel worse(StatusLevel a, StatusLevel b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
