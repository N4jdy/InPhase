package at.mci.inphase.health;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers on this device whether an athlete has already seen the wearable onboarding.
 * Stored per device and per user, because Health Connect permissions are per device too.
 */
public final class WearablePrefs {

    private static final String FILE = "inphase_wearables";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done_";

    private WearablePrefs() {
    }

    public static boolean isOnboardingDone(Context context, String userId) {
        return prefs(context).getBoolean(KEY_ONBOARDING_DONE + userId, false);
    }

    public static void setOnboardingDone(Context context, String userId) {
        prefs(context).edit().putBoolean(KEY_ONBOARDING_DONE + userId, true).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
