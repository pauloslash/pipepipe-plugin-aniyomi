package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

/** An on/off setting (see {@link TwoStatePreference}). */
public class SwitchPreference extends TwoStatePreference {
    public SwitchPreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
              final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public SwitchPreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public SwitchPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public SwitchPreference(final Context context) {
        this(context, null, 0, 0);
    }

    public void setSwitchTextOn(final CharSequence text) {
    }

    public void setSwitchTextOff(final CharSequence text) {
    }
}
