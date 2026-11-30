package at.mci.inphase.model;

import java.util.HashMap;
import java.util.Map;

/**
 * Firestore collection teamCodes/{code}: maps an invite code to its team.
 * Signed-in users can look up a single code but never list them (see firestore.rules),
 * so team documents themselves stay private to their members.
 */
public final class TeamCodes {

    public static final String COLLECTION = "teamCodes";

    private TeamCodes() {
    }

    public static Map<String, Object> entry(String code, String teamId) {
        Map<String, Object> data = new HashMap<>();
        data.put("code", code);
        data.put("teamID", teamId);
        return data;
    }
}
