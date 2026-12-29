package at.mci.inphase;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;

import java.io.File;

import at.mci.inphase.health.AccountData;
import at.mci.inphase.reminders.Reminders;
import at.mci.inphase.widget.StatusWidget;

/**
 * Main Settings Hub Activity providing navigation subcategories:
 * 1. Privacy & Sharing (PrivacySettingsActivity)
 * 2. Notifications & Reminders (NotificationSettingsActivity)
 * 3. Wearables & Health Connect (WearableSettingsActivity)
 * 4. Your data: export and account deletion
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

        btnExportData = findViewById(R.id.btnExportData);
        btnDeleteAccount = findViewById(R.id.btnDeleteAccount);
        btnExportData.setOnClickListener(v -> exportData());
        btnDeleteAccount.setOnClickListener(v -> confirmDeleteAccount());
    }

    private MaterialButton btnExportData;
    private MaterialButton btnDeleteAccount;
    private final Handler main = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------- Export

    private void exportData() {
        btnExportData.setEnabled(false);
        Toast.makeText(this, R.string.your_data_export_running, Toast.LENGTH_SHORT).show();
        AccountData.export(this).whenComplete((file, error) -> main.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            btnExportData.setEnabled(true);
            if (error != null || file == null) {
                Toast.makeText(this, R.string.your_data_export_failed, Toast.LENGTH_LONG).show();
                return;
            }
            share(file);
        }));
    }

    private void share(File file) {
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("application/json")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.your_data_export_subject))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, getString(R.string.your_data_export)));
    }

    // ---------------------------------------------------------------- Deletion

    private void confirmDeleteAccount() {
        TextInputLayout layout = new TextInputLayout(this);
        layout.setHint(getString(R.string.your_data_delete_password));
        layout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText password = new TextInputEditText(layout.getContext());
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(password);
        FrameLayout container = new FrameLayout(this);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        container.setPadding(padding, padding / 2, padding, 0);
        container.addView(layout);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.your_data_delete_title)
                .setMessage(R.string.your_data_delete_message)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.your_data_delete_confirm, null)
                .create();
        dialog.setOnShowListener(d -> {
            View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            ((MaterialButton) confirm).setTextColor(getColor(R.color.error_color));
            confirm.setOnClickListener(v -> {
                String value = password.getText() == null ? "" : password.getText().toString();
                if (value.isEmpty()) {
                    layout.setError(getString(R.string.your_data_delete_password_missing));
                    return;
                }
                dialog.dismiss();
                deleteAccount(value);
            });
        });
        dialog.show();
    }

    private void deleteAccount(String password) {
        btnDeleteAccount.setEnabled(false);
        btnExportData.setEnabled(false);
        Toast.makeText(this, R.string.your_data_delete_running, Toast.LENGTH_SHORT).show();
        AccountData.deleteAccount(password).whenComplete((done, error) -> main.post(() -> {
            if (error != null) {
                if (isFinishing() || isDestroyed()) return;
                btnDeleteAccount.setEnabled(true);
                btnExportData.setEnabled(true);
                Throwable cause = error.getCause() != null ? error.getCause() : error;
                Toast.makeText(this, cause instanceof FirebaseAuthInvalidCredentialsException
                        ? R.string.your_data_delete_wrong_password
                        : R.string.your_data_delete_failed, Toast.LENGTH_LONG).show();
                return;
            }
            Reminders.cancelAll(getApplicationContext());
            FirebaseAuth.getInstance().signOut();
            StatusWidget.clear(getApplicationContext());
            Toast.makeText(getApplicationContext(), R.string.your_data_deleted, Toast.LENGTH_LONG).show();
            Intent intent = new Intent(this, WelcomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        }));
    }

    private void setupDevTools() {
        Intent devTools = new Intent().setClassName(getPackageName(), DEV_TOOLS_ACTIVITY);
        if (getPackageManager().resolveActivity(devTools, 0) == null) return;
        findViewById(R.id.cardDevTools).setVisibility(android.view.View.VISIBLE);
        findViewById(R.id.btnDevTools).setOnClickListener(v -> startActivity(devTools));
    }
}
