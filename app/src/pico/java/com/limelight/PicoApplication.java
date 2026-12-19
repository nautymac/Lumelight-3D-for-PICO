package com.limelight;

import android.app.LocaleManager;
import android.content.SharedPreferences;
import android.os.LocaleList;

import androidx.preference.PreferenceManager;

import com.limelight.preferences.PreferenceConfiguration;
import com.nautymac.lumelight.home.PicoHomeWindow;

/**
 * PICO build: the same application, plus the headset's stereo screen window registered with
 * PICO OS before anything asks for it, and a way back on every screen that is not the first.
 */
public class PicoApplication extends ArtemisApplication {
    private static final String LANGUAGE = "list_languages";

    /** Kept here: preferences hold their listeners weakly. */
    private final SharedPreferences.OnSharedPreferenceChangeListener languageChanged =
            (prefs, key) -> {
                if (LANGUAGE.equals(key)) {
                    applyLanguage(prefs, true);
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        // The stream's own activity is the window the picture is shown in (PicoHost): one window
        // where a stream used to have three, this one's, the stream's and the picture's.
        PicoHomeWindow.install(this, Game.class);
        PicoActions.register(this);
        registerActivityLifecycleCallbacks(new PicoBackButton());

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        prefs.registerOnSharedPreferenceChangeListener(languageChanged);
        applyLanguage(prefs, false);
    }

    /**
     * Gives the language picked in the app's settings to the system. The activities set it on
     * themselves, but the screen window and its bar only follow what the system says, so without
     * this the list could be in one language and the bar in another.
     *
     * @param picked the setting was just changed: going back to "default" then undoes it. At
     *   start "default" leaves alone what the viewer chose for this app in the headset settings.
     */
    private void applyLanguage(SharedPreferences prefs, boolean picked) {
        String language = prefs.getString(LANGUAGE, PreferenceConfiguration.DEFAULT_LANGUAGE);
        boolean isDefault = PreferenceConfiguration.DEFAULT_LANGUAGE.equals(language);
        if (isDefault && !picked) {
            return;
        }
        LocaleManager manager = getSystemService(LocaleManager.class);
        LocaleList wanted = isDefault
                ? LocaleList.getEmptyLocaleList() : LocaleList.forLanguageTags(language);
        if (!wanted.equals(manager.getApplicationLocales())) {
            manager.setApplicationLocales(wanted);
        }
    }
}
