package androidx.preference;

import android.content.Context;
import android.util.AttributeSet;

import java.util.ArrayList;
import java.util.List;

/** A preference holding others (see {@link Preference}). */
public abstract class PreferenceGroup extends Preference {
    private final List<Preference> children = new ArrayList<>();

    public PreferenceGroup(final Context context, final AttributeSet attrs, final int defStyleAttr,
                           final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public PreferenceGroup(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public PreferenceGroup(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public void setOrderingAsAdded(final boolean orderingAsAdded) {
    }

    public boolean isOrderingAsAdded() {
        return true;
    }

    public void setInitialExpandedChildrenCount(final int expandedCount) {
    }

    public int getInitialExpandedChildrenCount() {
        return Integer.MAX_VALUE;
    }

    public int getPreferenceCount() {
        synchronized (children) {
            return children.size();
        }
    }

    public Preference getPreference(final int index) {
        synchronized (children) {
            return children.get(index);
        }
    }

    /** A copy of the children, in the order they were added. */
    public List<Preference> getChildren() {
        synchronized (children) {
            return new ArrayList<>(children);
        }
    }

    public void addItemFromInflater(final Preference preference) {
        addPreference(preference);
    }

    public boolean addPreference(final Preference preference) {
        synchronized (children) {
            if (children.contains(preference)) {
                return true;
            }
            children.add(preference);
        }
        preference.setParent(this);
        if (getPreferenceManager() != null) {
            preference.onAttachedToHierarchy(getPreferenceManager());
        }
        notifyChanged();
        return true;
    }

    public boolean removePreference(final Preference preference) {
        final boolean removed;
        synchronized (children) {
            removed = children.remove(preference);
        }
        if (removed) {
            preference.setParent(null);
            notifyChanged();
        }
        return removed;
    }

    public boolean removePreferenceRecursively(final CharSequence key) {
        final Preference p = findPreference(key);
        return p != null && p.getParent() != null && p.getParent().removePreference(p);
    }

    public void removeAll() {
        synchronized (children) {
            for (final Preference p : children) {
                p.setParent(null);
            }
            children.clear();
        }
        notifyChanged();
    }

    @SuppressWarnings("unchecked")
    public <T extends Preference> T findPreference(final CharSequence key) {
        if (key == null) {
            return null;
        }
        if (key.toString().equals(getKey())) {
            return (T) this;
        }
        for (final Preference p : getChildren()) {
            if (key.toString().equals(p.getKey())) {
                return (T) p;
            }
            if (p instanceof PreferenceGroup) {
                final Preference found = ((PreferenceGroup) p).findPreference(key);
                if (found != null) {
                    return (T) found;
                }
            }
        }
        return null;
    }

    @Override
    protected void onAttachedToHierarchy(final PreferenceManager preferenceManager) {
        super.onAttachedToHierarchy(preferenceManager);
        for (final Preference p : getChildren()) {
            p.onAttachedToHierarchy(preferenceManager);
        }
    }
}
