
package at.mci.inphase;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.model.TrainingSession;
import at.mci.inphase.model.User;
import at.mci.inphase.model.Workload;
import at.mci.inphase.model.WorkloadItem;

public class TrainingDetailActivity extends AppCompatActivity {

    private WorkloadAdapter workloadAdapter;
    private final List<WorkloadItem> workloadItemList = new ArrayList<>();
    private FirebaseFirestore db;

    private String sessionId;
    private int loadVersion;

    private TextView tvDetailTitle;
    private TextView tvDetailType;
    private TextView tvDetailDate;
    private TextView tvDetailTime;
    private TextView tvDetailDuration;
    private TextView tvDetailNotes;
    private TextView tvDetailStatus;
    private TextView tvNoRatings;

    private MaterialButton btnEditSession;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_training_detail);

        db = FirebaseFirestore.getInstance();

        sessionId = getIntent().getStringExtra("sessionId");

        // Connect session information views
        tvDetailTitle = findViewById(R.id.tvDetailTitle);
        tvDetailType = findViewById(R.id.tvDetailType);
        tvDetailDate = findViewById(R.id.tvDetailDate);
        tvDetailTime = findViewById(R.id.tvDetailTime);
        tvDetailDuration = findViewById(R.id.tvDetailDuration);
        tvDetailNotes = findViewById(R.id.tvDetailNotes);
        tvDetailStatus = findViewById(R.id.tvDetailStatus);

        tvNoRatings = findViewById(R.id.tvNoRatings);
        btnEditSession = findViewById(R.id.btnEditSession);

        RecyclerView rvWorkloads = findViewById(R.id.rvWorkloads);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        // Set up the existing workload RecyclerView
        rvWorkloads.setLayoutManager(new LinearLayoutManager(this));
        workloadAdapter = new WorkloadAdapter(workloadItemList);
        rvWorkloads.setAdapter(workloadAdapter);

        // Editing remains disabled until the edit form is implemented
        btnEditSession.setEnabled(false);
        btnEditSession.setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Reload details when returning to this screen
        loadSessionDetails();
    }

    private boolean isCurrentLoad(int version) {
        return !isFinishing()
                && !isDestroyed()
                && version == loadVersion;
    }

    private void loadSessionDetails() {

        int version = ++loadVersion;

        btnEditSession.setEnabled(false);
        btnEditSession.setVisibility(View.GONE);

        tvDetailTitle.setText(R.string.session_details_loading);
        tvDetailType.setText("");
        tvDetailDate.setText("");
        tvDetailTime.setText("");
        tvDetailDuration.setText("");
        tvDetailNotes.setText("");
        tvDetailStatus.setText("");

        tvNoRatings.setVisibility(View.GONE);

        workloadItemList.clear();
        workloadAdapter.notifyDataSetChanged();

        if (sessionId == null || sessionId.isEmpty()) {
            tvDetailTitle.setText(R.string.session_details_load_error);
            return;
        }

        // Retrieve current session information from Firestore
        db.collection("trainings")
                .document(sessionId)
                .get(Source.SERVER)
                .addOnSuccessListener(doc -> {

                    if (!isCurrentLoad(version)) return;

                    TrainingSession session =
                            doc.toObject(TrainingSession.class);

                    if (session == null
                            || session.getDateTime() <= 0
                            || session.getTeamID() == null) {

                        tvDetailTitle.setText(
                                R.string.session_details_load_error
                        );
                        return;
                    }

                    displaySessionDetails(session);

                    // Load ratings and determine editing eligibility
                    loadWorkloads(session, version);
                })
                .addOnFailureListener(e -> {

                    if (!isCurrentLoad(version)) return;

                    tvDetailTitle.setText(
                            R.string.session_details_load_error
                    );
                });
    }

    private void displaySessionDetails(TrainingSession session) {

        tvDetailTitle.setText(session.getTitle());

        // Session type and corresponding colors
        String type = session.getSessionType();

        if (type == null) {
            type = "";
        }

        tvDetailType.setText(type.replace("_", " "));

        tvDetailType.setTextColor(
                MonthCalendarAdapter.getTrainingColor(type)
        );

        tvDetailType.setBackgroundTintList(
                ColorStateList.valueOf(
                        MonthCalendarAdapter.getTrainingBgColor(type)
                )
        );

        // Format date and scheduled time
        SimpleDateFormat dateFormat = new SimpleDateFormat(
                "EEEE, dd MMMM yyyy",
                Locale.ENGLISH
        );

        SimpleDateFormat timeFormat = new SimpleDateFormat(
                "HH:mm",
                Locale.getDefault()
        );

        Date startDate = new Date(session.getDateTime());

        tvDetailDate.setText(dateFormat.format(startDate));

        String startTime = timeFormat.format(startDate);

        if (session.getPlannedDuration() > 0) {

            Date endDate = new Date(session.calculateEndTime());
            String endTime = timeFormat.format(endDate);

            // Include the end date if the session crosses midnight
            if (!dateFormat.format(startDate).equals(
                    dateFormat.format(endDate))) {

                SimpleDateFormat fullEndFormat =
                        new SimpleDateFormat(
                                "dd.MM.yyyy HH:mm",
                                Locale.getDefault()
                        );

                endTime = fullEndFormat.format(endDate);
            }

            tvDetailTime.setText(getString(
                    R.string.session_time_range,
                    startTime,
                    endTime
            ));

            tvDetailDuration.setText(getString(
                    R.string.session_details_duration,
                    session.getPlannedDuration()
            ));

        } else {

            // Backward compatibility with older sessions
            tvDetailTime.setText(startTime);

            tvDetailDuration.setText(
                    R.string.session_details_duration_unknown
            );
        }

        // Display training notes
        if (session.getNotes() != null
                && !session.getNotes().trim().isEmpty()) {

            tvDetailNotes.setText(session.getNotes());

        } else {

            tvDetailNotes.setText(
                    R.string.session_details_no_notes
            );
        }

        // Determine the current session status
        long now = System.currentTimeMillis();

        if (session.isUpcomingAt(now)) {

            tvDetailStatus.setText(
                    R.string.session_details_upcoming
            );

        } else if (session.isInProgressAt(now)) {

            tvDetailStatus.setText(
                    R.string.session_details_in_progress
            );

        } else {

            tvDetailStatus.setText(
                    R.string.session_details_finished
            );
        }
    }

    private void loadWorkloads(TrainingSession session, int version) {

        String teamId = session.getTeamID();

        tvNoRatings.setText(
                R.string.session_details_ratings_loading
        );
        tvNoRatings.setVisibility(View.VISIBLE);

        // First check whether this session has any ratings
        db.collection("workloads")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("sessionID", sessionId)
                .get(Source.SERVER)
                .addOnSuccessListener(workloadSnaps -> {

                    if (!isCurrentLoad(version)) return;

                    if (workloadSnaps.isEmpty()) {

                        tvNoRatings.setText(
                                R.string.session_details_no_ratings
                        );

                        // Only upcoming sessions without ratings
                        // are eligible for editing
                        boolean canEdit = session.isUpcomingAt(
                                System.currentTimeMillis()
                        );

                        btnEditSession.setVisibility(
                                canEdit ? View.VISIBLE : View.GONE
                        );

                        btnEditSession.setEnabled(canEdit);

                        btnEditSession.setOnClickListener(v -> {

                            // Check eligibility again when the button is clicked
                            if (!session.isUpcomingAt(System.currentTimeMillis())) {
                                loadSessionDetails();
                                return;
                            }

                            Intent intent = new Intent(
                                    TrainingDetailActivity.this,
                                    AddTrainingActivity.class
                            );

                            intent.putExtra(
                                    AddTrainingActivity.EXTRA_EDIT_SESSION_ID,
                                    sessionId
                            );

                            startActivity(intent);
                        });

                        return;
                    }

                    // Sessions with ratings cannot be edited
                    btnEditSession.setVisibility(View.GONE);

                    // Retrieve athlete names for the workload list
                    db.collection("users")
                            .whereEqualTo("teamID", teamId)
                            .whereEqualTo("role", "Athlete")
                            .get()
                            .addOnSuccessListener(userSnaps -> {

                                if (!isCurrentLoad(version)) return;

                                Map<String, String> userNames =
                                        new HashMap<>();

                                for (DocumentSnapshot doc : userSnaps) {

                                    User user = doc.toObject(User.class);

                                    if (user != null) {
                                        userNames.put(
                                                user.getUserID(),
                                                user.getName()
                                        );
                                    }
                                }

                                workloadItemList.clear();

                                for (DocumentSnapshot doc : workloadSnaps) {

                                    Workload workload =
                                            doc.toObject(Workload.class);

                                    if (workload != null) {

                                        String name = userNames.getOrDefault(
                                                workload.getUserID(),
                                                "Unknown"
                                        );

                                        workloadItemList.add(
                                                new WorkloadItem(name, workload)
                                        );
                                    }
                                }

                                workloadAdapter.notifyDataSetChanged();

                                tvNoRatings.setVisibility(View.GONE);
                            })
                            .addOnFailureListener(e -> {

                                if (!isCurrentLoad(version)) return;

                                showRatingsError();
                            });
                })
                .addOnFailureListener(e -> {

                    if (!isCurrentLoad(version)) return;

                    showRatingsError();
                });
    }

    private void showRatingsError() {

        tvNoRatings.setText(
                R.string.session_details_ratings_error
        );

        tvNoRatings.setVisibility(View.VISIBLE);

        btnEditSession.setEnabled(false);
        btnEditSession.setVisibility(View.GONE);
    }
}
