package me.dreamvoid.mtweaks.preferences;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.SwitchPreference;

import me.dreamvoid.mtweaks.R;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Logger;

/**
 * 开启后点击条目打开“文件”应用，用于触发其进程启动并应用桌面图标状态。
 */
public class DocumentsUiLauncherSwitchPreference extends SwitchPreference {

    private static final String FILES_ACTIVITY = "com.android.documentsui.files.FilesActivity";

    public DocumentsUiLauncherSwitchPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_documents_ui_launcher);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View itemView = holder.itemView;
        boolean enabled = isEnabled();
        boolean checked = isChecked();

        View divider = holder.findViewById(R.id.preference_divider);
        if (divider != null) {
            divider.setVisibility(checked ? View.VISIBLE : View.GONE);
        }

        View content = holder.findViewById(R.id.preference_content);
        View switchArea = holder.findViewById(R.id.preference_switch_area);
        if (checked) {
            itemView.setOnClickListener(null);
            itemView.setClickable(false);
            itemView.setFocusable(false);
            if (content != null) {
                content.setOnClickListener(enabled ? v -> openFiles() : null);
                content.setClickable(enabled);
                content.setFocusable(enabled);
            }
            if (switchArea != null) {
                switchArea.setOnClickListener(enabled ? v -> toggle() : null);
                switchArea.setClickable(enabled);
                switchArea.setFocusable(enabled);
            }
        } else {
            if (content != null) {
                content.setOnClickListener(null);
                content.setClickable(false);
                content.setFocusable(false);
            }
            if (switchArea != null) {
                switchArea.setOnClickListener(null);
                switchArea.setClickable(false);
                switchArea.setFocusable(false);
            }
            itemView.setOnClickListener(enabled ? v -> toggle() : null);
            itemView.setClickable(enabled);
            itemView.setFocusable(enabled);
        }
    }

    private void toggle() {
        super.onClick();
    }

    private void openFiles() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(new ComponentName(PackageNames.GOOGLE_DOCUMENTS_UI, FILES_ACTIVITY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Logger.w("Can't open DocumentsUI FilesActivity: " + e);
        }
    }
}
