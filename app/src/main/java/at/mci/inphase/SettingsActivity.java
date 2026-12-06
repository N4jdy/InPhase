package at.mci.inphase;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;

/**
 * Main Settings Hub Activity providing navigation subcategories:
 * 1. Privacy & Sharing (PrivacySettingsActivity)
 * 2. Notifications & Reminders (NotificationSettingsActivity)
 * 3. Wearables & Health Connect (WearableSettingsActivity)
 */
public class SettingsActivity extends AppCompatActivity {

    private static final String DEV_TOOLS_ACTIVITY = "at.mci.inphase.health.HealthConnectDebugActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        MaterialCardView cardPrivacy = findViewById(R.id.cardPrivacy);
        MaterialCardView cardNotifications = findViewById(R.id.cardSettingsNotifications);
        MaterialCardView cardWearables = findViewById(R.id.cardSettingsWearables);

        cardPrivacy.setOnClickListener(v -> startActivity(new Intent(this, PrivacySettingsActivity.class)));
        cardNotifications.setOnClickListener(v -> startActivity(new Intent(this, NotificationSettingsActivity.class)));
        cardWearables.setOnClickListener(v -> startActivity(new Intent(this, WearableSettingsActivity.class)));

        setupDevTools();
    }

    private void setupDevTools() {
        Intent devTools = new Intent().setClassName(getPackageName(), DEV_TOOLS_ACTIVITY);
        if (getPackageManager().resolveActivity(devTools, 0) == null) return;
        findViewById(R.id.cardDevTools).setVisibility(android.view.View.VISIBLE);
        findViewById(R.id.btnDevTools).setOnClickListener(v -> startActivity(devTools));
    }
}
