package app.mtndalepatches.extension.github;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Experimental native fields for fixtures. Not connected to a live repo or posting route. */
final class IssueFormFields {
    private IssueFormFields() { }

    static View preview(Context context, IssueFormSpec spec) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(context, 20);
        content.setPadding(inset, dp(context, 12), inset, dp(context, 24));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView name = addText(content, spec.name, 24);
        name.setAccessibilityHeading(true);
        if (!spec.description.isEmpty()) addText(content, spec.description, 14);
        addEdit(content, "Title (required)", "", spec.title, false);
        for (IssueFormSpec.Field field : spec.fields) addField(content, field);
        return scroll;
    }

    private static void addField(LinearLayout content, IssueFormSpec.Field field) {
        String label = field.required ? field.label + " (required)" : field.label;
        switch (field.kind) {
            case INPUT:
            case TEXTAREA:
                if (!field.description.isEmpty()) addText(content, field.description, 14);
                addEdit(content, label, field.placeholder, field.initial, field.kind == IssueFormSpec.Kind.TEXTAREA);
                break;
            case DROPDOWN:
                addText(content, label, 16);
                if (!field.description.isEmpty()) addText(content, field.description, 14);
                if (field.multiple) {
                    for (int i = 0; i < field.options.size(); i++) addCheck(content, field.options.get(i), i == field.selected);
                } else {
                    Context context = content.getContext();
                    List<String> choices = new ArrayList<>();
                    choices.add("Choose an option");
                    for (IssueFormSpec.Option option : field.options) choices.add(option.label);
                    Spinner spinner = new Spinner(context);
                    spinner.setContentDescription(label);
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, choices);
                    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                    spinner.setAdapter(adapter);
                    spinner.setSelection(field.selected + 1);
                    spinner.setMinimumHeight(dp(context, 48));
                    content.addView(spinner, row());
                }
                break;
            case CHECKBOXES:
                addText(content, label, 16);
                if (!field.description.isEmpty()) addText(content, field.description, 14);
                for (IssueFormSpec.Option option : field.options) addCheck(content, option, false);
                break;
            case MARKDOWN:
                // Read-only text for the preview. Do not execute HTML or auto-link arbitrary destinations.
                addText(content, field.initial, 14);
                break;
        }
    }

    private static void addEdit(LinearLayout content, String label, String placeholder, String value, boolean multiline) {
        Context context = content.getContext();
        TextView labelView = addText(content, label, 16);
        EditText edit = new EditText(context);
        int id = View.generateViewId();
        edit.setId(id);
        labelView.setLabelFor(id);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multiline) edit.setMinLines(3);
        else edit.setSingleLine(true);
        edit.setHint(placeholder);
        edit.setText(value);
        edit.setMinimumHeight(dp(context, 48));
        content.addView(edit, row());
    }

    private static void addCheck(LinearLayout content, IssueFormSpec.Option option, boolean selected) {
        CheckBox check = new CheckBox(content.getContext());
        check.setText(option.required ? option.label + " (required)" : option.label);
        check.setChecked(selected);
        check.setMinimumHeight(dp(content.getContext(), 48));
        content.addView(check, row());
    }

    private static TextView addText(LinearLayout content, CharSequence text, float size) {
        TextView view = new TextView(content.getContext());
        view.setText(text);
        view.setTextSize(size);
        LinearLayout.LayoutParams params = row();
        params.topMargin = dp(content.getContext(), 10);
        content.addView(view, params);
        return view;
    }

    private static LinearLayout.LayoutParams row() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context context, int amount) {
        return Math.round(amount * context.getResources().getDisplayMetrics().density);
    }
}
