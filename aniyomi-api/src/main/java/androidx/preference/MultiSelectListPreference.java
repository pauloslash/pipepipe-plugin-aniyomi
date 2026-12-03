package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** A setting with several choices from a list (see {@link Preference}). */
public class MultiSelectListPreference extends DialogPreference {
    private CharSequence[] entries;
    private CharSequence[] entryValues;
    private final Set<String> values = new HashSet<>();

    public MultiSelectListPreference(final Context context, final AttributeSet attrs,
                                     final int defStyleAttr, final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public MultiSelectListPreference(final Context context, final AttributeSet attrs,
                                     final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public MultiSelectListPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public MultiSelectListPreference(final Context context) {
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

    public void setValues(final Set<String> newValues) {
        values.clear();
        if (newValues != null) {
            values.addAll(newValues);
        }
        persistStringSet(new HashSet<>(values));
        notifyChanged();
    }

    public Set<String> getValues() {
        return Collections.unmodifiableSet(new HashSet<>(values));
    }

    public int findIndexOfValue(final String value) {
        if (value != null && entryValues != null) {
            for (int i = entryValues.length - 1; i >= 0; i--) {
                if (entryValues[i].toString().equals(value)) {
                    return i;
                }
            }
        }
        return -1;
    }

    protected boolean[] getSelectedItems() {
        final CharSequence[] v = entryValues == null ? new CharSequence[0] : entryValues;
        final boolean[] result = new boolean[v.length];
        for (int i = 0; i < v.length; i++) {
            result[i] = values.contains(v[i].toString());
        }
        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onSetInitialValue(final Object defaultValue) {
        Set<String> def = null;
        if (defaultValue instanceof Set) {
            def = (Set<String>) defaultValue;
        } else if (defaultValue instanceof String[]) {
            def = new HashSet<>();
            Collections.addAll(def, (String[]) defaultValue);
        }
        values.clear();
        final Set<String> persisted = getPersistedStringSet(def);
        if (persisted != null) {
            values.addAll(persisted);
        }
    }
}
