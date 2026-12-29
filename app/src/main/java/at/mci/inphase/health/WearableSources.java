package at.mci.inphase.health;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Turns the source packages of a {@link WearableDay} into readable app names. */
public final class WearableSources {

    private WearableSources() {
    }

    /**
     * Names of the apps the values come from, e.g. "Garmin Connect". Falls back to
     * "Health Connect" when Android does not let us see the apps (package visibility).
     */
    public static String label(Context context, WearableDay day) {
        Set<String> labels = new LinkedHashSet<>();
        PackageManager pm = context.getPackageManager();
        for (List<String> packages : day.getSources().values()) {
            for (String pkg : packages) {
                String name = knownName(context, pkg);
                if (name != null) labels.add(name);
            }
        }
        return labels.isEmpty() ? "Health Connect" : TextUtils.join(", ", labels);
    }

    /** Readable name of a source app; the package name if it is neither visible nor known. */
    public static String appName(Context context, String pkg) {
        String name = knownName(context, pkg);
        return name != null ? name : pkg;
    }

    @Nullable
    private static String knownName(Context context, String pkg) {
        PackageManager pm = context.getPackageManager();
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(info).toString();
        } catch (PackageManager.NameNotFoundException e) {
            // Android hides most other apps (package visibility): use the list of common ones
            return KNOWN_APPS.get(pkg);
        }
    }

    private static final Map<String, String> KNOWN_APPS = new HashMap<>();

    static {
        KNOWN_APPS.put("com.sec.android.app.shealth", "Samsung Health");
        KNOWN_APPS.put("com.garmin.android.apps.connectmobile", "Garmin Connect");
        KNOWN_APPS.put("fi.polar.polarflow", "Polar Flow");
        KNOWN_APPS.put("com.whoop.android", "WHOOP");
        KNOWN_APPS.put("com.yf.smart.coros.dist", "COROS");
        KNOWN_APPS.put("com.stt.android.suunto", "Suunto");
        KNOWN_APPS.put("com.ouraring.oura", "Oura");
        KNOWN_APPS.put("com.fitbit.FitbitMobile", "Fitbit");
        KNOWN_APPS.put("com.google.android.apps.fitness", "Google Fit");
        KNOWN_APPS.put("com.withings.wiscale2", "Withings");
        KNOWN_APPS.put("com.huawei.health", "Huawei Health");
        KNOWN_APPS.put("com.xiaomi.wearable", "Mi Fitness");
        KNOWN_APPS.put("com.google.android.apps.healthdata", "Health Connect");
        KNOWN_APPS.put("at.mci.inphase", "InPhase");
    }
}
