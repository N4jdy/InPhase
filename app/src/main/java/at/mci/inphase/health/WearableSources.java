package at.mci.inphase.health;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import java.util.LinkedHashSet;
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
                try {
                    ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                    labels.add(pm.getApplicationLabel(info).toString());
                } catch (PackageManager.NameNotFoundException e) {
                    // App not visible to us: no name to show
                }
            }
        }
        return labels.isEmpty() ? "Health Connect" : TextUtils.join(", ", labels);
    }
}
