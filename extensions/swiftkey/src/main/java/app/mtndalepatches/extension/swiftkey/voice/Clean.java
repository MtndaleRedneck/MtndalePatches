package app.mtndalepatches.extension.swiftkey.voice;

import app.mtndalepatches.extension.swiftkey.VoiceNames;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Takes hesitation sounds (um, uh and the like) out of recognised text, and nothing else: words stay as said.
 * "5 mm" and "the ER" are words, so "mm" is never taken.
 */
final class Clean {
    private Clean() {}

    private static final Set<String> SOUNDS = new HashSet<>(Arrays.asList("um", "uh", "uhm", "erm", "er", "hmm"));
    private static final Pattern GLUED = Pattern.compile("(?<=[a-z])\\$(?=\\d)");

    private static boolean ends(String token) {
        return token == null || ".?!".indexOf(token.charAt(token.length() - 1)) >= 0;
    }

    private static String trimEnd(String text, String marks) {
        int end = text.length();
        while (end > 0 && marks.indexOf(text.charAt(end - 1)) >= 0) end--;
        return text.substring(0, end);
    }

    static String fillers(String text) {
        ArrayList<String> kept = new ArrayList<>();
        boolean capital = false;
        for (String token : text.split(" ")) {
            if (token.isEmpty()) continue;
            String word = trimEnd(token, ".,?!");
            String before = kept.isEmpty() ? null : kept.get(kept.size() - 1);
            if (!SOUNDS.contains(word.toLowerCase(Locale.ROOT)) || word.equals("ER")) {
                kept.add(capital ? Character.toUpperCase(token.charAt(0)) + token.substring(1) : token);
                capital = false;
                continue;
            }
            if (ends(before)) capital = true;
            else if (ends(token)) {
                // The sentence's end moves back to the last real word.
                kept.set(kept.size() - 1, trimEnd(before, ",") + token.charAt(token.length() - 1));
                capital = true;
            }
        }
        // The model sometimes runs an amount into the word before it ("for$450").
        return GLUED.matcher(String.join(" ", kept)).replaceAll(" \\$");
    }

    /** Words to listen out for, as the keyboard sent them: plain words only, and not too many. */
    static String names(List<String> sent) {
        Set<String> names = new LinkedHashSet<>();
        if (sent != null) for (String name : sent) {
            if (name != null && name.matches("[A-Za-z'\\-]{2,30}")) names.add(name);
            if (names.size() == VoiceNames.MOST) break;
        }
        return String.join("/", names);
    }
}
