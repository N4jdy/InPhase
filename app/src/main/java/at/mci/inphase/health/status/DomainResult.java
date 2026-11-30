package at.mci.inphase.health.status;

import java.util.Collections;
import java.util.List;

/** Result for one domain: traffic-light level plus the values that led to it. */
public class DomainResult {

    public final Domain domain;
    public final StatusLevel level;
    /** Only notable values (yellow or red) */
    public final List<Finding> findings;

    public DomainResult(Domain domain, StatusLevel level, List<Finding> findings) {
        this.domain = domain;
        this.level = level;
        this.findings = Collections.unmodifiableList(findings);
    }

    static DomainResult grey(Domain domain) {
        return new DomainResult(domain, StatusLevel.GREY, Collections.emptyList());
    }
}
