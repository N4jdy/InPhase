package at.mci.inphase.health;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.DomainResult;
import at.mci.inphase.health.status.Finding;
import at.mci.inphase.health.status.SharingLevel;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.health.status.StatusResult;

public class PrivacyRestrictTest {

    private static StatusResult day() {
        Map<Domain, DomainResult> domains = new EnumMap<>(Domain.class);
        domains.put(Domain.VITAL, new DomainResult(Domain.VITAL, StatusLevel.YELLOW, Collections.singletonList(
                new Finding(Domain.VITAL, "HRV", StatusLevel.YELLOW, "HRV low"))));
        domains.put(Domain.LOAD, new DomainResult(Domain.LOAD, StatusLevel.RED, Collections.singletonList(
                new Finding(Domain.LOAD, "Load", StatusLevel.RED, "Load high"))));
        domains.put(Domain.SUBJECTIVE, new DomainResult(Domain.SUBJECTIVE, StatusLevel.GREEN, Collections.emptyList()));
        return new StatusResult(LocalDate.of(2026, 12, 1), StatusLevel.RED, domains, new HashSet<>());
    }

    private static Map<Domain, SharingLevel> sharing(SharingLevel vital, SharingLevel load) {
        Map<Domain, SharingLevel> map = new EnumMap<>(Domain.class);
        map.put(Domain.SUBJECTIVE, SharingLevel.SHARED);
        map.put(Domain.VITAL, vital);
        map.put(Domain.LOAD, load);
        return map;
    }

    @Test
    public void privateDomainDisappearsWithItsReasons() {
        Map<String, String> domains = new HashMap<>();
        domains.put(Domain.VITAL.key, "yellow");
        domains.put(Domain.LOAD.key, "red");
        List<String> reasons = new ArrayList<>(Arrays.asList("HRV low", "Load high"));

        assertTrue(DailyStatusSync.restrict(domains, reasons, day(),
                sharing(SharingLevel.PRIVATE, SharingLevel.SHARED)));
        assertFalse(domains.containsKey(Domain.VITAL.key));
        assertEquals("red", domains.get(Domain.LOAD.key));
        assertEquals(Collections.singletonList("Load high"), reasons);
    }

    @Test
    public void warningOnlyKeepsColourButDropsReasons() {
        Map<String, String> domains = new HashMap<>();
        domains.put(Domain.LOAD.key, "red");
        List<String> reasons = new ArrayList<>(Collections.singletonList("Load high"));

        assertTrue(DailyStatusSync.restrict(domains, reasons, day(),
                sharing(SharingLevel.SHARED, SharingLevel.WARNING_ONLY)));
        assertEquals("red", domains.get(Domain.LOAD.key));
        assertTrue(reasons.isEmpty());
    }

    @Test
    public void neverAddsAnything() {
        Map<String, String> domains = new HashMap<>();
        List<String> reasons = new ArrayList<>();

        assertFalse(DailyStatusSync.restrict(domains, reasons, day(),
                sharing(SharingLevel.SHARED, SharingLevel.SHARED)));
        assertTrue(domains.isEmpty());
        assertTrue(reasons.isEmpty());
    }

    @Test
    public void onlyTheTwoDemoAccountsGetMockData() {
        assertTrue(AthleteMockData.isMockAccount("Demo@InPhase.app"));
        assertFalse(AthleteMockData.isMockAccount("lisa.demo@gmail.com"));
        assertFalse(AthleteMockData.isMockAccount(null));
    }
}
