package at.mci.inphase;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.EnumMap;
import java.util.Map;

import at.mci.inphase.health.DailyStatusSync;
import at.mci.inphase.health.PrivacySettings;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.SharingLevel;
import at.mci.inphase.ui.ToggleStyle;

/**
 * Dedicated Subcategory Activity for Privacy & Sharing settings.
 */
public class PrivacySettingsActivity extends AppCompatActivity {

    private LinearLayout layoutPrivacyDomains;
    private ProgressBar pbPrivacy;
    private final Map<Domain, SharingLevel> sharing = new EnumMap<>(Domain.class);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_privacy_settings);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        layoutPrivacyDomains = findViewById(R.id.layoutPrivacyDomains);
        pbPrivacy = findViewById(R.id.pbPrivacy);

        loadPrivacy();
    }

    private void loadPrivacy() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        Handler main = new Handler(Looper.getMainLooper());
        PrivacySettings.load(user.getUid()).thenAccept(loaded -> main.post(() -> {
            if (isFinishing()) return;
            sharing.clear();
            sharing.putAll(loaded);
            if (pbPrivacy != null) {
                pbPrivacy.setVisibility(View.GONE);
            }
            buildPrivacyRows();
        }));
    }

    private void buildPrivacyRows() {
        layoutPrivacyDomains.removeAllViews();
        Context context = this;
        int dp = Math.round(getResources().getDisplayMetrics().density);
        for (Domain domain : Domain.values()) {
            TextView title = new TextView(context);
            title.setText(domain.label);
            title.setTextSize(15);
            title.setTypeface(title.getTypeface(), Typeface.BOLD);
            title.setTextColor(getColor(R.color.text_dark));
            title.setPadding(0, 18 * dp, 0, 0);
            layoutPrivacyDomains.addView(title);

            TextView desc = new TextView(context);
            desc.setText(privacyDescription(domain));
            desc.setTextSize(12);
            desc.setTextColor(getColor(R.color.text_light_gray));
            desc.setPadding(0, 2 * dp, 0, 8 * dp);
            layoutPrivacyDomains.addView(desc);

            MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(context);
            group.setSingleSelection(true);
            group.setSelectionRequired(true);
            for (SharingLevel level : SharingLevel.values()) {
                MaterialButton button = new MaterialButton(context);
                button.setId(View.generateViewId());
                ToggleStyle.apply(button);
                button.setTag(level);
                button.setText(optionLabel(level));
                button.setTextSize(12);
                button.setMinWidth(0);
                button.setMinimumWidth(0);
                button.setPadding(4 * dp, 0, 4 * dp, 0);
                group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (level == sharing.get(domain)) group.check(button.getId());
            }
            layoutPrivacyDomains.addView(group, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView explain = new TextView(this);
            explain.setTextSize(12);
            explain.setTextColor(getColor(R.color.forest_green));
            explain.setPadding(0, 4 * dp, 0, 0);
            explain.setText(optionExplanation(sharing.get(domain)));
            layoutPrivacyDomains.addView(explain);

            group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
                if (!isChecked) return;
                SharingLevel level = (SharingLevel) g.findViewById(checkedId).getTag();
                if (level == sharing.get(domain)) return;
                explain.setText(optionExplanation(level));
                sharing.put(domain, level);
                savePrivacy();
            });
        }
    }

    private void savePrivacy() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        Handler main = new Handler(Looper.getMainLooper());
        PrivacySettings.save(user.getUid(), new EnumMap<>(sharing)).whenComplete((done, error) -> main.post(() -> {
            if (error != null) {
                Toast.makeText(this, R.string.privacy_save_failed, Toast.LENGTH_LONG).show();
                return;
            }
            DailyStatusSync.refreshToday(getApplicationContext());
            Toast.makeText(this, R.string.privacy_saved, Toast.LENGTH_SHORT).show();
        }));
    }

    private static int privacyDescription(Domain domain) {
        switch (domain) {
            case SUBJECTIVE: return R.string.privacy_desc_subjective;
            case VITAL: return R.string.privacy_desc_vital;
            default: return R.string.privacy_desc_load;
        }
    }

    private static int optionLabel(SharingLevel level) {
        switch (level) {
            case SHARED: return R.string.privacy_option_shared;
            case WARNING_ONLY: return R.string.privacy_option_warning;
            default: return R.string.privacy_option_private;
        }
    }

    private static int optionExplanation(SharingLevel level) {
        if (level == null) level = SharingLevel.PRIVATE;
        switch (level) {
            case SHARED: return R.string.privacy_explain_shared;
            case WARNING_ONLY: return R.string.privacy_explain_warning;
            default: return R.string.privacy_explain_private;
        }
    }
}
