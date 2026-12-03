package androidx.preference;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.EditText;

/** A text setting (see {@link Preference}). */
public class EditTextPreference extends DialogPreference {
    public interface OnBindEditTextListener {
        void onBindEditText(EditText editText);
    }

    private String text;
    private OnBindEditTextListener onBindEditTextListener;

    public EditTextPreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                              final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public EditTextPreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public EditTextPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public EditTextPreference(final Context context) {
        this(context, null, 0, 0);
    }

    public void setText(final String text) {
        this.text = text;
        persistString(text);
        notifyChanged();
    }

    public String getText() {
        return text;
    }

    @Override
    protected void onSetInitialValue(final Object defaultValue) {
        text = getPersistedString(defaultValue == null ? null : defaultValue.toString());
    }

    public boolean shouldDisableDependents() {
        return TextUtils.isEmpty(text);
    }

    public void setOnBindEditTextListener(final OnBindEditTextListener listener) {
        onBindEditTextListener = listener;
    }

    public OnBindEditTextListener getOnBindEditTextListener() {
        return onBindEditTextListener;
    }

    /** Shows the text, or "Not set". */
    public static final class SimpleSummaryProvider implements SummaryProvider<EditTextPreference> {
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
        public CharSequence provideSummary(final EditTextPreference preference) {
            return TextUtils.isEmpty(preference.getText()) ? "(vazio)" : preference.getText();
        }
    }
}
