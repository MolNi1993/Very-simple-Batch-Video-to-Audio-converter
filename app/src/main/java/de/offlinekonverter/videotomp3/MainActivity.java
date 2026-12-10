package de.offlinekonverter.videotomp3;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Hauptbildschirm: Dateien wählen, Format/Qualität/Optionen festlegen,
 * Zielordner wählen und die Stapelkonvertierung starten.
 *
 * Die eigentliche Arbeit erledigt {@link ConversionService} im Hintergrund;
 * diese Activity zeigt nur den gemeinsamen Zustand aus {@link JobState} an.
 */
public class MainActivity extends BaseActivity implements JobState.Listener {

    private static final String TAG = "Main";

    private static final int REQUEST_FILES  = 1001;
    private static final int REQUEST_FOLDER = 1002;
    private static final int REQUEST_NOTIFICATIONS = 1003;

    private static final int[] BITRATES = {128, 192, 256, 320};
    private static final int DEFAULT_BITRATE_INDEX = 1;

    private static final int MENU_SETTINGS = 1;
    private static final int MENU_LOG_VIEW = 2;
    private static final int MENU_LOG_SAVE = 3;
    private static final int MENU_RESET = 4;
    private static final int MENU_EXIT = 5;

    private final JobState st = JobState.INSTANCE;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refreshProgress();
            if (st.running) handler.postDelayed(this, 1000L);
        }
    };
    private boolean tickerRunning;

    // UI-Elemente
    private Button selectFilesButton;
    private Button clearButton;
    private Button selectFolderButton;
    private Button convertButton;
    private Button stopButton;
    private Button resetButton;
    private Button exitButton;
    private ImageButton menuButton;
    private TextView fileCountText;
    private TextView folderText;
    private TextView progressTitle;
    private TextView progressDetail;
    private TextView progressPercent;
    private TextView progressElapsed;
    private TextView progressRemaining;
    private LinearLayout fileList;
    private LinearLayout progressPanel;
    private ProgressBar progressBar;
    private Spinner bitrateSpinner;
    private Spinner outputFormatSpinner;
    private CheckBox cutEnabledCheckBox;
    private LinearLayout cutParamsLayout;
    private EditText cutStartMinEdit;
    private EditText cutStartSecEdit;
    private EditText cutEndMinEdit;
    private EditText cutEndSecEdit;
    private CheckBox splitEnabledCheckBox;
    private LinearLayout splitParamsLayout;
    private EditText splitMinutesEdit;

    private Uri outputTreeUri;
    /** true, wenn diese Activity gleich zur Sprachwahl weitergeleitet wurde. */
    private boolean redirected;

    // ─────────────────────────────────────────────────────────────────────────
    // Lebenszyklus
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // GitHub-Ausführung: beim allerersten Start zuerst die Sprache wählen lassen.
        if (BuildConfig.LANGUAGE_PICKER_ON_FIRST_START && !LocaleHelper.hasChosenLanguage(this)) {
            redirected = true;
            startActivity(new Intent(this, LanguagePickerActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_main);
        bindViews();
        configureOutputFormats();
        configureBitrates();
        restoreOutputFolder();

        if (st.items.isEmpty() && !st.running && savedInstanceState != null) {
            ArrayList<Uri> restored = savedInstanceState.getParcelableArrayList("selected_uris");
            if (restored != null) for (Uri uri : restored) addUriIfNew(uri);
        }

        selectFilesButton.setOnClickListener(v -> openFilePicker());
        selectFolderButton.setOnClickListener(v -> openFolderPicker());
        clearButton.setOnClickListener(v -> clearSelection());
        convertButton.setOnClickListener(v -> startBatch());
        stopButton.setOnClickListener(v -> requestStop());
        resetButton.setOnClickListener(v -> confirmReset());
        exitButton.setOnClickListener(v -> confirmExit());
        menuButton.setOnClickListener(this::showMenu);

        cutEnabledCheckBox.setOnCheckedChangeListener((btn, checked) ->
                cutParamsLayout.setVisibility(checked ? View.VISIBLE : View.GONE));
        splitEnabledCheckBox.setOnCheckedChangeListener((btn, checked) ->
                splitParamsLayout.setVisibility(checked ? View.VISIBLE : View.GONE));

        DebugLog.i(TAG, "Main screen created, UI language " + LocaleHelper.getLanguage(this));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (redirected) return;
        st.addListener(this);
        refreshAll();
    }

    @Override
    protected void onStop() {
        st.removeListener(this);
        stopTicker();
        super.onStop();
    }

    @Override
    public void onJobChanged(boolean listChanged) {
        if (listChanged) refreshFileList();
        refreshProgress();
        refreshEnabledState();
        if (st.running) startTicker(); else stopTicker();
    }

    private void refreshAll() {
        refreshFileList();
        refreshFolderLabel();
        refreshProgress();
        refreshEnabledState();
        if (st.running) startTicker();
    }

    private void startTicker() {
        if (tickerRunning) return;
        tickerRunning = true;
        handler.postDelayed(ticker, 1000L);
    }

    private void stopTicker() {
        tickerRunning = false;
        handler.removeCallbacks(ticker);
    }

    private void bindViews() {
        selectFilesButton  = findViewById(R.id.selectFilesButton);
        clearButton        = findViewById(R.id.clearButton);
        selectFolderButton = findViewById(R.id.selectFolderButton);
        convertButton      = findViewById(R.id.convertButton);
        stopButton         = findViewById(R.id.stopButton);
        resetButton        = findViewById(R.id.resetButton);
        exitButton         = findViewById(R.id.exitButton);
        menuButton         = findViewById(R.id.menuButton);
        fileCountText      = findViewById(R.id.fileCountText);
        folderText         = findViewById(R.id.folderText);
        progressTitle      = findViewById(R.id.progressTitle);
        progressDetail     = findViewById(R.id.progressDetail);
        progressPercent    = findViewById(R.id.progressPercent);
        progressElapsed    = findViewById(R.id.progressElapsed);
        progressRemaining  = findViewById(R.id.progressRemaining);
        fileList           = findViewById(R.id.fileList);
        progressPanel      = findViewById(R.id.progressPanel);
        progressBar        = findViewById(R.id.progressBar);
        bitrateSpinner         = findViewById(R.id.bitrateSpinner);
        outputFormatSpinner    = findViewById(R.id.outputFormatSpinner);
        cutEnabledCheckBox     = findViewById(R.id.cutEnabledCheckBox);
        cutParamsLayout        = findViewById(R.id.cutParamsLayout);
        cutStartMinEdit        = findViewById(R.id.cutStartMinEdit);
        cutStartSecEdit        = findViewById(R.id.cutStartSecEdit);
        cutEndMinEdit          = findViewById(R.id.cutEndMinEdit);
        cutEndSecEdit          = findViewById(R.id.cutEndSecEdit);
        splitEnabledCheckBox   = findViewById(R.id.splitEnabledCheckBox);
        splitParamsLayout      = findViewById(R.id.splitParamsLayout);
        splitMinutesEdit       = findViewById(R.id.splitMinutesEdit);
    }

    private void configureOutputFormats() {
        String[] labels = { getString(R.string.format_mp3), getString(R.string.format_aac) };
        outputFormatSpinner.setAdapter(new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, labels));
        outputFormatSpinner.setSelection(0);
    }

    private void configureBitrates() {
        String[] labels = {
                getString(R.string.bitrate_128),
                getString(R.string.bitrate_192),
                getString(R.string.bitrate_256),
                getString(R.string.bitrate_320)
        };
        bitrateSpinner.setAdapter(new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, labels));
        bitrateSpinner.setSelection(DEFAULT_BITRATE_INDEX);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Menü
    // ─────────────────────────────────────────────────────────────────────────

    private void showMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        Menu m = popup.getMenu();
        m.add(Menu.NONE, MENU_SETTINGS, 1, R.string.menu_settings);
        m.add(Menu.NONE, MENU_LOG_VIEW, 2, R.string.menu_log_view);
        m.add(Menu.NONE, MENU_LOG_SAVE, 3, R.string.menu_log_save);
        m.add(Menu.NONE, MENU_RESET, 4, R.string.reset).setEnabled(!st.running);
        m.add(Menu.NONE, MENU_EXIT, 5, R.string.exit);
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_SETTINGS:
                    startActivity(new Intent(this, SettingsActivity.class));
                    return true;
                case MENU_LOG_VIEW:
                    LogActions.show(this);
                    return true;
                case MENU_LOG_SAVE:
                    LogActions.startSave(this, false);
                    return true;
                case MENU_RESET:
                    confirmReset();
                    return true;
                case MENU_EXIT:
                    confirmExit();
                    return true;
                default:
                    return false;
            }
        });
        popup.show();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Dateiauswahl
    // ─────────────────────────────────────────────────────────────────────────

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "video/*",
                "audio/mpeg",          // MP3
                "audio/aac",           // AAC
                "audio/mp4a-latm",     // AAC in M4A/MP4
                "audio/x-aac",
                "audio/ogg",
                "audio/flac",
        });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_FILES);
    }

    private void openFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_FOLDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (LogActions.handleResult(this, requestCode, resultCode, data)) return;
        if (resultCode != RESULT_OK || data == null) return;

        if (requestCode == REQUEST_FILES) {
            if (st.running) return;
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            ClipData clip = data.getClipData();
            int before = st.items.size();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    persistPermissionQuietly(uri, flags);
                    addUriIfNew(uri);
                }
            } else if (data.getData() != null) {
                Uri uri = data.getData();
                persistPermissionQuietly(uri, flags);
                addUriIfNew(uri);
            }
            st.finished = false;
            DebugLog.i(TAG, "Files added: " + (st.items.size() - before) + ", total " + st.items.size());
            refreshAll();

        } else if (requestCode == REQUEST_FOLDER && data.getData() != null) {
            outputTreeUri = data.getData();
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            persistPermissionQuietly(outputTreeUri, flags);
            AppSettings.folderPrefs(this).edit()
                    .putString(AppSettings.KEY_OUTPUT_TREE, outputTreeUri.toString()).apply();
            DebugLog.i(TAG, "Output folder selected");
            refreshFolderLabel();
            refreshEnabledState();
        }
    }

    private void persistPermissionQuietly(Uri uri, int flags) {
        try { getContentResolver().takePersistableUriPermission(uri, flags); }
        catch (SecurityException ignored) {}
    }

    private void releasePermissionQuietly(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().releasePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
            try {
                getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignoredToo) {}
        }
    }

    private void addUriIfNew(Uri uri) {
        for (MediaItem item : st.items) {
            if (item.uri.equals(uri)) return;
        }
        st.items.add(readMediaItem(uri));
    }

    private MediaItem readMediaItem(Uri uri) {
        String name = getString(R.string.unknown_file);
        long size = -1L;
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameCol >= 0 && !cursor.isNull(nameCol)) name = cursor.getString(nameCol);
                if (sizeCol >= 0 && !cursor.isNull(sizeCol)) size = cursor.getLong(sizeCol);
            }
        } catch (RuntimeException ignored) {
            String segment = uri.getLastPathSegment();
            if (segment != null && !segment.trim().isEmpty()) name = segment;
        }
        return new MediaItem(uri, name, size);
    }

    private void clearSelection() {
        if (st.running) return;
        for (MediaItem item : st.items) releasePermissionQuietly(item.uri);
        st.clearAll();
        DebugLog.i(TAG, "File list cleared");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Zielordner
    // ─────────────────────────────────────────────────────────────────────────

    private void restoreOutputFolder() {
        String saved = AppSettings.folderPrefs(this).getString(AppSettings.KEY_OUTPUT_TREE, null);
        outputTreeUri = saved != null ? Uri.parse(saved) : null;
    }

    private void refreshFolderLabel() {
        if (outputTreeUri == null) {
            folderText.setText(R.string.no_folder);
            folderText.setTextColor(getColor(R.color.muted));
            return;
        }
        folderText.setText(getString(R.string.folder_selected, folderLabel()));
        folderText.setTextColor(getColor(R.color.success));
    }

    private String folderLabel() {
        if (outputTreeUri == null) return "";
        String label;
        try {
            label = DocumentsContract.getTreeDocumentId(outputTreeUri).replace(':', '/');
        } catch (RuntimeException e) {
            label = outputTreeUri.getLastPathSegment();
        }
        return label == null ? outputTreeUri.toString() : label;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Anzeige
    // ─────────────────────────────────────────────────────────────────────────

    private void refreshFileList() {
        fileList.removeAllViews();
        if (st.items.isEmpty()) {
            fileCountText.setText(R.string.empty_files);
            clearButton.setVisibility(View.GONE);
            return;
        }
        fileCountText.setText(getString(R.string.selected_count, st.items.size()));
        clearButton.setVisibility(st.running ? View.GONE : View.VISIBLE);
        for (MediaItem item : st.items) fileList.addView(createItemRow(item));
    }

    private View createItemRow(MediaItem item) {
        int h = dp(2), v = dp(11);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(h, v, h, v);

        LinearLayout desc = new LinearLayout(this);
        desc.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(item.name);
        name.setTextColor(getColor(R.color.ink));
        name.setTextSize(14);
        name.setMaxLines(2);

        TextView size = new TextView(this);
        size.setText(Ui.formatSize(item.size, item.name, currentLocale()));
        size.setTextColor(getColor(R.color.muted));
        size.setTextSize(12);
        size.setPadding(0, dp(3), 0, 0);

        desc.addView(name);
        desc.addView(size);
        row.addView(desc, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView state = new TextView(this);
        state.setText(statusText(item));
        state.setTextColor(statusColor(item.status));
        state.setTextSize(12);
        state.setGravity(Gravity.END);
        state.setPaddingRelative(dp(12), 0, 0, 0);
        row.addView(state);
        return row;
    }

    private String statusText(MediaItem item) {
        switch (item.status) {
            case MediaItem.STATUS_WORKING:  return getString(R.string.item_working);
            case MediaItem.STATUS_DONE:     return getString(R.string.item_done);
            case MediaItem.STATUS_STOPPED:  return getString(R.string.item_stopped);
            case MediaItem.STATUS_ERROR:
                return item.message == null
                        ? getString(R.string.item_error)
                        : getString(R.string.item_error) + "\n" + item.message;
            default: return getString(R.string.item_waiting);
        }
    }

    private int statusColor(int status) {
        if (status == MediaItem.STATUS_DONE)    return getColor(R.color.success);
        if (status == MediaItem.STATUS_ERROR)   return getColor(R.color.error);
        if (status == MediaItem.STATUS_WORKING) return getColor(R.color.primary);
        return getColor(R.color.muted);
    }

    private void refreshProgress() {
        if (!st.running && !st.finished) {
            progressPanel.setVisibility(View.GONE);
            return;
        }
        progressPanel.setVisibility(View.VISIBLE);
        int pct = st.percent();
        progressBar.setIndeterminate(false);
        progressBar.setProgress(pct);
        progressPercent.setText(getString(R.string.progress_percent, pct));

        if (st.running) {
            int total = Math.max(1, st.total);
            progressTitle.setText(getString(R.string.progress_file_title,
                    Math.min(st.currentIndex + 1, total), total, st.currentName));
            progressDetail.setText(st.cancelRequested ? getString(R.string.stopping) : phaseText());
            progressElapsed.setText(getString(R.string.progress_elapsed, Ui.formatDuration(st.elapsedMs())));
            long rem = st.remainingMs();
            progressRemaining.setVisibility(View.VISIBLE);
            progressRemaining.setText(rem < 0
                    ? getString(R.string.progress_remaining_unknown)
                    : getString(R.string.progress_remaining, Ui.formatDuration(rem)));
        } else {
            String result = getString(R.string.finished, st.successCount, st.errorCount);
            if (st.cancelRequested) {
                progressTitle.setText(st.stoppedByTimeLimit
                        ? R.string.stopped_time_limit : R.string.stopped);
                progressDetail.setText(result);
            } else {
                progressTitle.setText(result);
                progressDetail.setText(outputTreeUri == null ? "" : folderLabel());
            }
            progressElapsed.setText(getString(R.string.progress_total_time, Ui.formatDuration(st.elapsedMs())));
            progressRemaining.setVisibility(View.GONE);
        }
    }

    private String phaseText() {
        switch (st.phase) {
            case JobState.PHASE_ENCODING:
                if (st.aacOutput) {
                    return st.encodePercent >= 0
                            ? getString(R.string.encoding_aac_pct, st.bitrate, st.encodePercent)
                            : getString(R.string.encoding_aac, st.bitrate);
                }
                return st.encodePercent >= 0
                        ? getString(R.string.encoding_pct, st.bitrate, st.encodePercent)
                        : getString(R.string.encoding, st.bitrate);
            case JobState.PHASE_SAVING:
                return st.saveParts > 1
                        ? getString(R.string.saving_part, st.savePart, st.saveParts)
                        : getString(R.string.saving);
            default:
                return getString(R.string.copying);
        }
    }

    private void refreshEnabledState() {
        boolean idle = !st.running;
        selectFilesButton.setEnabled(idle);
        selectFolderButton.setEnabled(idle);
        bitrateSpinner.setEnabled(idle);
        outputFormatSpinner.setEnabled(idle);
        cutEnabledCheckBox.setEnabled(idle);
        cutStartMinEdit.setEnabled(idle);
        cutStartSecEdit.setEnabled(idle);
        cutEndMinEdit.setEnabled(idle);
        cutEndSecEdit.setEnabled(idle);
        splitEnabledCheckBox.setEnabled(idle);
        splitMinutesEdit.setEnabled(idle);
        clearButton.setEnabled(idle);
        resetButton.setEnabled(idle);
        resetButton.setAlpha(idle ? 1f : 0.45f);
        convertButton.setEnabled(idle && !st.items.isEmpty() && outputTreeUri != null);
        convertButton.setAlpha(convertButton.isEnabled() ? 1f : 0.45f);
        stopButton.setVisibility(st.running ? View.VISIBLE : View.GONE);
        stopButton.setEnabled(st.running && !st.cancelRequested);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Start / Stopp
    // ─────────────────────────────────────────────────────────────────────────

    private void startBatch() {
        if (st.running) return;
        if (st.items.isEmpty()) {
            Toast.makeText(this, R.string.need_files, Toast.LENGTH_SHORT).show();
            return;
        }
        if (outputTreeUri == null) {
            Toast.makeText(this, R.string.need_folder, Toast.LENGTH_SHORT).show();
            return;
        }

        final int bitrate = BITRATES[Math.max(0, bitrateSpinner.getSelectedItemPosition())];
        final boolean aacOutput = outputFormatSpinner.getSelectedItemPosition() == 1;

        long cutStartUs = 0L;
        long cutEndUs   = Long.MAX_VALUE;
        if (cutEnabledCheckBox.isChecked()) {
            long startSec = parseLong(cutStartMinEdit) * 60 + parseLong(cutStartSecEdit);
            long endSec   = parseLong(cutEndMinEdit)   * 60 + parseLong(cutEndSecEdit);
            if (endSec <= startSec) {
                Toast.makeText(this, R.string.cut_error, Toast.LENGTH_LONG).show();
                return;
            }
            cutStartUs = startSec * 1_000_000L;
            cutEndUs   = endSec   * 1_000_000L;
        }

        long chunkDurationUs = 0L;
        if (splitEnabledCheckBox.isChecked()) {
            long chunkMin = parseLong(splitMinutesEdit);
            if (chunkMin <= 0) {
                Toast.makeText(this, R.string.split_error, Toast.LENGTH_LONG).show();
                return;
            }
            chunkDurationUs = chunkMin * 60L * 1_000_000L;
        }

        askNotificationPermissionOnce();
        ConversionService.cancelDoneNotification(this);
        st.begin(outputTreeUri, bitrate, aacOutput, cutStartUs, cutEndUs, chunkDurationUs);

        Intent service = new Intent(this, ConversionService.class).setAction(ConversionService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service);
            else startService(service);
        } catch (Exception e) {
            DebugLog.e(TAG, "Service could not be started", e);
            st.markFinished(0, st.items.size());
            Toast.makeText(this, R.string.generic_error, Toast.LENGTH_LONG).show();
        }
        refreshAll();
    }

    private void askNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        if (AppSettings.prefs(this).getBoolean(AppSettings.KEY_NOTIF_ASKED, false)) return;
        AppSettings.prefs(this).edit().putBoolean(AppSettings.KEY_NOTIF_ASKED, true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
    }

    private void requestStop() {
        if (!st.running) return;
        DebugLog.i(TAG, "Stop requested");
        st.requestCancel();
        refreshEnabledState();
        progressDetail.setText(R.string.stopping);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Zurücksetzen / Beenden
    // ─────────────────────────────────────────────────────────────────────────

    private void confirmReset() {
        if (st.running) {
            Toast.makeText(this, R.string.reset_running, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.reset_title)
                .setMessage(R.string.reset_message)
                .setPositiveButton(R.string.reset, (d, w) -> resetInputs())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Setzt alle Eingaben auf die Standardwerte zurück. */
    void resetInputs() {
        if (st.running) return;
        for (MediaItem item : st.items) releasePermissionQuietly(item.uri);
        st.clearAll();
        releasePermissionQuietly(outputTreeUri);
        outputTreeUri = null;
        AppSettings.folderPrefs(this).edit().remove(AppSettings.KEY_OUTPUT_TREE).apply();

        outputFormatSpinner.setSelection(0);
        bitrateSpinner.setSelection(DEFAULT_BITRATE_INDEX);
        cutEnabledCheckBox.setChecked(false);
        splitEnabledCheckBox.setChecked(false);
        for (EditText e : new EditText[]{cutStartMinEdit, cutStartSecEdit, cutEndMinEdit,
                cutEndSecEdit, splitMinutesEdit}) {
            e.setText("");
        }
        ConversionService.cancelDoneNotification(this);
        DebugLog.i(TAG, "All inputs reset");
        refreshAll();
        Toast.makeText(this, R.string.reset_done, Toast.LENGTH_SHORT).show();
    }

    private void confirmExit() {
        if (!st.running) {
            exitApp();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.exit_title)
                .setMessage(R.string.exit_running_message)
                .setPositiveButton(R.string.exit, (d, w) -> exitApp())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Beendet die App vollständig (auch eine laufende Konvertierung). */
    private void exitApp() {
        DebugLog.i(TAG, "Exit requested by user");
        st.requestCancel();
        stopService(new Intent(this, ConversionService.class));
        finishAndRemoveTask();
        final long deadline = System.currentTimeMillis() + 3000L;
        // Warten, bis der Hintergrundthread angefangene Zieldateien aufgeräumt hat, dann Prozess beenden.
        handler.post(new Runnable() {
            @Override public void run() {
                if (st.running && System.currentTimeMillis() < deadline) {
                    handler.postDelayed(this, 100L);
                    return;
                }
                DebugLog.i(TAG, "Process ends");
                DebugLog.close();
                Process.killProcess(Process.myPid());
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Hilfsmethoden
    // ─────────────────────────────────────────────────────────────────────────

    private Locale currentLocale() {
        return getResources().getConfiguration().getLocales().get(0);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Parst eine nichtnegative Ganzzahl aus einem Eingabefeld (0 bei Fehler). */
    private static long parseLong(EditText field) {
        try {
            String s = field.getText().toString().trim();
            long v = Long.parseLong(s);
            return v >= 0 ? v : 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        ArrayList<Uri> uris = new ArrayList<>();
        for (MediaItem item : st.items) uris.add(item.uri);
        outState.putParcelableArrayList("selected_uris", uris);
    }
}
