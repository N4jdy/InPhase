package at.mci.inphase.health;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import at.mci.inphase.R;

/**
 * Opened by Health Connect when the user wants to know what InPhase uses her
 * health data for. Health Connect requires this screen.
 */
public class HealthPermissionsRationaleActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_health_rationale);
        findViewById(R.id.btnRationaleClose).setOnClickListener(v -> finish());
    }
}
