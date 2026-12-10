package de.offlinekonverter.videotomp3;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import java.io.File;
import java.time.Duration;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class AppRobolectricTest {

    private Context ctx;

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
        AppSettings.prefs(ctx).edit().clear().commit();
        JobStateReset.reset();
    }

    @After
    public void tearDown() {
        JobStateReset.reset();
    }

    // ── Debug-Protokoll: Regeln ─────────────────────────────────────────

    @Test
    public void logActiveInFirst24HoursAfterInstall() {
        DebugLog.initForTest(ctx, System.currentTimeMillis() - 60_000L, SystemClock.elapsedRealtime());
        assertEquals(DebugLog.Reason.FIRST_24H, DebugLog.activeReason());
    }

    @Test
    public void logOnlyFirstMinuteAfterStartLater() {
        long installedTwoDaysAgo = System.currentTimeMillis() - 2L * 24 * 3600_000L;
        DebugLog.initForTest(ctx, installedTwoDaysAgo, SystemClock.elapsedRealtime());
        assertEquals(DebugLog.Reason.AFTER_START, DebugLog.activeReason());
        ShadowSystemClock.advanceBy(Duration.ofSeconds(61));
        assertEquals(DebugLog.Reason.NONE, DebugLog.activeReason());
        assertFalse(DebugLog.isActive());
    }

    @Test
    public void logWindowConfigurableAndPermanent() {
        long installedTwoDaysAgo = System.currentTimeMillis() - 2L * 24 * 3600_000L;
        DebugLog.initForTest(ctx, installedTwoDaysAgo, SystemClock.elapsedRealtime());
        DebugLog.setAfterStartMinutes(ctx, 10);
        ShadowSystemClock.advanceBy(Duration.ofMinutes(9));
        assertEquals(DebugLog.Reason.AFTER_START, DebugLog.activeReason());
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2));
        assertEquals(DebugLog.Reason.NONE, DebugLog.activeReason());
        DebugLog.setAfterStartMinutes(ctx, DebugLog.PERMANENT);
        assertEquals(DebugLog.Reason.PERMANENT, DebugLog.activeReason());
        DebugLog.setAfterStartMinutes(ctx, 0);
        assertEquals(DebugLog.Reason.NONE, DebugLog.activeReason());
    }

    @Test
    public void manualActivationOverridesEverything() {
        long installedTwoDaysAgo = System.currentTimeMillis() - 2L * 24 * 3600_000L;
        DebugLog.initForTest(ctx, installedTwoDaysAgo, SystemClock.elapsedRealtime());
        DebugLog.setAfterStartMinutes(ctx, 0);
        assertFalse(DebugLog.isActive());
        DebugLog.setManual(ctx, true);
        assertEquals(DebugLog.Reason.MANUAL, DebugLog.activeReason());
        DebugLog.i("Test", "hello manual");
        File f = DebugLog.currentOrLatest();
        assertNotNull(f);
        assertTrue(f.getName().startsWith("debug_") && f.getName().endsWith(".txt"));
        String text = DebugLog.readTail(f, 100_000);
        assertTrue(text.contains("hello manual"));
        assertTrue(text.contains("Debug log:"));
        DebugLog.deleteAll();
        assertEquals(0, DebugLog.listLogs().length);
    }

    @Test
    public void inactiveLogWritesNothing() {
        long installedTwoDaysAgo = System.currentTimeMillis() - 2L * 24 * 3600_000L;
        DebugLog.initForTest(ctx, installedTwoDaysAgo, SystemClock.elapsedRealtime());
        DebugLog.deleteAll();
        DebugLog.setAfterStartMinutes(ctx, 0);
        DebugLog.i("Test", "should not appear");
        assertEquals(0, DebugLog.listLogs().length);
    }

    // ── Sprachen ─────────────────────────────────────────────────────────

    @Test
    public void defaultLanguageComesFromBuildConfig() {
        assertEquals(BuildConfig.DEFAULT_LANGUAGE, LocaleHelper.getLanguage(ctx));
        assertFalse(LocaleHelper.hasChosenLanguage(ctx));
    }

    @Test
    public void allElevenLanguagesHaveOwnTexts() {
        assertEquals(11, LocaleHelper.CODES.length);
        String german = LocaleHelper.forLanguage(ctx, "de", false).getString(R.string.convert);
        for (String code : LocaleHelper.CODES) {
            Context c = LocaleHelper.forLanguage(ctx, code, false);
            String convert = c.getString(R.string.convert);
            if (!"de".equals(code)) assertNotEquals(code, german, convert);
            // Formatierte Texte dürfen in keiner Sprache abstürzen
            c.getString(R.string.progress_file_title, 2, 5, "x.mp4");
            c.getString(R.string.encoding_pct, 192, 45);
            c.getString(R.string.finished, 3, 1);
            c.getString(R.string.log_files_info, 2, "1 MB");
            c.getString(R.string.progress_percent, 45);
        }
    }

    // ── Oberfläche ───────────────────────────────────────────────────────

    @Test
    public void mainScreenHasResetAndExitAndProgressFields() {
        LocaleHelper.setLanguage(ctx, "de");
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Button reset = a.findViewById(R.id.resetButton);
        Button exit = a.findViewById(R.id.exitButton);
        assertEquals("Zurücksetzen", reset.getText().toString());
        assertEquals("Beenden", exit.getText().toString());
        assertNotNull(a.findViewById(R.id.progressElapsed));
        assertNotNull(a.findViewById(R.id.progressRemaining));
        assertNotNull(a.findViewById(R.id.menuButton));
    }

    @Test
    public void progressPanelShowsPercentElapsedAndRemaining() {
        LocaleHelper.setLanguage(ctx, "en");
        JobStateReset.fillDemo(ctx);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        View panel = a.findViewById(R.id.progressPanel);
        assertEquals(View.VISIBLE, panel.getVisibility());
        assertEquals("52 %", ((TextView) a.findViewById(R.id.progressPercent)).getText().toString());
        String elapsed = ((TextView) a.findViewById(R.id.progressElapsed)).getText().toString();
        String remaining = ((TextView) a.findViewById(R.id.progressRemaining)).getText().toString();
        assertTrue(elapsed, elapsed.startsWith("Elapsed: 1:3"));
        assertTrue(remaining, remaining.startsWith("Remaining: approx. 1:2"));
    }

    @Test
    public void resetClearsInputs() {
        LocaleHelper.setLanguage(ctx, "de");
        JobStateReset.fillDemo(ctx);
        JobState.INSTANCE.running = false;
        JobState.INSTANCE.finished = true;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.resetInputs();
        assertTrue(JobState.INSTANCE.items.isEmpty());
        assertEquals(View.GONE, a.findViewById(R.id.progressPanel).getVisibility());
        assertFalse(AppSettings.folderPrefs(ctx).contains(AppSettings.KEY_OUTPUT_TREE));
    }

    @Test
    public void firstStartBehaviourMatchesVariant() {
        org.robolectric.android.controller.ActivityController<MainActivity> c =
                Robolectric.buildActivity(MainActivity.class).setup();
        android.content.Intent next = org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity();
        if (BuildConfig.LANGUAGE_PICKER_ON_FIRST_START) {
            assertNotNull(next);
            assertEquals(LanguagePickerActivity.class.getName(), next.getComponent().getClassName());
            assertEquals("en", BuildConfig.DEFAULT_LANGUAGE);
        } else {
            assertTrue(next == null || !LanguagePickerActivity.class.getName()
                    .equals(next.getComponent().getClassName()));
            assertEquals("de", BuildConfig.DEFAULT_LANGUAGE);
        }
    }

    @Test
    public void settingsLanguageListIsCollapsedByDefault() {
        SettingsActivity s = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertEquals(View.GONE, s.findViewById(R.id.languageGroup).getVisibility());
        s.findViewById(R.id.languageToggle).performClick();
        assertEquals(View.VISIBLE, s.findViewById(R.id.languageGroup).getVisibility());
    }
}
