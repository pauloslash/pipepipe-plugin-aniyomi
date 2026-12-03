package androidx.preference;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.CopyOnWriteArrayList;

/** Where the preferences of a screen are stored (see {@link Preference}). */
public class PreferenceManager {
    /** Told when something shown on the screen changed. */
    public interface OnChangeListener {
        void onPreferenceChanged(Preference preference);
    }

    private final Context context;
    private SharedPreferences prefs;
    private String name;
    private final CopyOnWriteArrayList<OnChangeListener> listeners = new CopyOnWriteArrayList<>();

    public PreferenceManager(final Context context, final SharedPreferences prefs) {
        this.context = context;
        this.prefs = prefs;
    }

    public PreferenceManager(final Context context) {
        this(context, null);
    }

    public Context getContext() {
        return context;
    }

    public SharedPreferences getSharedPreferences() {
        if (prefs == null) {
            prefs = name == null ? getDefaultSharedPreferences(context)
                    : context.getSharedPreferences(name, Context.MODE_PRIVATE);
        }
        return prefs;
    }

    public String getSharedPreferencesName() {
        return name;
    }

    public void setSharedPreferencesName(final String sharedPreferencesName) {
        name = sharedPreferencesName;
        prefs = null;
    }

    public void setSharedPreferencesMode(final int mode) {
    }

    public PreferenceScreen createPreferenceScreen(final Context ctx) {
        return new PreferenceScreen(ctx, getSharedPreferences());
    }

    public void addOnChangeListener(final OnChangeListener listener) {
        listeners.add(listener);
    }

    public void removeOnChangeListener(final OnChangeListener listener) {
        listeners.remove(listener);
    }

    void notifyChanged(final Preference preference) {
        for (final OnChangeListener l : listeners) {
            try {
                l.onPreferenceChanged(preference);
            } catch (final RuntimeException ignored) {
                // the screen may be gone
            }
        }
    }

    public static SharedPreferences getDefaultSharedPreferences(final Context context) {
        return context.getSharedPreferences(getDefaultSharedPreferencesName(context),
                Context.MODE_PRIVATE);
    }

    public static String getDefaultSharedPreferencesName(final Context context) {
        return context.getPackageName() + "_preferences";
    }
}
