package androidx.preference;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;

/** A setting with one choice from a list (see {@link Preference}). */
public class ListPreference extends DialogPreference {
    private CharSequence[] entries;
    private CharSequence[] entryValues;
    private String value;

    public ListPreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                          final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public ListPreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public ListPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public ListPreference(final Context context) {
        this(context, null, 0, 0);
    }

    public void setEntries(final CharSequence[] entries) {
        this.entries = entries;
        notifyChanged();
    }

    public void setEntries(final int entriesResId) {
        setEntries(getContext().getResources().getTextArray(entriesResId));
    }

    public CharSequence[] getEntries() {
        return entries;
    }

    public void setEntryValues(final CharSequence[] entryValues) {
        this.entryValues = entryValues;
        notifyChanged();
    }

    public void setEntryValues(final int entryValuesResId) {
        setEntryValues(getContext().getResources().getTextArray(entryValuesResId));
    }

    public CharSequence[] getEntryValues() {
        return entryValues;
    }

    public void setValue(final String value) {
        this.value = value;
        persistString(value);
        notifyChanged();
    }

    public String getValue() {
        return value;
    }

    public CharSequence getEntry() {
        final int index = findIndexOfValue(value);
        return index >= 0 && entries != null && index < entries.length ? entries[index] : null;
    }

    public int findIndexOfValue(final String v) {
        if (v != null && entryValues != null) {
            for (int i = entryValues.length - 1; i >= 0; i--) {
                if (TextUtils.equals(entryValues[i].toString(), v)) {
                    return i;
                }
            }
        }
        return -1;
    }

    public void setValueIndex(final int index) {
        if (entryValues != null) {
            setValue(entryValues[index].toString());
        }
    }

    @Override
    public CharSequence getSummary() {
        if (getSummaryProvider() != null) {
            return super.getSummary();
        }
        final CharSequence summary = getRawSummary();
        if (summary == null) {
            return null;
        }
        final CharSequence entry = getEntry();
        try {
            return String.format(summary.toString(), entry == null ? "" : entry);
        } catch (final RuntimeException e) {
            return summary;
        }
    }

    @Override
    protected void onSetInitialValue(final Object defaultValue) {
        value = getPersistedString(defaultValue == null ? null : defaultValue.toString());
    }

    /** Shows the chosen entry, or "Not set". */
    public static final class SimpleSummaryProvider implements SummaryProvider<ListPreference> {
        private static SimpleSummaryProvider instance;

        private SimpleSummaryProvider() {
        }

        public static SimpleSummaryProvider getInstance() {
            if (instance == null) {
                instance = new SimpleSummaryProvider();
            }
            return instance;
        }

        @Override
        public CharSequence provideSummary(final ListPreference preference) {
            final CharSequence entry = preference.getEntry();
            return TextUtils.isEmpty(entry) ? "(nada escolhido)" : entry;
        }
    }
}
