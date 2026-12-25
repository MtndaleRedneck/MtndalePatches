package app.mtndalepatches.extension.settings;

import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Versioned, settings-only backup. Callers pass their own allowlist, never an entire preference store. */
public final class BackupFormat {
    private static final String SCHEMA = "mtndale-patch-settings-1";
    private static final int MAX_BYTES = 16 * 1024;
    private BackupFormat() {}

    public static String encode(String app, Map<String, Boolean> settings) throws IOException {
        StringWriter text = new StringWriter();
        try (JsonWriter writer = new JsonWriter(text)) {
            writer.setIndent("  ");
            writer.beginObject();
            writer.name("schema").value(SCHEMA);
            writer.name("app").value(app);
            writer.name("settings").beginObject();
            for (Map.Entry<String, Boolean> entry : settings.entrySet()) {
                writer.name(entry.getKey()).value(entry.getValue().booleanValue());
            }
            writer.endObject().endObject();
        }
        return text.toString() + "\n";
    }

    public static Map<String, Boolean> decode(InputStream input, String app, Set<String> allowed) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[1024];
        for (int n; (n = input.read(chunk)) != -1;) {
            if (n > MAX_BYTES - bytes.size()) throw invalid();
            bytes.write(chunk, 0, n);
        }
        String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            String schema = null;
            String target = null;
            Map<String, Boolean> values = null;
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "schema":
                        if (schema != null || reader.peek() != JsonToken.STRING) throw invalid();
                        schema = reader.nextString();
                        break;
                    case "app":
                        if (target != null || reader.peek() != JsonToken.STRING) throw invalid();
                        target = reader.nextString();
                        break;
                    case "settings":
                        if (values != null) throw invalid();
                        values = new LinkedHashMap<>();
                        reader.beginObject();
                        while (reader.hasNext()) {
                            String key = reader.nextName();
                            if (!allowed.contains(key) || values.containsKey(key) || reader.peek() != JsonToken.BOOLEAN) {
                                throw invalid();
                            }
                            values.put(key, reader.nextBoolean());
                        }
                        reader.endObject();
                        break;
                    default: throw invalid();
                }
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT || !SCHEMA.equals(schema) || !app.equals(target)
                || values == null || values.isEmpty()) throw invalid();
            return values;
        } catch (IllegalStateException mismatch) {
            throw invalid();
        }
    }

    private static IOException invalid() {
        return new IOException("This file does not contain supported patch settings for this app.");
    }
}
