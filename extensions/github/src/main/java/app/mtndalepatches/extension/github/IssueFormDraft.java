package app.mtndalepatches.extension.github;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** User-entered draft only. There is no network or credential handling in this class. */
final class IssueFormDraft {
    final String title, markdown;
    final List<String> labels, assignees;

    private IssueFormDraft(String title, String markdown, IssueFormSpec spec) {
        this.title = title;
        this.markdown = markdown;
        labels = spec.labels;
        assignees = spec.assignees;
    }

    /** Each key is the original field index. Choices are indexes encoded as strings, not trusted labels. */
    static IssueFormDraft forReview(IssueFormSpec spec, String enteredTitle, Map<Integer, List<String>> answers) {
        String title = enteredTitle.trim();
        if (title.isEmpty() || title.length() > 1024 || title.contains("\n") || title.contains("\r")) throw new IllegalArgumentException("Enter a title on one line");
        for (Integer index : answers.keySet()) {
            if (index == null || index < 0 || index >= spec.fields.size()) throw new IllegalArgumentException("Unknown form field");
        }
        List<String> sections = new ArrayList<>();
        for (int index = 0; index < spec.fields.size(); index++) {
            IssueFormSpec.Field field = spec.fields.get(index);
            List<String> values = answers.getOrDefault(index, Collections.emptyList());
            String value;
            switch (field.kind) {
                case INPUT:
                case TEXTAREA:
                    if (values.size() > 1) throw new IllegalArgumentException("Enter one value for " + field.label);
                    value = values.isEmpty() ? field.initial : values.get(0);
                    if (value == null || value.length() > 64 * 1024) throw new IllegalArgumentException("Answer is too long: " + field.label);
                    if (field.kind == IssueFormSpec.Kind.INPUT && (value.contains("\n") || value.contains("\r"))) {
                        throw new IllegalArgumentException("Enter one line for " + field.label);
                    }
                    if (!value.trim().isEmpty() && !field.render.isEmpty()) value = fenced(field.render, value);
                    break;
                case DROPDOWN:
                case CHECKBOXES:
                    value = choices(field, values);
                    break;
                default:
                    if (!values.isEmpty()) throw new IllegalArgumentException("Read-only form text cannot be answered");
                    continue;
            }
            if (value.trim().isEmpty()) {
                if (field.required) throw new IllegalArgumentException("Answer " + field.label);
                value = "_No response_";
            }
            sections.add("### " + field.label + "\n\n" + value);
        }
        return new IssueFormDraft(title, String.join("\n\n", sections), spec);
    }

    private static String choices(IssueFormSpec.Field field, List<String> values) {
        if (field.kind == IssueFormSpec.Kind.DROPDOWN && !field.multiple && values.size() > 1) {
            throw new IllegalArgumentException("Choose one option for " + field.label);
        }
        Set<Integer> selected = new HashSet<>();
        for (String value : values) {
            int index = Integer.parseInt(value);
            if (index < 0 || index >= field.options.size() || !selected.add(index)) {
                throw new IllegalArgumentException("Invalid option for " + field.label);
            }
        }
        List<String> written = new ArrayList<>();
        for (int i = 0; i < field.options.size(); i++) {
            IssueFormSpec.Option option = field.options.get(i);
            boolean checked = selected.contains(i);
            if (option.required && !checked) throw new IllegalArgumentException("Check " + option.label);
            if (field.kind == IssueFormSpec.Kind.CHECKBOXES) written.add((checked ? "- [x] " : "- [ ] ") + option.label);
            else if (checked) written.add(option.label);
        }
        if (field.required && selected.isEmpty()) throw new IllegalArgumentException("Choose an option for " + field.label);
        return String.join(field.kind == IssueFormSpec.Kind.CHECKBOXES ? "\n" : ", ", written);
    }

    private static String fenced(String language, String value) {
        if (!language.matches("[A-Za-z0-9_+.-]+")) throw new IllegalArgumentException("Unsupported code language");
        int longest = 2;
        int run = 0;
        for (int i = 0; i < value.length(); i++) {
            run = value.charAt(i) == '`' ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        char[] ticks = new char[longest + 1];
        java.util.Arrays.fill(ticks, '`');
        String fence = new String(ticks);
        return fence + language + "\n" + value + "\n" + fence;
    }
}
