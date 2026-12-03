package androidx.preference;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.AttributeSet;

import java.util.Set;

/**
 * A stand-in for AndroidX Preference, written for the Aniyomi plugin.
 *
 * <p>Aniyomi extensions describe their settings with androidx.preference objects
 * ({@code setupPreferenceScreen}). The host app does not show them, and its own copy of the
 * library is shrunk by R8, so the plugin carries this small model of it: the same public API
 * (what extensions call), storing values in the source's SharedPreferences, without any view.
 * The plugin draws the screen itself (glue/SourceSettings.kt).</p>
 */
public class Preference implements Comparable<Preference> {
    public interface OnPreferenceChangeListener {
        boolean onPreferenceChange(Preference preference, Object newValue);
    }

    public interface OnPreferenceClickListener {
        boolean onPreferenceClick(Preference preference);
    }

    public interface SummaryProvider<T extends Preference> {
        CharSequence provideSummary(T preference);
    }

    public static final int DEFAULT_ORDER = Integer.MAX_VALUE;

    private final Context context;
    private PreferenceManager manager;
    private PreferenceGroup parent;
    private String key;
    private CharSequence title;
    private CharSequence summary;
    private SummaryProvider<? extends Preference> summaryProvider;
    private boolean enabled = true;
    private boolean visible = true;
    private boolean persistent = true;
    private boolean selectable = true;
    private Object defaultValue;
    private int order = DEFAULT_ORDER;
    private String dependency;
    private Intent intent;
    private String fragment;
    private Bundle extras;
    private OnPreferenceChangeListener changeListener;
    private OnPreferenceClickListener clickListener;

    public Preference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                      final int defStyleRes) {
        this.context = context;
    }

    public Preference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public Preference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public Preference(final Context context) {
        this(context, null, 0, 0);
    }

    public Context getContext() {
        return context;
    }

    public PreferenceManager getPreferenceManager() {
        return manager;
    }

    public SharedPreferences getSharedPreferences() {
        return manager == null ? null : manager.getSharedPreferences();
    }

    public PreferenceGroup getParent() {
        return parent;
    }

    void setParent(final PreferenceGroup group) {
        parent = group;
    }

    public String getKey() {
        return key;
    }

    public void setKey(final String key) {
        this.key = key;
    }

    public boolean hasKey() {
        return key != null && !key.isEmpty();
    }

    public CharSequence getTitle() {
        return title;
    }

    public void setTitle(final CharSequence title) {
        this.title = title;
        notifyChanged();
    }

    public void setTitle(final int titleResId) {
        setTitle(context.getString(titleResId));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public CharSequence getSummary() {
        if (summaryProvider != null) {
            return ((SummaryProvider) summaryProvider).provideSummary(this);
        }
        return summary;
    }

    public void setSummary(final CharSequence summary) {
        this.summary = summary;
        notifyChanged();
    }

    public void setSummary(final int summaryResId) {
        setSummary(context.getString(summaryResId));
    }

    /** The summary as set, without a provider or formatting. */
    protected CharSequence getRawSummary() {
        return summary;
    }

    public final SummaryProvider getSummaryProvider() {
        return summaryProvider;
    }

    public final void setSummaryProvider(final SummaryProvider summaryProvider) {
        this.summaryProvider = summaryProvider;
        notifyChanged();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(final boolean enabled) {
        this.enabled = enabled;
        notifyChanged();
    }

    public final boolean isVisible() {
        return visible;
    }

    public final void setVisible(final boolean visible) {
        this.visible = visible;
        notifyChanged();
    }

    public boolean isSelectable() {
        return selectable;
    }

    public void setSelectable(final boolean selectable) {
        this.selectable = selectable;
    }

    public boolean isPersistent() {
        return persistent;
    }

    public void setPersistent(final boolean persistent) {
        this.persistent = persistent;
    }

    protected boolean shouldPersist() {
        return manager != null && persistent && hasKey();
    }

    public void setDefaultValue(final Object defaultValue) {
        this.defaultValue = defaultValue;
    }

    /** The default value given to {@link #setDefaultValue}. */
    public Object getDefaultValue() {
        return defaultValue;
    }

    public int getOrder() {
        return order;
    }

    public void setOrder(final int order) {
        this.order = order;
    }

    public void setDependency(final String dependencyKey) {
        dependency = dependencyKey;
    }

    public String getDependency() {
        return dependency;
    }

    public Intent getIntent() {
        return intent;
    }

    public void setIntent(final Intent intent) {
        this.intent = intent;
    }

    public String getFragment() {
        return fragment;
    }

    public void setFragment(final String fragment) {
        this.fragment = fragment;
    }

    public Bundle getExtras() {
        if (extras == null) {
            extras = new Bundle();
        }
        return extras;
    }

    public Bundle peekExtras() {
        return extras;
    }

    // ---- appearance: kept for compatibility, the plugin's screen does not use them ----

    public void setIcon(final Drawable icon) {
    }

    public void setIcon(final int iconResId) {
    }

    public Drawable getIcon() {
        return null;
    }

    public void setIconSpaceReserved(final boolean reserved) {
    }

    public boolean isIconSpaceReserved() {
        return false;
    }

    public void setSingleLineTitle(final boolean singleLine) {
    }

    public boolean isSingleLineTitle() {
        return false;
    }

    public void setLayoutResource(final int layoutResId) {
    }

    public void setWidgetLayoutResource(final int widgetLayoutResId) {
    }

    public void setShouldDisableView(final boolean shouldDisableView) {
    }

    public void setCopyingEnabled(final boolean enabled) {
    }

    public void setPersistentKey(final String key) {
        setKey(key);
    }

    // ---- listeners ----

    public OnPreferenceChangeListener getOnPreferenceChangeListener() {
        return changeListener;
    }

    public void setOnPreferenceChangeListener(final OnPreferenceChangeListener listener) {
        changeListener = listener;
    }

    public OnPreferenceClickListener getOnPreferenceClickListener() {
        return clickListener;
    }

    public void setOnPreferenceClickListener(final OnPreferenceClickListener listener) {
        clickListener = listener;
    }

    /** Asks the listener; true when the new value should be kept. */
    public boolean callChangeListener(final Object newValue) {
        return changeListener == null || changeListener.onPreferenceChange(this, newValue);
    }

    /** What a tap does for a plain preference: the click listener, then the intent. */
    public void performClick() {
        if (!isEnabled() || !isSelectable()) {
            return;
        }
        if (clickListener != null && clickListener.onPreferenceClick(this)) {
            return;
        }
        if (intent != null) {
            try {
                final Intent i = new Intent(intent);
                if (!(context instanceof android.app.Activity)) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                context.startActivity(i);
            } catch (final RuntimeException ignored) {
                // no app for it
            }
        }
    }

    // ---- hierarchy ----

    protected void onAttachedToHierarchy(final PreferenceManager preferenceManager) {
        manager = preferenceManager;
        if (shouldPersist() && getSharedPreferences().contains(key)) {
            onSetInitialValue(null);
        } else if (defaultValue != null) {
            onSetInitialValue(defaultValue);
        }
    }

    protected void onSetInitialValue(final Object defaultValue) {
    }

    /** Tells the screen that something shown changed. */
    protected void notifyChanged() {
        if (manager != null) {
            manager.notifyChanged(this);
        }
    }

    // ---- persistence ----

    protected boolean persistString(final String value) {
        if (!shouldPersist()) {
            return false;
        }
        getSharedPreferences().edit().putString(key, value).apply();
        return true;
    }

    protected String getPersistedString(final String defaultReturnValue) {
        if (!shouldPersist()) {
            return defaultReturnValue;
        }
        try {
            return getSharedPreferences().getString(key, defaultReturnValue);
        } catch (final ClassCastException e) {
            return defaultReturnValue;
        }
    }

    public boolean persistStringSet(final Set<String> values) {
        if (!shouldPersist()) {
            return false;
        }
        getSharedPreferences().edit().putStringSet(key, values).apply();
        return true;
    }

    public Set<String> getPersistedStringSet(final Set<String> defaultReturnValue) {
        if (!shouldPersist()) {
            return defaultReturnValue;
        }
        try {
            return getSharedPreferences().getStringSet(key, defaultReturnValue);
        } catch (final ClassCastException e) {
            return defaultReturnValue;
        }
    }

    protected boolean persistInt(final int value) {
        if (!shouldPersist()) {
            return false;
        }
        getSharedPreferences().edit().putInt(key, value).apply();
        return true;
    }

    protected int getPersistedInt(final int defaultReturnValue) {
        if (!shouldPersist()) {
            return defaultReturnValue;
        }
        try {
            return getSharedPreferences().getInt(key, defaultReturnValue);
        } catch (final ClassCastException e) {
            return defaultReturnValue;
        }
    }

    protected boolean persistBoolean(final boolean value) {
        if (!shouldPersist()) {
            return false;
        }
        getSharedPreferences().edit().putBoolean(key, value).apply();
        return true;
    }

    protected boolean getPersistedBoolean(final boolean defaultReturnValue) {
        if (!shouldPersist()) {
            return defaultReturnValue;
        }
        try {
            return getSharedPreferences().getBoolean(key, defaultReturnValue);
        } catch (final ClassCastException e) {
            return defaultReturnValue;
        }
    }

    protected boolean persistLong(final long value) {
        if (!shouldPersist()) {
            return false;
        }
        getSharedPreferences().edit().putLong(key, value).apply();
        return true;
    }

    protected long getPersistedLong(final long defaultReturnValue) {
        if (!shouldPersist()) {
            return defaultReturnValue;
        }
        try {
            return getSharedPreferences().getLong(key, defaultReturnValue);
        } catch (final ClassCastException e) {
            return defaultReturnValue;
        }
    }

    protected boolean persistFloat(final float value) {
        if (!shouldPersist()) {
            return false;
        }
        getSharedPreferences().edit().putFloat(key, value).apply();
        return true;
    }

    protected float getPersistedFloat(final float defaultReturnValue) {
        if (!shouldPersist()) {
            return defaultReturnValue;
        }
        try {
            return getSharedPreferences().getFloat(key, defaultReturnValue);
        } catch (final ClassCastException e) {
            return defaultReturnValue;
        }
    }

    @Override
    public int compareTo(final Preference other) {
        return Integer.compare(order, other.order);
    }

    @Override
    public String toString() {
        return String.valueOf(title) + " " + String.valueOf(getSummary());
    }
}
