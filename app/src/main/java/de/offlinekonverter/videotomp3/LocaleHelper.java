package de.offlinekonverter.videotomp3;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;

import java.util.Locale;

/**
 * Sprache der Oberfläche (unabhängig von der Systemsprache).
 *
 * Die gewählte Sprache wird in den App-Einstellungen gespeichert und beim Erzeugen
 * jeder Activity bzw. des Hintergrunddienstes über {@link #wrap(Context)} angewendet.
 * Ohne gespeicherte Wahl gilt {@link BuildConfig#DEFAULT_LANGUAGE}.
 */
final class LocaleHelper {

    /** Sprachcodes in der Reihenfolge der Auswahlliste (Standard zuerst). */
    static final String[] CODES = {
            "de", "en", "zh", "hi", "es", "fr", "ar", "bn", "pt", "ru", "ur"
    };

    /** Name jeder Sprache in ihrer eigenen Schrift. */
    static final String[] NATIVE_NAMES = {
            "Deutsch", "English", "中文（普通话）", "हिन्दी", "Español", "Français",
            "العربية", "বাংলা", "Português", "Русский", "اردو"
    };

    private LocaleHelper() {}

    static boolean hasChosenLanguage(Context context) {
        return AppSettings.prefs(context).contains(AppSettings.KEY_LANGUAGE);
    }

    static String getLanguage(Context context) {
        String code = AppSettings.prefs(context)
                .getString(AppSettings.KEY_LANGUAGE, BuildConfig.DEFAULT_LANGUAGE);
        return indexOf(code) >= 0 ? code : BuildConfig.DEFAULT_LANGUAGE;
    }

    static void setLanguage(Context context, String code) {
        if (indexOf(code) < 0) return;
        SharedPreferences.Editor e = AppSettings.prefs(context).edit();
        e.putString(AppSettings.KEY_LANGUAGE, code);
        e.apply();
    }

    static int indexOf(String code) {
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(code)) return i;
        }
        return -1;
    }

    static String nativeName(String code) {
        int i = indexOf(code);
        return i >= 0 ? NATIVE_NAMES[i] : code;
    }

    static Locale toLocale(String code) {
        if ("zh".equals(code)) return Locale.SIMPLIFIED_CHINESE;
        return Locale.forLanguageTag(code);
    }

    /** Liefert einen Kontext, dessen Ressourcen in der gespeicherten Sprache erscheinen. */
    static Context wrap(Context base) {
        return forLanguage(base, getLanguage(base), true);
    }

    /** Wie {@link #wrap(Context)}, ohne die Standard-Locale der JVM zu ändern. */
    static Context wrapNoDefault(Context base) {
        return forLanguage(base, getLanguage(base), false);
    }

    /** Liefert einen Kontext für eine bestimmte Sprache (z. B. für die Vorschau im Sprachwahl-Bildschirm). */
    static Context forLanguage(Context base, String code, boolean setDefault) {
        Locale locale = toLocale(code);
        if (setDefault) Locale.setDefault(locale);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        config.setLocales(new LocaleList(locale));
        config.setLayoutDirection(locale);
        return base.createConfigurationContext(config);
    }

    /** Sprachcode, mit dem die Ressourcen eines Kontexts gerade arbeiten. */
    static String activeLanguage(Context context) {
        Locale l = context.getResources().getConfiguration().getLocales().get(0);
        String lang = l.getLanguage();
        return "iw".equals(lang) ? "he" : lang;
    }
}
