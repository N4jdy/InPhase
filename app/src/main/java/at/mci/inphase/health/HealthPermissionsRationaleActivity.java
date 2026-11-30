package at.mci.inphase.health;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import at.mci.inphase.R;

/**
 * Wird von Health Connect geöffnet, wenn die Nutzerin wissen will, wofür InPhase
 * ihre Gesundheitsdaten verwendet. Health Connect verlangt diese Seite.
 */
public class HealthPermissionsRationaleActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_health_rationale);
        findViewById(R.id.btnRationaleClose).setOnClickListener(v -> finish());
    }
}
