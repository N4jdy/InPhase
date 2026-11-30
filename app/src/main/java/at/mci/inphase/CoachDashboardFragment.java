package at.mci.inphase;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.health.DailyStatus;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.model.AthleteStatusItem;
import at.mci.inphase.model.User;

/**
 * Coach dashboard: team status for today, filter bar (All, Ready, Limited, Rest) and the athlete
 * list sorted by need (red, yellow, no check-in, no statement yet, green).
 *
 * Reads only dailyStatus documents, which each athlete's app writes with her privacy settings
 * applied. The coach never reads check-ins (readiness) or cycle data.
 */
public class CoachDashboardFragment extends Fragment {

    private static final String TAG = "CoachDashboard";

    private TextView tvTeamReadinessStatus;
    private TextView tvTeamReadinessSubtext;
    private CircularProgressIndicator progressTeamReadiness;
    private TextView tvTeamScoreValue;

    // Filter Chips
    private LinearLayout chipFilterAll, chipFilterGreen, chipFilterYellow, chipFilterRed;
    private TextView tvFilterAllTitle, tvFilterAllBadge;
    private TextView tvFilterGreenTitle, tvFilterYellowTitle, tvFilterRedTitle;
    private TextView tvDisplayedCountBadge, tvResetFilterLink;

    private MaterialCardView cardPendingCheckins;
    private TextView tvPendingCountBadge, tvPendingSubtext;

    private AthleteAdapter athleteAdapter;
    private final List<AthleteStatusItem> fullAthleteList = new ArrayList<>();
    private final List<AthleteStatusItem> displayedAthleteList = new ArrayList<>();

    private StatusLevel selectedFilter = null; // null = all

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_coach_dashboard, container, false);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        tvTeamReadinessStatus = view.findViewById(R.id.tvTeamReadinessStatus);
        tvTeamReadinessSubtext = view.findViewById(R.id.tvTeamReadinessSubtext);
        progressTeamReadiness = view.findViewById(R.id.progressTeamReadiness);
        tvTeamScoreValue = view.findViewById(R.id.tvTeamScoreValue);

        // Chips
        chipFilterAll = view.findViewById(R.id.chipFilterAll);
        chipFilterGreen = view.findViewById(R.id.chipFilterGreen);
        chipFilterYellow = view.findViewById(R.id.chipFilterYellow);
        chipFilterRed = view.findViewById(R.id.chipFilterRed);

        tvFilterAllTitle = view.findViewById(R.id.tvFilterAllTitle);
        tvFilterAllBadge = view.findViewById(R.id.tvFilterAllBadge);
        tvFilterGreenTitle = view.findViewById(R.id.tvFilterGreenTitle);
        tvFilterYellowTitle = view.findViewById(R.id.tvFilterYellowTitle);
        tvFilterRedTitle = view.findViewById(R.id.tvFilterRedTitle);

        tvDisplayedCountBadge = view.findViewById(R.id.tvDisplayedCountBadge);
        tvResetFilterLink = view.findViewById(R.id.tvResetFilterLink);

        cardPendingCheckins = view.findViewById(R.id.cardPendingCheckins);
        tvPendingCountBadge = view.findViewById(R.id.tvPendingCountBadge);
        tvPendingSubtext = view.findViewById(R.id.tvPendingSubtext);
        MaterialButton btnRemindPending = view.findViewById(R.id.btnRemindPending);

        RecyclerView rvAthletes = view.findViewById(R.id.rvAthletes);
        rvAthletes.setLayoutManager(new LinearLayoutManager(getContext()));
        athleteAdapter = new AthleteAdapter(displayedAthleteList, athlete -> {
            Intent intent = new Intent(getActivity(), AthleteDetailActivity.class);
            intent.putExtra("athleteId", athlete.getUserID());
            intent.putExtra("athleteName", athlete.getName());
            startActivity(intent);
        });
        rvAthletes.setAdapter(athleteAdapter);

        // Click listeners for filter chips
        chipFilterAll.setOnClickListener(v -> toggleFilter(null));
        chipFilterGreen.setOnClickListener(v -> toggleFilter(StatusLevel.GREEN));
        chipFilterYellow.setOnClickListener(v -> toggleFilter(StatusLevel.YELLOW));
        chipFilterRed.setOnClickListener(v -> toggleFilter(StatusLevel.RED));
        tvResetFilterLink.setOnClickListener(v -> toggleFilter(null));

        // No push notifications yet: show who is missing so the coach can ask in person
        btnRemindPending.setText(R.string.coach_pending_show);
        btnRemindPending.setOnClickListener(v -> showPendingAthletes());

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadDashboardData();
    }

    private void toggleFilter(StatusLevel level) {
        if (level == selectedFilter) {
            selectedFilter = null; // Toggle off -> back to all
        } else {
            selectedFilter = level;
        }
        applyCurrentFilter();
    }

    private void applyCurrentFilter() {
        displayedAthleteList.clear();

        // Reset all chip styles to white outlined
        chipFilterAll.setBackgroundResource(R.drawable.bg_chip_white_outlined);
        tvFilterAllTitle.setTextColor(Color.parseColor("#334155"));

        chipFilterGreen.setBackgroundResource(R.drawable.bg_chip_white_outlined);
        tvFilterGreenTitle.setTextColor(Color.parseColor("#334155"));

        chipFilterYellow.setBackgroundResource(R.drawable.bg_chip_white_outlined);
        tvFilterYellowTitle.setTextColor(Color.parseColor("#334155"));

        chipFilterRed.setBackgroundResource(R.drawable.bg_chip_white_outlined);
        tvFilterRedTitle.setTextColor(Color.parseColor("#334155"));

        // Highlight selected chip
        if (selectedFilter == null) {
            chipFilterAll.setBackgroundResource(R.drawable.bg_chip_dark_active);
            tvFilterAllTitle.setTextColor(Color.WHITE);
            displayedAthleteList.addAll(fullAthleteList);
        } else {
            for (AthleteStatusItem item : fullAthleteList) {
                if (selectedFilter == item.getLevel()) {
                    displayedAthleteList.add(item);
                }
            }

            switch (selectedFilter) {
                case GREEN:
                    chipFilterGreen.setBackgroundResource(R.drawable.bg_chip_dark_active);
                    tvFilterGreenTitle.setTextColor(Color.WHITE);
                    break;
                case YELLOW:
                    chipFilterYellow.setBackgroundResource(R.drawable.bg_chip_dark_active);
                    tvFilterYellowTitle.setTextColor(Color.WHITE);
                    break;
                case RED:
                    chipFilterRed.setBackgroundResource(R.drawable.bg_chip_dark_active);
                    tvFilterRedTitle.setTextColor(Color.WHITE);
                    break;
                default:
                    break;
            }
        }

        // Who needs attention first, then alphabetically
        displayedAthleteList.sort(Comparator.comparingInt(AthleteStatusItem::needRank)
                .thenComparing(item -> nameOf(item), String.CASE_INSENSITIVE_ORDER));

        tvDisplayedCountBadge.setText(String.format(Locale.getDefault(), "%d shown", displayedAthleteList.size()));
        athleteAdapter.notifyDataSetChanged();
    }

    private void loadDashboardData() {
        if (mAuth.getCurrentUser() == null) return;
        String coachId = mAuth.getCurrentUser().getUid();

        db.collection("users").document(coachId).get().addOnSuccessListener(coachDoc -> {
            if (!coachDoc.exists()) return;
            String teamId = coachDoc.getString("teamID");

            loadAthletesAndStatus(teamId);
        });
    }

    private void loadAthletesAndStatus(String teamId) {
        if (teamId == null) return;
        String today = LocalDate.now().toString();

        // Both queries filter by teamID, so the security rules can verify the coach's access
        Task<QuerySnapshot> athletesTask = db.collection("users")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("role", User.ROLE_ATHLETE)
                .get();
        Task<QuerySnapshot> statusTask = db.collection("dailyStatus")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("date", today)
                .get();

        Tasks.whenAllComplete(athletesTask, statusTask).addOnCompleteListener(done -> {
            if (!isAdded()) return;
            if (!athletesTask.isSuccessful()) {
                Log.w(TAG, "Could not load athletes", athletesTask.getException());
                return;
            }
            Map<String, DailyStatus> statusByUser = new HashMap<>();
            if (statusTask.isSuccessful()) {
                for (DocumentSnapshot doc : statusTask.getResult()) {
                    DailyStatus status = doc.toObject(DailyStatus.class);
                    if (status != null && status.getUserID() != null) statusByUser.put(status.getUserID(), status);
                }
            } else {
                Log.w(TAG, "Could not load daily status", statusTask.getException());
            }

            fullAthleteList.clear();
            for (DocumentSnapshot doc : athletesTask.getResult()) {
                User athlete = doc.toObject(User.class);
                if (athlete == null) continue;
                AthleteStatusItem item = new AthleteStatusItem(athlete);
                item.setStatus(statusByUser.get(athlete.getUserID()));
                fullAthleteList.add(item);
            }
            updateStatistics();
            applyCurrentFilter();
        });
    }

    private void updateStatistics() {
        int green = 0, yellow = 0, red = 0, checkedIn = 0;
        for (AthleteStatusItem item : fullAthleteList) {
            if (item.hasCheckedInToday()) checkedIn++;
            switch (item.getLevel()) {
                case GREEN: green++; break;
                case YELLOW: yellow++; break;
                case RED: red++; break;
                default: break;
            }
        }
        int total = fullAthleteList.size();
        int pending = total - checkedIn;

        tvFilterAllBadge.setText(String.format(Locale.ENGLISH, "%d", total));
        tvFilterGreenTitle.setText(getString(R.string.coach_filter_green_format, green));
        tvFilterYellowTitle.setText(getString(R.string.coach_filter_yellow_format, yellow));
        tvFilterRedTitle.setText(getString(R.string.coach_filter_red_format, red));

        // Ring: share of athletes who checked in today
        int percent = total == 0 ? 0 : Math.round(100f * checkedIn / total);
        progressTeamReadiness.setProgressCompat(percent, true);
        tvTeamScoreValue.setText(String.format(Locale.ENGLISH, "%d/%d", checkedIn, total));
        tvTeamReadinessStatus.setText(getString(R.string.coach_team_checked_in_format, checkedIn, total));
        tvTeamReadinessSubtext.setText(total == 0
                ? getString(R.string.coach_team_empty)
                : getString(R.string.coach_team_levels_format, red, yellow, green));

        if (pending > 0) {
            cardPendingCheckins.setVisibility(View.VISIBLE);
            tvPendingCountBadge.setText(String.format(Locale.ENGLISH, "%d", pending));
            tvPendingSubtext.setText(getResources().getQuantityString(R.plurals.coach_pending_format, pending, pending));
        } else {
            cardPendingCheckins.setVisibility(View.GONE);
        }
    }

    private void showPendingAthletes() {
        List<String> names = new ArrayList<>();
        for (AthleteStatusItem item : fullAthleteList) {
            if (!item.hasCheckedInToday()) names.add(nameOf(item));
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.coach_pending_title)
                .setMessage(names.isEmpty() ? getString(R.string.coach_pending_none) : TextUtils.join("\n", names))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private static String nameOf(AthleteStatusItem item) {
        User athlete = item.getAthlete();
        return athlete == null || athlete.getName() == null ? "" : athlete.getName();
    }
}
