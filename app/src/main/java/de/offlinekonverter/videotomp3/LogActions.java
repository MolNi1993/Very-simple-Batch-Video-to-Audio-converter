package de.offlinekonverter.videotomp3;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Anzeigen und Speichern des Debug-Protokolls (aus Hauptmenü und Einstellungen). */
final class LogActions {

    static final int REQUEST_SAVE_CURRENT = 3001;
    static final int REQUEST_SAVE_ALL = 3002;

    private LogActions() {}

    static void show(Activity activity) {
        File file = DebugLog.currentOrLatest();
        if (file == null) {
            Toast.makeText(activity, R.string.log_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        int pad = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        TextView text = new TextView(activity);
        text.setText(DebugLog.readTail(file, 300 * 1024));
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(11);
        text.setTextIsSelectable(true);
        text.setTextDirection(TextView.TEXT_DIRECTION_LTR);
        text.setPadding(pad, pad, pad, pad);
        HorizontalScrollView h = new HorizontalScrollView(activity);
        h.addView(text);
        ScrollView v = new ScrollView(activity);
        v.addView(h);
        new AlertDialog.Builder(activity)
                .setTitle(file.getName())
                .setView(v)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.log_save, (d, w) -> startSave(activity, false))
                .show();
        v.post(() -> v.fullScroll(ScrollView.FOCUS_DOWN));
    }

    static void startSave(Activity activity, boolean all) {
        if (DebugLog.currentOrLatest() == null) {
            Toast.makeText(activity, R.string.log_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, DebugLog.suggestedExportName(all));
        try {
            activity.startActivityForResult(intent, all ? REQUEST_SAVE_ALL : REQUEST_SAVE_CURRENT);
        } catch (Exception e) {
            Toast.makeText(activity, R.string.log_save_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** @return true, wenn das Ergebnis zu einer Protokoll-Speicherung gehörte. */
    static boolean handleResult(Activity activity, int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_SAVE_CURRENT && requestCode != REQUEST_SAVE_ALL) return false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri target = data.getData();
        boolean ok = DebugLog.exportTo(activity, target, requestCode == REQUEST_SAVE_ALL);
        Toast.makeText(activity, ok ? R.string.log_saved : R.string.log_save_failed, Toast.LENGTH_SHORT).show();
        return true;
    }
}
