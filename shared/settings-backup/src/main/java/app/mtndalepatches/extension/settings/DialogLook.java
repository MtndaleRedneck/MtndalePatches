package app.mtndalepatches.extension.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.widget.CheckedTextView;
import android.widget.ListView;
import android.widget.TextView;

/** Confirm boxes that look like the boxes on the settings screens. */
public final class DialogLook {
    private DialogLook() {}

    public static AlertDialog.Builder builder(Context context, boolean dark) {
        return new AlertDialog.Builder(context, dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    /** Shows the box; "removes" colors the button that deletes something red. */
    public static void show(AlertDialog box, boolean dark, boolean removes) {
        box.show();
        float dp = box.getContext().getResources().getDisplayMetrics().density;
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(dark ? 0xFF1C1E22 : 0xFFFAFAFC);
        fill.setCornerRadius(16 * dp);
        fill.setStroke(Math.round(dp), dark ? 0xFF303030 : 0xFFE6E6E6);
        box.getWindow().setBackgroundDrawable(new InsetDrawable(fill, Math.round(16 * dp)));
        int accent = dark ? 0xFF9CC9FF : 0xFF1265AA;
        TextView yes = box.getButton(AlertDialog.BUTTON_POSITIVE);
        if (yes != null) yes.setTextColor(removes ? dark ? 0xFFFF7B72 : 0xFFB3261E : accent);
        TextView no = box.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (no != null) no.setTextColor(accent);
        ListView choices = box.getListView();
        // The rows are made after the box is laid out.
        if (choices != null) choices.post(() -> {
            for (int i = 0; i < choices.getChildCount(); i++) {
                View row = choices.getChildAt(i);
                if (!(row instanceof CheckedTextView)) continue;
                // The framework draws the radio button beside the text, not as a check mark.
                ColorStateList tint = new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                        new int[]{0xFF1F6FEB, 0xFF8B8F98});
                ((CheckedTextView) row).setCheckMarkTintList(tint);
                ((CheckedTextView) row).setCompoundDrawableTintList(tint);
            }
        });
    }
}
