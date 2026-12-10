package de.offlinekonverter.videotomp3;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

/**
 * Sprachwahl beim allerersten Start (nur in der Ausführung mit
 * LANGUAGE_PICKER_ON_FIRST_START = true). Vorausgewählt ist die Standardsprache.
 */
public class LanguagePickerActivity extends BaseActivity {

    private static final String STATE_SELECTED = "selected_language";

    private String selected;
    private TextView title;
    private TextView subtitle;
    private Button continueButton;
    private View root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_language);
        root = findViewById(R.id.languageRoot);
        title = findViewById(R.id.pickerTitle);
        subtitle = findViewById(R.id.pickerSubtitle);
        continueButton = findViewById(R.id.pickerContinue);

        selected = savedInstanceState != null
                ? savedInstanceState.getString(STATE_SELECTED, LocaleHelper.getLanguage(this))
                : LocaleHelper.getLanguage(this);

        RadioGroup group = findViewById(R.id.pickerGroup);
        int pad = Math.round(10 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < LocaleHelper.CODES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(LocaleHelper.CODES[i]);
            rb.setText(LocaleHelper.NATIVE_NAMES[i]);
            rb.setTextSize(17);
            rb.setTextColor(getColor(R.color.ink));
            rb.setButtonTintList(getColorStateList(R.color.primary));
            rb.setPadding(pad, pad, pad, pad);
            rb.setMinHeight(Math.round(52 * getResources().getDisplayMetrics().density));
            group.addView(rb);
            if (LocaleHelper.CODES[i].equals(selected)) rb.setChecked(true);
        }
        group.setOnCheckedChangeListener((g, id) -> {
            RadioButton rb = g.findViewById(id);
            if (rb == null) return;
            selected = (String) rb.getTag();
            applyTexts();
        });
        continueButton.setOnClickListener(v -> {
            LocaleHelper.setLanguage(this, selected);
            DebugLog.i("LanguagePicker", "First start: UI language " + selected);
            Intent main = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(main);
            finish();
        });
        applyTexts();
    }

    /** Zeigt Überschrift und Schaltfläche schon in der gerade markierten Sprache. */
    private void applyTexts() {
        Context localized = LocaleHelper.forLanguage(this, selected, false);
        title.setText(localized.getString(R.string.picker_title));
        subtitle.setText(localized.getString(R.string.picker_subtitle));
        continueButton.setText(localized.getString(R.string.picker_continue));
        root.setLayoutDirection(TextUtils.getLayoutDirectionFromLocale(LocaleHelper.toLocale(selected)));
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SELECTED, selected);
    }
}
