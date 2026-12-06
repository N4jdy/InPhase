package at.mci.inphase;

import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalTime;
import java.util.Locale;

import at.mci.inphase.reminders.Reminders;

/**
 * Dedicated Subcategory Activity for Notification & Reminder settings.
 * Allows enabling/disabling reminders and configuring individual times for check-in and rating alerts.
 */
public class NotificationSettingsActivity extends AppCompatActivity {

    private SwitchMaterial switchReminders;
    private MaterialButton btnCheckinTime;
    private MaterialButton btnRatingTime;
    private Button btnSystemSettings;
    private String userRole = "athlete";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notification_settings);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        switchReminders = findViewById(R.id.switchReminders);
        btnCheckinTime = findViewById(R.id.btnCheckinTime);
        btnRatingTime = findViewById(R.id.btnRatingTime);
        btnSystemSettings = findViewById(R.id.btnSystemSettings);

        fetchUserRoleAndSetupSwitch();
        setupTimePickers();

        btnSystemSettings.setOnClickListener(v -> openSystemNotificationSettings());
    }

    private void fetchUserRoleAndSetupSwitch() {
        boolean enabled = Reminders.isEnabled(this);
        switchReminders.setChecked(enabled);

        if (FirebaseAuth.getInstance().getCurrentUser() != null) {
            String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
            FirebaseFirestore.getInstance().collection("users").document(uid).get()
                    .addOnSuccessListener(doc -> {
                        if (doc.exists()) {
                            String r = doc.getString("role");
                            if (r != null) userRole = r;
                        }
                    });
        }

        switchReminders.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Reminders.setEnabled(this, isChecked, userRole);
        });
    }

    private void setupTimePickers() {
        LocalTime checkinTime = Reminders.getCheckinTime(this);
        LocalTime ratingTime = Reminders.getRatingTime(this);

        btnCheckinTime.setText(formatTime(checkinTime.getHour(), checkinTime.getMinute()));
        btnRatingTime.setText(formatTime(ratingTime.getHour(), ratingTime.getMinute()));

        btnCheckinTime.setOnClickListener(v -> {
            LocalTime current = Reminders.getCheckinTime(this);
            TimePickerDialog dialog = new TimePickerDialog(this,
                    (view, hourOfDay, minute) -> {
                        Reminders.setCheckinTime(this, hourOfDay, minute, userRole);
                        btnCheckinTime.setText(formatTime(hourOfDay, minute));
                        Toast.makeText(this, "Check-in reminder set to " + formatTime(hourOfDay, minute), Toast.LENGTH_SHORT).show();
                    },
                    current.getHour(), current.getMinute(), true);
            dialog.show();
        });

        btnRatingTime.setOnClickListener(v -> {
            LocalTime current = Reminders.getRatingTime(this);
            TimePickerDialog dialog = new TimePickerDialog(this,
                    (view, hourOfDay, minute) -> {
                        Reminders.setRatingTime(this, hourOfDay, minute, userRole);
                        btnRatingTime.setText(formatTime(hourOfDay, minute));
                        Toast.makeText(this, "Rating reminder set to " + formatTime(hourOfDay, minute), Toast.LENGTH_SHORT).show();
                    },
                    current.getHour(), current.getMinute(), true);
            dialog.show();
        });
    }

    private String formatTime(int hour, int minute) {
        return String.format(Locale.getDefault(), "%02d:%02d", hour, minute);
    }

    private void openSystemNotificationSettings() {
        Intent intent = new Intent();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        } else {
            intent.setAction(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
        }
        startActivity(intent);
    }
}
