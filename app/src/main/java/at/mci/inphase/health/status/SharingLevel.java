package at.mci.inphase.health.status;

/**
 * What the coach may see of a domain. All domains always feed into the
 * overall status, regardless of this setting.
 */
public enum SharingLevel {
    /** Domain colour plus reasons with values */
    SHARED,
    /** Domain colour only, no values */
    WARNING_ONLY,
    /** Nothing of this domain */
    PRIVATE
}
