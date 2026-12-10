package de.offlinekonverter.videotomp3;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** Einstellungen: Oberflächensprache (eingeklappte Liste) und Debug-Protokoll. */
public class SettingsActivity extends BaseActivity {

    private static final String TAG = "Settings";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusTicker = new Runnable() {
        @Override public void run() {
            refreshLogStatus();
            handler.postDelayed(this, 5000L);
        }
    };

    private RadioGroup languageGroup;
    private ImageView languageArrow;
    private TextView languageCurrent;
    private TextView logStatus;
    private TextView logFilesInfo;
    private Switch logManualSwitch;
    private EditText logMinutesEdit;
    private CheckBox logPermanentCheck;
    private boolean updatingUi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());

        languageGroup   = findViewById(R.id.languageGroup);
        languageArrow   = findViewById(R.id.languageArrow);
        languageCurrent = findViewById(R.id.languageCurrent);
        logStatus       = findViewById(R.id.logStatus);
        logFilesInfo    = findViewById(R.id.logFilesInfo);
        logManualSwitch = findViewById(R.id.logManualSwitch);
        logMinutesEdit  = findViewById(R.id.logMinutesEdit);
        logPermanentCheck = findViewById(R.id.logPermanentCheck);

        setUpLanguageList();
        setUpLogControls();

        TextView about = findViewById(R.id.aboutVersion);
        about.setText(getString(R.string.app_name) + "  ·  " + getString(R.string.about_version, versionName()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLogStatus();
        handler.postDelayed(statusTicker, 5000L);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(statusTicker);
        super.onPause();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Sprache
    // ─────────────────────────────────────────────────────────────────────

    private void setUpLanguageList() {
        String current = LocaleHelper.getLanguage(this);
        languageCurrent.setText(LocaleHelper.nativeName(current));
        int pad = Math.round(10 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < LocaleHelper.CODES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(LocaleHelper.CODES[i]);
            rb.setText(LocaleHelper.NATIVE_NAMES[i]);
            rb.setTextSize(16);
            rb.setTextColor(getColor(R.color.ink));
            rb.setButtonTintList(getColorStateList(R.color.primary));
            rb.setPadding(pad, pad, pad, pad);
            rb.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
            languageGroup.addView(rb);
            if (LocaleHelper.CODES[i].equals(current)) rb.setChecked(true);
        }
        languageGroup.setOnCheckedChangeListener((group, checkedId) -> {
            RadioButton rb = group.findViewById(checkedId);
            if (rb == null) return;
            String code = (String) rb.getTag();
            if (code == null || code.equals(LocaleHelper.getLanguage(this))) return;
            DebugLog.i(TAG, "UI language changed to " + code);
            LocaleHelper.setLanguage(this, code);
            recreate();
        });
        findViewById(R.id.languageToggle).setOnClickListener(v -> {
            boolean show = languageGroup.getVisibility() != View.VISIBLE;
            languageGroup.setVisibility(show ? View.VISIBLE : View.GONE);
            languageArrow.setRotation(show ? 180f : 0f);
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    // Debug-Protokoll
    // ─────────────────────────────────────────────────────────────────────

    private void setUpLogControls() {
        updatingUi = true;
        logManualSwitch.setChecked(DebugLog.isManual(this));
        int minutes = DebugLog.afterStartMinutes(this);
        boolean permanent = minutes == DebugLog.PERMANENT;
        logPermanentCheck.setChecked(permanent);
        logMinutesEdit.setText(permanent ? String.valueOf(AppSettings.DEFAULT_LOG_AFTER_START_MIN)
                : String.valueOf(minutes));
        logMinutesEdit.setEnabled(!permanent);
        updatingUi = false;

        logManualSwitch.setOnCheckedChangeListener((b, on) -> {
            if (updatingUi) return;
            DebugLog.setManual(this, on);
            refreshLogStatus();
        });
        logPermanentCheck.setOnCheckedChangeListener((b, on) -> {
            if (updatingUi) return;
            logMinutesEdit.setEnabled(!on);
            DebugLog.setAfterStartMinutes(this, on ? DebugLog.PERMANENT : parseMinutes());
            refreshLogStatus();
        });
        logMinutesEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (updatingUi || logPermanentCheck.isChecked()) return;
                String t = s.toString().trim();
                if (t.isEmpty()) return;
                DebugLog.setAfterStartMinutes(SettingsActivity.this, parseMinutes());
                refreshLogStatus();
            }
        });

        ((Button) findViewById(R.id.logViewButton)).setOnClickListener(v -> LogActions.show(this));
        ((Button) findViewById(R.id.logSaveButton)).setOnClickListener(v -> LogActions.startSave(this, false));
        ((Button) findViewById(R.id.logSaveAllButton)).setOnClickListener(v -> LogActions.startSave(this, true));
        ((Button) findViewById(R.id.logDeleteButton)).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle(R.string.log_delete)
                        .setMessage(R.string.log_delete_confirm)
                        .setPositiveButton(R.string.log_delete, (d, w) -> {
                            DebugLog.deleteAll();
                            Toast.makeText(this, R.string.log_deleted, Toast.LENGTH_SHORT).show();
                            refreshLogStatus();
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show());
    }

    private int parseMinutes() {
        try {
            int v = Integer.parseInt(logMinutesEdit.getText().toString().trim());
            return Math.max(0, v);
        } catch (NumberFormatException e) {
            return AppSettings.DEFAULT_LOG_AFTER_START_MIN;
        }
    }

    private void refreshLogStatus() {
        DebugLog.Reason r = DebugLog.activeReason();
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale);
        String text;
        switch (r) {
            case MANUAL:
                text = getString(R.string.log_status_manual);
                break;
            case FIRST_24H:
                text = getString(R.string.log_status_install, df.format(new Date(DebugLog.activeUntil(r))));
                break;
            case PERMANENT:
                text = getString(R.string.log_status_permanent);
                break;
            case AFTER_START:
                text = getString(R.string.log_status_after_start, df.format(new Date(DebugLog.activeUntil(r))));
                break;
            default:
                text = getString(R.string.log_status_inactive);
        }
        logStatus.setText(text);
        logFilesInfo.setText(getString(R.string.log_files_info, DebugLog.listLogs().length,
                Ui.formatBytes(DebugLog.totalSize(), locale)));
    }

    private String versionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        LogActions.handleResult(this, requestCode, resultCode, data);
    }
}
