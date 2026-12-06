package at.mci.inphase.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;

import at.mci.inphase.R;

/**
 * Styled Material 3 dialog for future date and expired time window warnings,
 * matching the InPhase app layout (caps overline header, rounded card, pill buttons).
 */
public final class WarningDialog {

    private WarningDialog() {
    }

    public static void showFutureDateWarning(Context context, @Nullable Runnable onClosed) {
        show(context,
                R.drawable.ic_lock,
                context.getString(R.string.future_date_overline),
                context.getString(R.string.future_date_warning_title),
                context.getString(R.string.future_date_warning_message),
                context.getString(R.string.dialog_button_ok),
                null,
                onClosed,
                null);
    }

    public static void showPastLimitWarning(Context context, @Nullable Runnable onClosed, @Nullable Runnable onNavigateSettings) {
        show(context,
                R.drawable.ic_lock,
                context.getString(R.string.past_limit_overline),
                context.getString(R.string.past_limit_warning_title),
                context.getString(R.string.past_limit_warning_message),
                context.getString(R.string.past_limit_action_reminders),
                context.getString(R.string.dialog_button_ok),
                onNavigateSettings,
                onClosed);
    }

    public static void show(Context context,
                            int iconResId,
                            String overline,
                            String title,
                            String message,
                            String primaryBtnText,
                            @Nullable String secondaryBtnText,
                            @Nullable Runnable primaryAction,
                            @Nullable Runnable secondaryAction) {

        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_warning, null);

        ImageView imgIcon = dialogView.findViewById(R.id.imgDialogIcon);
        TextView tvOverline = dialogView.findViewById(R.id.tvDialogOverline);
        TextView tvTitle = dialogView.findViewById(R.id.tvDialogTitle);
        TextView tvMessage = dialogView.findViewById(R.id.tvDialogMessage);
        MaterialButton btnPrimary = dialogView.findViewById(R.id.btnDialogPrimary);
        MaterialButton btnSecondary = dialogView.findViewById(R.id.btnDialogSecondary);

        if (iconResId != 0) {
            imgIcon.setImageResource(iconResId);
        }
        tvOverline.setText(overline);
        tvTitle.setText(title);
        tvMessage.setText(message);
        btnPrimary.setText(primaryBtnText);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(dialogView)
                .setCancelable(false)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        btnPrimary.setOnClickListener(v -> {
            dialog.dismiss();
            if (primaryAction != null) {
                primaryAction.run();
            }
        });

        if (secondaryBtnText != null) {
            btnSecondary.setVisibility(View.VISIBLE);
            btnSecondary.setText(secondaryBtnText);
            btnSecondary.setOnClickListener(v -> {
                dialog.dismiss();
                if (secondaryAction != null) {
                    secondaryAction.run();
                }
            });
        } else {
            btnSecondary.setVisibility(View.GONE);
        }

        dialog.show();
    }
}
