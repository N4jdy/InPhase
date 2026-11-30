package at.mci.inphase.health.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import at.mci.inphase.health.DailyStatus;

/**
 * Complete result for one day. The athlete sees all of it; for the coach it is
 * filtered by her sharing settings via {@link #toDailyStatus}.
 */
public class StatusResult {

    public final LocalDate date;
    /** Takes all domains into account, including private ones */
    public final StatusLevel overall;
    public final Map<Domain, DomainResult> domains;
    public final Set<String> flags;

    public StatusResult(LocalDate date, StatusLevel overall, Map<Domain, DomainResult> domains, Set<String> flags) {
        this.date = date;
        this.overall = overall;
        this.domains = Collections.unmodifiableMap(domains);
        this.flags = Collections.unmodifiableSet(flags);
    }

    public DomainResult domain(Domain d) {
        return domains.get(d);
    }

    /**
     * Builds the document dailyStatus/{userID}_{date} that the coach may read.
     * A domain missing from [sharing] counts as PRIVATE.
     */
    public DailyStatus toDailyStatus(String userID, String teamID, Map<Domain, SharingLevel> sharing) {
        Map<String, String> visibleDomains = new HashMap<>();
        List<String> reasons = new ArrayList<>();

        for (DomainResult result : domains.values()) {
            SharingLevel level = sharing.get(result.domain);
            if (level == null) level = SharingLevel.PRIVATE;

            if (level == SharingLevel.PRIVATE) continue;
            visibleDomains.put(result.domain.key, result.level.key);
            if (level == SharingLevel.SHARED) {
                for (Finding f : result.findings) reasons.add(f.text);
            }
        }

        DailyStatus status = new DailyStatus();
        status.setUserID(userID);
        status.setTeamID(teamID);
        status.setDate(date.toString());
        status.setOverall(overall.key);
        status.setDomains(visibleDomains);
        status.setReasons(reasons);
        status.setFlags(new ArrayList<>(flags));
        status.setUpdatedAt(System.currentTimeMillis());
        return status;
    }
}
