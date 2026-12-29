package at.mci.inphase.health;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.SharingLevel;

/**
 * Firestore document privacySettings/{userID}: per domain, what the coach may see
 * (only the athlete can read or write it). All domains always count toward the overall status.
 */
public final class PrivacySettings {

    public static final String COLLECTION = "privacySettings";

    private PrivacySettings() {
    }

    /** Defaults until the athlete chooses: training load is shared, the rest shows only a warning. */
    public static Map<Domain, SharingLevel> defaults() {
        Map<Domain, SharingLevel> map = new EnumMap<>(Domain.class);
        map.put(Domain.SUBJECTIVE, SharingLevel.WARNING_ONLY);
        map.put(Domain.VITAL, SharingLevel.WARNING_ONLY);
        map.put(Domain.LOAD, SharingLevel.SHARED);
        return map;
    }

    /**
     * Loads the athlete's choice; defaults only if she never chose. Fails if the settings
     * cannot be read, so nobody falls back to sharing more than she allowed.
     */
    public static CompletableFuture<Map<Domain, SharingLevel>> load(String userId) {
        return FirestoreFutures.of(FirebaseFirestore.getInstance()
                        .collection(COLLECTION).document(userId).get())
                .thenApply(PrivacySettings::fromDocument);
    }

    public static CompletableFuture<Void> save(String userId, Map<Domain, SharingLevel> sharing) {
        Map<String, Object> data = new HashMap<>();
        for (Map.Entry<Domain, SharingLevel> e : sharing.entrySet()) {
            data.put(e.getKey().key, e.getValue().name());
        }
        return FirestoreFutures.of(FirebaseFirestore.getInstance()
                .collection(COLLECTION).document(userId).set(data));
    }

    static Map<Domain, SharingLevel> fromDocument(DocumentSnapshot doc) {
        Map<Domain, SharingLevel> map = defaults();
        if (doc == null || !doc.exists()) return map;
        for (Domain domain : Domain.values()) {
            String value = doc.getString(domain.key);
            if (value == null) continue;
            try {
                map.put(domain, SharingLevel.valueOf(value));
            } catch (IllegalArgumentException ignored) {
                // Unknown value: keep the default
            }
        }
        return map;
    }
}
