package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

/** Same as {@link ListPreference} here. */
public class DropDownPreference extends ListPreference {
    public DropDownPreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                              final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public DropDownPreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public DropDownPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public DropDownPreference(final Context context) {
        this(context, null, 0, 0);
    }
}
