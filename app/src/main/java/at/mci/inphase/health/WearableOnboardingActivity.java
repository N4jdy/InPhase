package at.mci.inphase.health;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Set;

import at.mci.inphase.R;

/**
 * Shown once per device after an athlete's first login: invites her to connect a wearable
 * via Health Connect. "Not now" is always possible; the same option lives in Settings.
 */
public class WearableOnboardingActivity extends AppCompatActivity {

    private ActivityResultLauncher<Set<String>> permissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wearable_onboarding);

        // Shown once: mark as seen right away, so it does not come back after "Not now"
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            WearablePrefs.setOnboardingDone(this, user.getUid());
        }

        Button btnConnect = findViewById(R.id.btnOnboardingConnect);
        Button btnSkip = findViewById(R.id.btnOnboardingSkip);
        TextView tvNote = findViewById(R.id.tvOnboardingNote);

        permissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(),
                granted -> finish());
        btnSkip.setOnClickListener(v -> finish());

        int status = new HealthConnectManager(this).getStatus();
        if (status == HealthConnectManager.STATUS_AVAILABLE) {
            btnConnect.setOnClickListener(
                    v -> permissionLauncher.launch(HealthConnectManager.REQUESTED_PERMISSIONS));
        } else {
            // Nothing to connect: explain why and let her continue
            tvNote.setText(status == HealthConnectManager.STATUS_UPDATE_REQUIRED
                    ? R.string.wearable_onboarding_update
                    : R.string.wearable_onboarding_unavailable);
            btnConnect.setText(R.string.wearable_onboarding_continue);
            btnConnect.setOnClickListener(v -> finish());
            btnSkip.setVisibility(View.GONE);
        }
    }
}
