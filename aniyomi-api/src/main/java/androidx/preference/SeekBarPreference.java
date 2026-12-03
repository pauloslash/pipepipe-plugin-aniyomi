package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

/** A number setting between a minimum and a maximum (see {@link Preference}). */
public class SeekBarPreference extends Preference {
    private int min;
    private int max = 100;
    private int increment = 1;
    private int value;
    private boolean showValue;

    public SeekBarPreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                             final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public SeekBarPreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public SeekBarPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public SeekBarPreference(final Context context) {
        this(context, null, 0, 0);
    }

    public int getMin() {
        return min;
    }

    public void setMin(final int min) {
        this.min = min;
    }

    public int getMax() {
        return max;
    }

    public void setMax(final int max) {
        this.max = max;
    }

    public int getSeekBarIncrement() {
        return increment;
    }

    public void setSeekBarIncrement(final int increment) {
        this.increment = Math.max(1, increment);
    }

    public boolean getShowSeekBarValue() {
        return showValue;
    }

    public void setShowSeekBarValue(final boolean show) {
        showValue = show;
    }

    public void setUpdatesContinuously(final boolean updatesContinuously) {
    }

    public void setAdjustable(final boolean adjustable) {
    }

    public int getValue() {
        return value;
    }

    public void setValue(final int seekBarValue) {
        value = Math.max(min, Math.min(max, seekBarValue));
        persistInt(value);
        notifyChanged();
    }

    @Override
    protected void onSetInitialValue(final Object defaultValue) {
        setValueQuiet(getPersistedInt(defaultValue instanceof Integer ? (Integer) defaultValue : 0));
    }

    private void setValueQuiet(final int v) {
        value = v;
    }
}
