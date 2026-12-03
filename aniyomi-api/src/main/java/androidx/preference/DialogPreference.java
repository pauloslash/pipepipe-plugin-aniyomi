package androidx.preference;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

/** A preference edited in a dialog (see {@link Preference}). */
public abstract class DialogPreference extends Preference {
    private CharSequence dialogTitle;
    private CharSequence dialogMessage;
    private CharSequence positiveButtonText;
    private CharSequence negativeButtonText;

    public DialogPreference(final Context context, final AttributeSet attrs, final int defStyleAttr,
                            final int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public DialogPreference(final Context context, final AttributeSet attrs, final int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public DialogPreference(final Context context, final AttributeSet attrs) {
        this(context, attrs, 0, 0);
    }

    public DialogPreference(final Context context) {
        this(context, null, 0, 0);
    }

    public CharSequence getDialogTitle() {
        return dialogTitle;
    }

    public void setDialogTitle(final CharSequence dialogTitle) {
        this.dialogTitle = dialogTitle;
    }

    public void setDialogTitle(final int dialogTitleResId) {
        setDialogTitle(getContext().getString(dialogTitleResId));
    }

    public CharSequence getDialogMessage() {
        return dialogMessage;
    }

    public void setDialogMessage(final CharSequence dialogMessage) {
        this.dialogMessage = dialogMessage;
    }

    public void setDialogMessage(final int dialogMessageResId) {
        setDialogMessage(getContext().getString(dialogMessageResId));
    }

    public CharSequence getPositiveButtonText() {
        return positiveButtonText;
    }

    public void setPositiveButtonText(final CharSequence text) {
        positiveButtonText = text;
    }

    public void setPositiveButtonText(final int resId) {
        setPositiveButtonText(getContext().getString(resId));
    }

    public CharSequence getNegativeButtonText() {
        return negativeButtonText;
    }

    public void setNegativeButtonText(final CharSequence text) {
        negativeButtonText = text;
    }

    public void setNegativeButtonText(final int resId) {
        setNegativeButtonText(getContext().getString(resId));
    }

    public void setDialogIcon(final Drawable icon) {
    }

    public void setDialogIcon(final int iconResId) {
    }

    public Drawable getDialogIcon() {
        return null;
    }

    public void setDialogLayoutResource(final int resId) {
    }

    public int getDialogLayoutResource() {
        return 0;
    }
}
