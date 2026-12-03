package androidx.preference;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AttributeSet;

/** The top of a settings screen (see {@link Preference}). */
public final class PreferenceScreen extends PreferenceGroup {

    public PreferenceScreen(final Context context, final AttributeSet attrs) {
        super(context, attrs);
    }

    /** A screen whose preferences are stored in {@code prefs} (used by the plugin). */
    public PreferenceScreen(final Context context, final SharedPreferences prefs) {
        super(context, null);
        onAttachedToHierarchy(new PreferenceManager(context, prefs));
    }

    public void setShouldUseGeneratedIds(final boolean shouldUseGeneratedIds) {
    }

    public boolean shouldUseGeneratedIds() {
        return true;
    }
}
