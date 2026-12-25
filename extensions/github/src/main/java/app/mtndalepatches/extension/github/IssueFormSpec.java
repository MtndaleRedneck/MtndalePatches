package app.mtndalepatches.extension.github;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Native-form preview data. No sign-in state, network, or submission code belongs here. */
final class IssueFormSpec {
    private static final Set<String> KNOWN_FORM_KEYS = known("name", "description", "title", "labels", "assignees", "body");
    private static final Set<String> KNOWN_FIELD_KEYS = known("type", "id", "attributes", "validations");
    private static final Set<String> KNOWN_ATTRIBUTES = known("label", "description", "placeholder", "value", "render", "options", "default", "multiple");
    private static final Pattern FIELD_ID = Pattern.compile("[a-zA-Z0-9_-]+");

    enum Kind { INPUT, TEXTAREA, DROPDOWN, CHECKBOXES, MARKDOWN }

    static final class Option {
        final String label;
        final boolean required;

        Option(String label, boolean required) {
            this.label = label;
            this.required = required;
        }
    }

    static final class Field {
        final Kind kind;
        final String id, label, description, placeholder, initial, render;
        final boolean required, multiple;
        final List<Option> options;
        final int selected;

        Field(Kind kind, String id, Map<?, ?> attr, boolean required, boolean multiple, List<Option> options, int selected) {
            this.kind = kind;
            this.id = id;
            label = text(attr, "label");
            description = text(attr, "description");
            placeholder = text(attr, "placeholder");
            initial = text(attr, "value");
            render = text(attr, "render");
            this.required = required;
            this.multiple = multiple;
            this.options = Collections.unmodifiableList(options);
            this.selected = selected;
        }
    }

    final String name, description, title;
    final List<String> labels, assignees;
    final List<Field> fields;

    private IssueFormSpec(Map<?, ?> document, List<Field> fields) {
        name = text(document, "name");
        description = text(document, "description");
        title = text(document, "title");
        labels = csvOrList(document.get("labels"));
        assignees = csvOrList(document.get("assignees"));
        this.fields = Collections.unmodifiableList(fields);
    }

    /** Null means use the unchanged browser route rather than showing a partial form. */
    static IssueFormSpec parseForPreview(String yaml) {
        if (yaml == null || yaml.length() > 64 * 1024 || yaml.indexOf('\t') >= 0) return null;
        String[] lines = yaml.split("\n", -1);
        if (lines.length > 1200) return null;
        for (String line : lines) {
            if (line.length() > 4096) return null;
            int spaces = 0;
            while (spaces < line.length() && line.charAt(spaces) == ' ') spaces++;
            if (spaces > 48) return null; // Bound recursion in the vendored restricted YAML parser.
        }
        try {
            Map<?, ?> document = map(MiniYaml.parse(yaml));
            require(KNOWN_FORM_KEYS.containsAll(document.keySet()) && !text(document, "name").trim().isEmpty());
            List<?> items = list(document.get("body"));
            require(!items.isEmpty() && items.size() <= 50);
            Set<String> seen = new HashSet<>();
            List<Field> fields = new ArrayList<>();
            for (Object item : items) {
                Map<?, ?> field = map(item);
                require(KNOWN_FIELD_KEYS.containsAll(field.keySet()));
                Kind kind = Kind.valueOf(text(field, "type").toUpperCase(java.util.Locale.ROOT));
                String id = text(field, "id");
                if (!id.isEmpty()) require(FIELD_ID.matcher(id).matches() && seen.add(id));
                Map<?, ?> attr = map(field.get("attributes"));
                require(KNOWN_ATTRIBUTES.containsAll(attr.keySet()));
                boolean isMarkdown = kind == Kind.MARKDOWN;
                if (isMarkdown) require(!text(attr, "value").trim().isEmpty() && !field.containsKey("validations"));
                else require(!text(attr, "label").trim().isEmpty());
                Map<?, ?> validations = field.containsKey("validations") ? map(field.get("validations")) : Collections.emptyMap();
                require(known("required").containsAll(validations.keySet()));
                boolean multiple = flag(attr, "multiple");
                if (attr.containsKey("multiple") || attr.containsKey("default")) require(kind == Kind.DROPDOWN);
                List<Option> options = new ArrayList<>();
                int selected = -1;
                if (kind == Kind.DROPDOWN || kind == Kind.CHECKBOXES) {
                    List<?> optionItems = list(attr.get("options"));
                    require(!optionItems.isEmpty() && optionItems.size() <= 100);
                    for (Object option : optionItems) {
                        if (kind == Kind.DROPDOWN) options.add(new Option(nonempty(option), false));
                        else {
                            Map<?, ?> entry = map(option);
                            require(known("label", "required").containsAll(entry.keySet()));
                            options.add(new Option(nonempty(entry.get("label")), flag(entry, "required")));
                        }
                    }
                    if (attr.containsKey("default")) {
                        selected = Integer.parseInt(text(attr, "default"));
                        require(selected >= 0 && selected < options.size());
                    }
                } else require(!attr.containsKey("options"));
                fields.add(new Field(kind, id, attr, flag(validations, "required"), multiple, options, selected));
            }
            return new IssueFormSpec(document, fields);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Set<String> known(String... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Unsupported issue form");
    }

    private static Map<?, ?> map(Object value) {
        require(value instanceof Map);
        return (Map<?, ?>) value;
    }

    private static List<?> list(Object value) {
        require(value instanceof List);
        return (List<?>) value;
    }

    private static String text(Map<?, ?> map, String key) {
        if (!map.containsKey(key)) return "";
        Object value = map.get(key);
        require(value instanceof String);
        return (String) value;
    }

    private static boolean flag(Map<?, ?> map, String key) {
        if (!map.containsKey(key)) return false;
        String value = text(map, key);
        require(value.equals("true") || value.equals("false"));
        return value.equals("true");
    }

    private static String nonempty(Object value) {
        require(value instanceof String && !((String) value).trim().isEmpty());
        return (String) value;
    }

    private static List<String> csvOrList(Object item) {
        if (item == null || "".equals(item)) return Collections.emptyList();
        List<?> list = item instanceof String ? Arrays.asList(((String) item).split(",", -1)) : list(item);
        require(list.size() <= 50);
        List<String> result = new ArrayList<>();
        for (Object entry : list) result.add(nonempty(entry).trim());
        return Collections.unmodifiableList(result);
    }
}
