package at.mci.inphase;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Locale;
import java.util.UUID;

import at.mci.inphase.model.Team;
import at.mci.inphase.model.TeamCodes;
import at.mci.inphase.model.User;

public class RegisterActivity extends AppCompatActivity {

    private EditText etName, etEmail, etPassword, etTeamCode, etTeamName;
    private RadioButton rbCoach;
    private Button btnRegister;
    private ProgressBar progressBar;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        etName = findViewById(R.id.etName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etTeamCode = findViewById(R.id.etTeamCode);
        etTeamName = findViewById(R.id.etTeamName);
        View tilTeamCode = findViewById(R.id.tilTeamCode);
        View tilTeamName = findViewById(R.id.tilTeamName);
        RadioGroup rgRole = findViewById(R.id.rgRole);
        rbCoach = findViewById(R.id.rbCoach);
        btnRegister = findViewById(R.id.btnRegister);
        Button btnBackToLogin = findViewById(R.id.btnBackToLogin);
        progressBar = findViewById(R.id.progressBar);

        // Switch input fields depending on the role
        rgRole.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rbCoach) {
                tilTeamName.setVisibility(View.VISIBLE);
                tilTeamCode.setVisibility(View.GONE);
            } else {
                tilTeamName.setVisibility(View.GONE);
                tilTeamCode.setVisibility(View.VISIBLE);
            }
        });

        btnRegister.setOnClickListener(v -> performRegistration());
        btnBackToLogin.setOnClickListener(v -> finish());
    }

    private void performRegistration() {
        String name = etName.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String password = etPassword.getText().toString().trim();
        boolean isCoach = rbCoach.isChecked();

        if (TextUtils.isEmpty(name) || TextUtils.isEmpty(email) || TextUtils.isEmpty(password)) {
            Toast.makeText(this, "Please fill in all required fields.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (password.length() < 6) {
            Toast.makeText(this, "Password must be at least 6 characters.", Toast.LENGTH_SHORT).show();
            return;
        }

        progressBar.setVisibility(View.VISIBLE);
        btnRegister.setEnabled(false);

        if (isCoach) {
            String teamName = etTeamName.getText().toString().trim();
            if (TextUtils.isEmpty(teamName)) {
                Toast.makeText(this, "Please enter a team name.", Toast.LENGTH_SHORT).show();
                progressBar.setVisibility(View.GONE);
                btnRegister.setEnabled(true);
                return;
            }
            registerCoachWithNewTeam(name, email, password, teamName);
        } else {
            String teamCode = etTeamCode.getText().toString().trim();
            if (TextUtils.isEmpty(teamCode)) {
                Toast.makeText(this, "Please enter the team code.", Toast.LENGTH_SHORT).show();
                progressBar.setVisibility(View.GONE);
                btnRegister.setEnabled(true);
                return;
            }
            registerAthleteWithTeamCode(name, email, password, teamCode);
        }
    }

    /** Order matters for the Firestore rules: team, then team code, then the coach's profile. */
    private void registerCoachWithNewTeam(String name, String email, String password, String teamName) {
        mAuth.createUserWithEmailAndPassword(email, password).addOnCompleteListener(task -> {
            if (!task.isSuccessful() || task.getResult() == null || task.getResult().getUser() == null) {
                showError(task.getException() != null ? task.getException().getMessage() : "Sign-up failed");
                return;
            }

            String userId = task.getResult().getUser().getUid();
            String teamId = db.collection("teams").document().getId();
            String inviteCode = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);

            Team newTeam = new Team(teamId, teamName, inviteCode);
            newTeam.getCoachID().add(userId);

            db.collection("teams").document(teamId).set(newTeam)
                    .continueWithTask(t -> {
                        if (!t.isSuccessful()) throw t.getException();
                        return db.collection("teamCodes").document(inviteCode).set(TeamCodes.entry(inviteCode, teamId));
                    })
                    .addOnSuccessListener(aVoid -> {
                        User user = new User(userId, name, email, User.ROLE_COACH, teamId);
                        saveUserAndFinish(user);
                    })
                    .addOnFailureListener(e -> rollBackSignUp(e.getMessage()));
        });
    }

    /**
     * The team code is checked after the account exists: team codes are only readable by
     * signed-in users. If the code is wrong, the new account is deleted again.
     */
    private void registerAthleteWithTeamCode(String name, String email, String password, String teamCode) {
        String code = teamCode.trim().toUpperCase(Locale.ROOT);
        mAuth.createUserWithEmailAndPassword(email, password).addOnCompleteListener(authTask -> {
            if (!authTask.isSuccessful() || authTask.getResult() == null || authTask.getResult().getUser() == null) {
                showError(authTask.getException() != null ? authTask.getException().getMessage() : "Sign-up failed");
                return;
            }
            String userId = authTask.getResult().getUser().getUid();

            db.collection("teamCodes").document(code).get().addOnCompleteListener(codeTask -> {
                String teamId = codeTask.isSuccessful() && codeTask.getResult() != null
                        ? codeTask.getResult().getString("teamID") : null;
                if (teamId == null) {
                    rollBackSignUp("Invalid team code.");
                    return;
                }
                User user = new User(userId, name, email, User.ROLE_ATHLETE, teamId);
                user.setJoinCode(code);
                saveUserAndFinish(user);
            });
        });
    }

    /** Deletes the just-created account so the athlete can try again with the same email. */
    private void rollBackSignUp(String message) {
        FirebaseUser created = mAuth.getCurrentUser();
        if (created != null) {
            created.delete().addOnCompleteListener(t -> showError(message));
        } else {
            showError(message);
        }
    }

    private void saveUserAndFinish(User user) {
        db.collection("users").document(user.getUserID()).set(user).addOnSuccessListener(aVoid -> {
            progressBar.setVisibility(View.GONE);
            Toast.makeText(RegisterActivity.this, "Signed up!", Toast.LENGTH_SHORT).show();
            // Route to the matching role
            Intent intent;
            if (User.ROLE_COACH.equals(user.getRole())) {
                intent = new Intent(RegisterActivity.this, CoachMainActivity.class);
            } else {
                intent = new Intent(RegisterActivity.this, AthleteMainActivity.class);
            }
            startActivity(intent);
            finish();
        }).addOnFailureListener(e -> rollBackSignUp(e.getMessage()));
    }

    private void showError(String message) {
        progressBar.setVisibility(View.GONE);
        btnRegister.setEnabled(true);
        Toast.makeText(this, "Error: " + message, Toast.LENGTH_LONG).show();
    }
}
