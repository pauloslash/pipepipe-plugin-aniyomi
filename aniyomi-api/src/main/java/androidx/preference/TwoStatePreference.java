package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

/** An on/off setting (see {@link Preference}). */
public abstract class TwoStatePreference extends Preference {
    private boolean checked;
    private CharSequence summaryOn;
    private CharSequence summaryOff;
    private boolean disableDependentsState;

    public TwoStatePreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                              final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public TwoStatePreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public TwoStatePreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public TwoStatePreference(final Context context) {
        this(context, null, 0, 0);
    }

    public void setChecked(final boolean checked) {
        this.checked = checked;
        persistBoolean(checked);
        notifyChanged();
    }

    public boolean isChecked() {
        return checked;
    }

    public void setSummaryOn(final CharSequence summary) {
        summaryOn = summary;
        notifyChanged();
    }

    public void setSummaryOn(final int summaryResId) {
        setSummaryOn(getContext().getString(summaryResId));
    }

    public CharSequence getSummaryOn() {
        return summaryOn;
    }

    public void setSummaryOff(final CharSequence summary) {
        summaryOff = summary;
        notifyChanged();
    }

    public void setSummaryOff(final int summaryResId) {
        setSummaryOff(getContext().getString(summaryResId));
    }

    public CharSequence getSummaryOff() {
        return summaryOff;
    }

    public boolean getDisableDependentsState() {
        return disableDependentsState;
    }

    public void setDisableDependentsState(final boolean disableDependentsState) {
        this.disableDependentsState = disableDependentsState;
    }

    @Override
    public CharSequence getSummary() {
        if (getSummaryProvider() == null) {
            if (checked && summaryOn != null) {
                return summaryOn;
            }
            if (!checked && summaryOff != null) {
                return summaryOff;
            }
        }
        return super.getSummary();
    }

    @Override
    protected void onSetInitialValue(final Object defaultValue) {
        checked = getPersistedBoolean(defaultValue instanceof Boolean
                ? (Boolean) defaultValue
                : defaultValue != null && Boolean.parseBoolean(defaultValue.toString()));
    }
}
