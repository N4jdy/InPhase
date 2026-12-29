package at.mci.inphase;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Keeps every screen clear of the status bar, the navigation bar (gesture or 3-button) and
 * the keyboard. From Android 15 on, apps always draw edge to edge, so without this the
 * system bars cover the top of the screens and the app's own bottom navigation.
 */
public class InPhaseApp extends Application {

    private static final int INSETS = WindowInsetsCompat.Type.systemBars()
            | WindowInsetsCompat.Type.displayCutout()
            | WindowInsetsCompat.Type.ime();

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new SystemBarPadding());
    }

    private static final class SystemBarPadding implements ActivityLifecycleCallbacks {

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            if (activity instanceof ComponentActivity) {
                // Same behaviour on all versions; dark icons on the light app background
                EdgeToEdge.enable((ComponentActivity) activity,
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
            }
        }

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            View content = activity.findViewById(android.R.id.content);
            if (content == null || content.getTag(R.id.tag_insets_applied) != null) return;
            content.setTag(R.id.tag_insets_applied, Boolean.TRUE);
            ViewCompat.setOnApplyWindowInsetsListener(content, (view, windowInsets) -> {
                Insets bars = windowInsets.getInsets(INSETS);
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
            ViewCompat.requestApplyInsets(content);
        }

        @Override public void onActivityResumed(@NonNull Activity activity) { }
        @Override public void onActivityPaused(@NonNull Activity activity) { }
        @Override public void onActivityStopped(@NonNull Activity activity) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) { }
        @Override public void onActivityDestroyed(@NonNull Activity activity) { }
    }
}
