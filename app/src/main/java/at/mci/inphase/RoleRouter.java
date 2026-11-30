package at.mci.inphase;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;

import at.mci.inphase.model.User;

/**
 * Opens the main screen that matches the user's role. An unknown or missing role is an
 * error: the user is logged out instead of silently landing in the athlete view.
 */
public final class RoleRouter {

    private RoleRouter() {
    }

    /** @return true if a main screen was opened, false if the user was logged out */
    public static boolean openMainScreen(Activity activity, @Nullable String role) {
        Class<?> target;
        if (User.ROLE_COACH.equals(role)) {
            target = CoachMainActivity.class;
        } else if (User.ROLE_ATHLETE.equals(role)) {
            target = AthleteMainActivity.class;
        } else {
            FirebaseAuth.getInstance().signOut();
            Toast.makeText(activity, R.string.error_unknown_role, Toast.LENGTH_LONG).show();
            return false;
        }
        activity.startActivity(new Intent(activity, target));
        activity.finish();
        return true;
    }
}
