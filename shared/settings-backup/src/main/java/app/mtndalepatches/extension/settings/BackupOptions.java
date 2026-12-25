package app.mtndalepatches.extension.settings;

import android.content.SharedPreferences;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Only named patch keys can be read or written, even if the host stores other values alongside them. */
public final class BackupOptions {
    private final SharedPreferences preferences;
    private final Map<String, Boolean> defaults;
    private final Set<String> explicitOnly;

    public BackupOptions(SharedPreferences preferences, Map<String, Boolean> defaults) {
        this(preferences, defaults, Collections.emptySet());
    }

    public BackupOptions(SharedPreferences preferences, Map<String, Boolean> defaults, Set<String> explicitOnly) {
        this.preferences = preferences;
        this.defaults = Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
        if (!defaults.keySet().containsAll(explicitOnly)) throw new IllegalArgumentException("Unknown optional setting");
        this.explicitOnly = Collections.unmodifiableSet(new java.util.LinkedHashSet<>(explicitOnly));
    }

    public Set<String> keys() { return defaults.keySet(); }

    public Map<String, Boolean> snapshot() {
        Map<String, Boolean> data = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> entry : defaults.entrySet()) {
            String key = entry.getKey();
            Boolean fallback = entry.getValue();
            if (explicitOnly.contains(key) && !preferences.contains(key)) continue;
            try {
                data.put(key, preferences.getBoolean(key, fallback));
            } catch (ClassCastException wrongType) {
                data.put(key, fallback);
            }
        }
        return data;
    }

    /** Return exactly what the restore confirmation will display, omitting unchanged values. */
    public Map<String, Boolean> delta(Map<String, Boolean> decoded) {
        if (!valid(decoded)) return Collections.emptyMap();
        Map<String, Boolean> current = snapshot();
        Map<String, Boolean> changes = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> entry : decoded.entrySet()) {
            if (!entry.getValue().equals(current.get(entry.getKey()))) changes.put(entry.getKey(), entry.getValue());
        }
        return changes;
    }

    private boolean valid(Map<String, Boolean> decoded) {
        if (decoded == null || decoded.isEmpty()) return false;
        for (Map.Entry<String, Boolean> entry : decoded.entrySet()) {
            if (!defaults.containsKey(entry.getKey()) || entry.getValue() == null) return false;
        }
        return true;
    }

    /** Call from a worker only with the snapshot shown to the user. Missing keys are left alone. */
    public boolean apply(Map<String, Boolean> previewed) {
        if (!valid(previewed)) return false;
        SharedPreferences.Editor editor = preferences.edit();
        for (Map.Entry<String, Boolean> entry : previewed.entrySet()) editor.putBoolean(entry.getKey(), entry.getValue());
        return editor.commit();
    }
}
