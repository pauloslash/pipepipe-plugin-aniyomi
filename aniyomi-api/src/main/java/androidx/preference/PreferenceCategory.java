package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

/** A titled group of preferences (see {@link Preference}). */
public class PreferenceCategory extends PreferenceGroup {
    public PreferenceCategory(final Context context, final AttributeSet attrs, final int defStyleAttr,
                              final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public PreferenceCategory(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public PreferenceCategory(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public PreferenceCategory(final Context context) {
        this(context, null, 0, 0);
    }

    @Override
    public boolean isEnabled() {
        return false;
    }
}
