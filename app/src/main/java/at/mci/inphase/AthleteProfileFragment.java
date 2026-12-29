package at.mci.inphase;

import android.Manifest;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

import at.mci.inphase.model.User;
import at.mci.inphase.reminders.Reminders;

public class AthleteProfileFragment extends Fragment {

    private TextView tvHeaderInitials, tvHeaderName, tvHeaderRoleEmail;
    private TextView tvStat1Value, tvStat1Label, tvStat2Value, tvStat2Label, tvStat3Value, tvStat3Label;

    private EditText etProfileName, etProfileHeight, etProfileWeight;
    private TextView tvProfileEmail;
    private Button btnProfileBirthDate, btnProfileSave;

    private MaterialSwitch switchReminders;
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && switchReminders != null && getContext() != null) {
                    switchReminders.setChecked(false);
                    Toast.makeText(getContext(), R.string.reminder_permission_denied, Toast.LENGTH_LONG).show();
                }
            });

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private Calendar birthDateCalendar;
    private long birthDateTimestamp = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        birthDateCalendar = Calendar.getInstance();

        tvHeaderInitials = view.findViewById(R.id.tvHeaderInitials);
        tvHeaderName = view.findViewById(R.id.tvHeaderName);
        tvHeaderRoleEmail = view.findViewById(R.id.tvHeaderRoleEmail);

        tvStat1Value = view.findViewById(R.id.tvStat1Value);
        tvStat1Label = view.findViewById(R.id.tvStat1Label);
        tvStat2Value = view.findViewById(R.id.tvStat2Value);
        tvStat2Label = view.findViewById(R.id.tvStat2Label);
        tvStat3Value = view.findViewById(R.id.tvStat3Value);
        tvStat3Label = view.findViewById(R.id.tvStat3Label);

        etProfileName = view.findViewById(R.id.etProfileName);
        etProfileHeight = view.findViewById(R.id.etProfileHeight);
        etProfileWeight = view.findViewById(R.id.etProfileWeight);
        tvProfileEmail = view.findViewById(R.id.tvProfileEmail);
        btnProfileBirthDate = view.findViewById(R.id.btnProfileBirthDate);
        btnProfileSave = view.findViewById(R.id.btnProfileSave);
        android.widget.ImageButton btnLogout = view.findViewById(R.id.btnLogout);
        android.widget.ImageButton btnSettings = view.findViewById(R.id.btnSettings);
        btnSettings.setVisibility(View.VISIBLE);
        btnSettings.setOnClickListener(v -> startActivity(new Intent(getActivity(), SettingsActivity.class)));

        // Labels for Athlete
        tvStat1Label.setText(getString(R.string.profile_stat_height));
        tvStat2Label.setText(getString(R.string.profile_stat_weight));
        tvStat3Label.setText(getString(R.string.profile_stat_age));

        loadUserProfile();

        btnProfileBirthDate.setOnClickListener(v -> showDatePicker());
        btnProfileSave.setOnClickListener(v -> saveUserProfile());
        setupReminderSwitch(view);

        btnLogout.setOnClickListener(v -> {
            Reminders.cancelAll(requireContext());
            mAuth.signOut();
            at.mci.inphase.widget.StatusWidget.clear(requireContext());
            if (getContext() != null) {
                Toast.makeText(getContext(), "Logged out ✓", Toast.LENGTH_SHORT).show();
            }
            Intent intent = new Intent(getActivity(), WelcomeActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        });

        return view;
    }

    private void loadUserProfile() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();

        db.collection("users").document(userId).get().addOnSuccessListener(doc -> {
            if (!isAdded()) return;
            if (doc.exists()) {
                String name = doc.getString("name");
                String email = doc.getString("email");
                Long bDate = doc.getLong("birthDate");
                Long height = doc.getLong("height");
                Double weight = doc.getDouble("weight");

                if (name != null) {
                    etProfileName.setText(name);
                    tvHeaderName.setText(name);
                    tvHeaderInitials.setText(getInitials(name));
                }

                if (email != null) {
                    tvProfileEmail.setText(email);
                    tvHeaderRoleEmail.setText(getString(R.string.profile_role_athlete_format, email));
                }

                if (bDate != null && bDate > 0) {
                    birthDateTimestamp = bDate;
                    birthDateCalendar.setTimeInMillis(bDate);
                    updateBirthDateButtonText();

                    int age = calculateAge(bDate);
                    tvStat3Value.setText(String.format(Locale.getDefault(), "%d yrs", age));
                } else {
                    tvStat3Value.setText("--");
                }

                if (height != null && height > 0) {
                    etProfileHeight.setText(Long.toString(height));
                    tvStat1Value.setText(String.format(Locale.getDefault(), "%d cm", height));
                } else {
                    tvStat1Value.setText("--");
                }

                if (weight != null && weight > 0) {
                    etProfileWeight.setText(String.valueOf(weight));
                    tvStat2Value.setText(String.format(Locale.getDefault(), "%.0f kg", weight));
                } else {
                    tvStat2Value.setText("--");
                }
            }
        });
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        StringBuilder initials = new StringBuilder();
        if (parts.length > 0 && !parts[0].isEmpty()) {
            initials.append(parts[0].substring(0, 1).toUpperCase(Locale.getDefault()));
        }
        if (parts.length > 1 && !parts[1].isEmpty()) {
            initials.append(parts[1].substring(0, 1).toUpperCase(Locale.getDefault()));
        }
        return initials.toString();
    }

    private int calculateAge(long birthDateTimestamp) {
        Calendar birth = Calendar.getInstance();
        birth.setTimeInMillis(birthDateTimestamp);
        Calendar now = Calendar.getInstance();
        int age = now.get(Calendar.YEAR) - birth.get(Calendar.YEAR);
        if (now.get(Calendar.DAY_OF_YEAR) < birth.get(Calendar.DAY_OF_YEAR)) {
            age--;
        }
        return Math.max(0, age);
    }

    private void showDatePicker() {
        new DatePickerDialog(requireContext(), (view, year, month, dayOfMonth) -> {
            birthDateCalendar.set(Calendar.YEAR, year);
            birthDateCalendar.set(Calendar.MONTH, month);
            birthDateCalendar.set(Calendar.DAY_OF_MONTH, dayOfMonth);
            birthDateTimestamp = birthDateCalendar.getTimeInMillis();
            updateBirthDateButtonText();

            int age = calculateAge(birthDateTimestamp);
            tvStat3Value.setText(String.format(Locale.getDefault(), "%d yrs", age));
        }, birthDateCalendar.get(Calendar.YEAR), birthDateCalendar.get(Calendar.MONTH), birthDateCalendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void updateBirthDateButtonText() {
        SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy", Locale.getDefault());
        btnProfileBirthDate.setText(sdf.format(birthDateCalendar.getTime()));
    }

    private void saveUserProfile() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();

        String name = etProfileName.getText().toString().trim();
        String heightStr = etProfileHeight.getText().toString().trim();
        String weightStr = etProfileWeight.getText().toString().trim();

        if (TextUtils.isEmpty(name)) {
            Toast.makeText(getContext(), "Name must not be empty", Toast.LENGTH_SHORT).show();
            return;
        }

        // Empty means "not given" (0); otherwise only plausible values
        int height = 0;
        if (!TextUtils.isEmpty(heightStr)) {
            Double parsed = InputChecks.parseNumber(heightStr);
            if (parsed == null || parsed != Math.rint(parsed) || parsed < 100 || parsed > 250) {
                etProfileHeight.setError(getString(R.string.profile_height_range));
                etProfileHeight.requestFocus();
                return;
            }
            height = parsed.intValue();
        }
        double weight = 0.0;
        if (!TextUtils.isEmpty(weightStr)) {
            Double parsed = InputChecks.parseNumber(weightStr);
            if (parsed == null || parsed < 25 || parsed > 250) {
                etProfileWeight.setError(getString(R.string.profile_weight_range));
                etProfileWeight.requestFocus();
                return;
            }
            weight = parsed;
        }

        btnProfileSave.setEnabled(false);

        db.collection("users").document(userId)
                .update(
                        "name", name,
                        "birthDate", birthDateTimestamp,
                        "height", height,
                        "weight", weight
                )
                .addOnSuccessListener(aVoid -> {
                    if (getContext() != null) {
                        Toast.makeText(getContext(), "Profile updated!", Toast.LENGTH_SHORT).show();
                        btnProfileSave.setEnabled(true);
                        loadUserProfile();
                    }
                })
                .addOnFailureListener(e -> {
                    if (getContext() != null) {
                        Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        btnProfileSave.setEnabled(true);
                    }
                });
    }

    /** Reminders switch: stored per device; switching on asks for the notification permission. */
    private void setupReminderSwitch(View view) {
        MaterialSwitch switchReminders = view.findViewById(R.id.switchReminders);
        TextView tvRemindersSub = view.findViewById(R.id.tvRemindersSub);
        View btnChangeNotificationSettings = view.findViewById(R.id.btnChangeNotificationSettings);

        updateRemindersSubtitle(tvRemindersSub);

        switchReminders.setChecked(Reminders.isEnabled(requireContext()) && !Reminders.needsPermission(requireContext()));
        switchReminders.setOnCheckedChangeListener((button, checked) -> {
            Reminders.setEnabled(requireContext(), checked, User.ROLE_ATHLETE);
            if (checked && Reminders.needsPermission(requireContext())) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });
        this.switchReminders = switchReminders;

        if (btnChangeNotificationSettings != null) {
            btnChangeNotificationSettings.setOnClickListener(v -> startActivity(new Intent(getActivity(), NotificationSettingsActivity.class)));
        }
    }

    private void updateRemindersSubtitle(TextView tvRemindersSub) {
        if (tvRemindersSub == null || getContext() == null) return;
        java.time.LocalTime checkin = Reminders.getCheckinTime(requireContext());
        java.time.LocalTime rating = Reminders.getRatingTime(requireContext());
        String checkinStr = String.format(Locale.getDefault(), "%02d:%02d", checkin.getHour(), checkin.getMinute());
        String ratingStr = String.format(Locale.getDefault(), "%02d:%02d", rating.getHour(), rating.getMinute());
        tvRemindersSub.setText(getString(R.string.reminder_toggle_sub_times, checkinStr, ratingStr));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getView() != null && getContext() != null) {
            TextView tvRemindersSub = getView().findViewById(R.id.tvRemindersSub);
            MaterialSwitch switchReminders = getView().findViewById(R.id.switchReminders);
            updateRemindersSubtitle(tvRemindersSub);
            if (switchReminders != null) {
                switchReminders.setChecked(Reminders.isEnabled(requireContext()) && !Reminders.needsPermission(requireContext()));
            }
        }
    }
}
