package de.offlinekonverter.videotomp3;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.widget.ScrollView;

import androidx.test.core.app.ApplicationProvider;

import java.io.File;
import java.io.FileOutputStream;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/**
 * Erzeugt gleich große Bildschirmfotos aller wichtigen Ansichten in mehreren Sprachen
 * (für die README). Läuft nur mit: gradlew testReleaseUnitTest -Pscreenshots=true
 * Ergebnis: Ordner „screenshots“ im Projektordner.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w400dp-h860dp-xhdpi")
public class ScreenshotTest {

    private static final String[] LANGUAGES = {"en", "de", "fr", "ru", "zh", "hi", "es", "pt", "ar", "bn", "ur"};
    private static final int WIDTH = 800;   // 400 dp × 2
    private static final int HEIGHT = 1720; // 860 dp × 2

    private Context ctx;
    private File outDir;

    @Before
    public void setUp() {
        Assume.assumeTrue(Boolean.parseBoolean(System.getProperty("screenshots", "false")));
        ctx = ApplicationProvider.getApplicationContext();
        outDir = new File(System.getProperty("screenshots.dir", "screenshots"));
        //noinspection ResultOfMethodCallIgnored
        outDir.mkdirs();
    }

    @After
    public void tearDown() {
        JobStateReset.reset();
    }

    @Test
    public void captureAllLanguages() throws Exception {
        for (String lang : LANGUAGES) {
            AppSettings.prefs(ctx).edit().clear().commit();
            AppSettings.folderPrefs(ctx).edit().clear().commit();
            JobStateReset.reset();
            LocaleHelper.setLanguage(ctx, lang);

            // 1) Hauptbildschirm (leer)
            Activity main = Robolectric.buildActivity(MainActivity.class).setup().get();
            save(renderWindow(main, 0), lang + "_1_main.png");

            // 2) Hauptbildschirm während einer Konvertierung (Fortschritt sichtbar)
            JobStateReset.fillDemo(ctx);
            Activity running = Robolectric.buildActivity(MainActivity.class).setup().get();
            ShadowLooper.idleMainLooper();
            View panel = running.findViewById(R.id.progressPanel);
            save(renderWindow(running, -1, panel), lang + "_2_progress.png");
            JobStateReset.reset();
            AppSettings.folderPrefs(ctx).edit().clear().commit();

            // 3) Einstellungen mit aufgeklappter Sprachliste
            Activity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
            settings.findViewById(R.id.languageToggle).performClick();
            ShadowLooper.idleMainLooper();
            save(renderWindow(settings, 0), lang + "_3_settings.png");

            // 4) Sprachwahl beim ersten Start
            Activity picker = Robolectric.buildActivity(LanguagePickerActivity.class).setup().get();
            save(renderWindow(picker, 0), lang + "_4_language.png");
        }
    }

    /** Zeichnet das Fenster in fester Größe; optional zu einer Ansicht gescrollt. */
    private static Bitmap renderWindow(Activity a, int scrollY, View... scrollTo) {
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
        ScrollView sv = findScrollView(root);
        if (sv != null) {
            if (scrollTo.length > 0 && scrollTo[0] != null) {
                View target = scrollTo[0];
                int y = target.getTop();
                View p = (View) target.getParent();
                while (p != null && p != sv) { y += p.getTop(); p = p.getParent() instanceof View ? (View) p.getParent() : null; }
                sv.scrollTo(0, Math.max(0, y - Math.round(560 * 1f)));
            } else if (scrollY >= 0) {
                sv.scrollTo(0, scrollY);
            }
        }
        Bitmap bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.parseColor("#F5F3FB"));
        root.draw(c);
        return bmp;
    }

    private static ScrollView findScrollView(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ScrollView s = findScrollView(g.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }

    private void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(outDir, name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
