package de.offlinekonverter.videotomp3;

import android.content.Context;
import android.content.SharedPreferences;

/** Zentrale Schlüssel und Standardwerte der gespeicherten Einstellungen. */
final class AppSettings {

    static final String PREFS = "app_settings";

    static final String KEY_LANGUAGE = "app_language";
    static final String KEY_LOG_MANUAL = "debug_log_manual";
    static final String KEY_LOG_AFTER_START_MIN = "debug_log_after_start_minutes";
    static final String KEY_NOTIF_ASKED = "notification_permission_asked";

    /** Standard: Protokoll in der ersten Minute nach jedem Start. */
    static final int DEFAULT_LOG_AFTER_START_MIN = 1;

    /** Bisheriger Speicherort des Zielordners (aus früheren Versionen übernommen). */
    static final String LEGACY_PREFS = "converter_preferences";
    static final String KEY_OUTPUT_TREE = "output_tree";

    private AppSettings() {}

    static SharedPreferences prefs(Context context) {
        return context.getApplicationContext() != null
                ? context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static SharedPreferences folderPrefs(Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        return app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE);
    }
}
