package de.offlinekonverter.videotomp3;

import android.app.Activity;
import android.content.Context;

/** Gemeinsame Basis: wendet die gewählte Oberflächensprache an. */
public abstract class BaseActivity extends Activity {

    /** Schutz gegen Endlosschleifen, falls ein Gerät eine Sprache nicht übernimmt. */
    private static String lastRecreateFor;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Sprache wurde in einer anderen Activity geändert → neu aufbauen.
        String wanted = LocaleHelper.getLanguage(this);
        String expected = LocaleHelper.toLocale(wanted).getLanguage();
        String active = LocaleHelper.activeLanguage(this);
        if (expected.equals(active)) {
            lastRecreateFor = null;
        } else if (!wanted.equals(lastRecreateFor)) {
            lastRecreateFor = wanted;
            recreate();
        }
    }
}
