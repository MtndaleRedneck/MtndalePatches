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

    // A retired key that older exports still carry: the key that replaced it, and a value it overrides when on.
    private String retired, replacement, overridden;

    /** Accepts {@code oldKey} from older files. It sets {@code newKey} too, and when on, clears {@code clearedKey}. */
    public BackupOptions retired(String oldKey, String newKey, String clearedKey) {
        retired = oldKey;
        replacement = newKey;
        overridden = clearedKey;
        return this;
    }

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

    // An option that no longer exists, which older exports still carry. It is read and dropped.
    private String removed;

    public BackupOptions removed(String key) {
        removed = key;
        return this;
    }

    /** The keys a file may hold. */
    public Set<String> accepted() {
        Set<String> keys = new java.util.LinkedHashSet<>(defaults.keySet());
        if (removed != null) keys.add(removed);
        return keys;
    }

    public Map<String, Boolean> snapshot() {
        Map<String, Boolean> data = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> entry : defaults.entrySet()) {
            String key = entry.getKey();
            Boolean fallback = entry.getValue();
            if (explicitOnly.contains(key) && !preferences.contains(key)) continue;
            try {
                data.put(key, preferences.getBoolean(key, fallback));
            } catch (ClassCastException wrongType) {
                Failures.log(wrongType);
                data.put(key, fallback);
            }
        }
        return data;
    }

    /** Return exactly what the restore confirmation will display, omitting unchanged values. */
    public Map<String, Boolean> delta(Map<String, Boolean> decoded) {
        if (decoded == null) return Collections.emptyMap();
        Map<String, Boolean> incoming = new LinkedHashMap<>(decoded);
        incoming.remove(removed);
        if (!valid(incoming)) return Collections.emptyMap();
        Map<String, Boolean> current = snapshot();
        Map<String, Boolean> changes = new LinkedHashMap<>();
        if (retired != null && incoming.containsKey(retired)) {
            if (!incoming.containsKey(replacement)) incoming.put(replacement, incoming.get(retired));
            if (!current.containsKey(retired)) current.put(retired, false);
        }
        for (Map.Entry<String, Boolean> entry : incoming.entrySet()) {
            if (!entry.getValue().equals(current.get(entry.getKey()))) changes.put(entry.getKey(), entry.getValue());
        }
        // The retired key decides the new one while the new one is unset, so a change to it must not travel alone.
        if (retired != null && changes.containsKey(retired)) changes.put(replacement, incoming.get(replacement));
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
        if (retired != null && Boolean.TRUE.equals(previewed.get(retired))) editor.remove(overridden);
        return editor.commit();
    }
}
