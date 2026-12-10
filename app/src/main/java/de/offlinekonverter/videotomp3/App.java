package de.offlinekonverter.videotomp3;

import android.app.Application;

/** Startpunkt des App-Prozesses: Debug-Protokoll, Aufräumen, Benachrichtigungskanal. */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        DebugLog.init(this);
        DebugLog.i("App", "Process start");
        // Reste eines abgebrochenen Durchgangs entfernen (beim Prozessstart läuft nie eine Konvertierung).
        Converter.cleanWorkDir(this);
        ConversionService.ensureChannel(LocaleHelper.wrapNoDefault(this));
    }
}
