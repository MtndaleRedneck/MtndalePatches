package app.mtndalepatches.extension.swiftkey.voice;

import app.mtndalepatches.extension.swiftkey.VoiceNames;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
        return token == null || !token.isEmpty() && ".?!".indexOf(token.charAt(token.length() - 1)) >= 0;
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

    /** A capital and then small letters only: "Asking", not "I", "PR" or "iPhone". */
    private static final Pattern TITLED = Pattern.compile("\\p{Lu}[\\p{Ll}'\u2019]+");

    private static String bare(String token) {
        return trimEnd(token, ".,?!;:").toLowerCase(Locale.ROOT);
    }

    /** Whether the token is a titled word that nothing before it explains: it doesn't open a sentence. */
    private static boolean inside(String[] tokens, int at) {
        String word = trimEnd(tokens[at], ".,?!;:\"')]\u201d\u2019");
        // A closing quote or bracket doesn't hide the end of the sentence before it.
        return at > 0 && !ends(trimEnd(tokens[at - 1], "\"')]\u201d\u2019")) && TITLED.matcher(word).matches()
                && !word.startsWith("I'") && !word.startsWith("I\u2019");
    }

    /** Two or more: one capital alone is most often just a name, and not worth a second reading. */
    static boolean capitalsInside(String text) {
        String[] tokens = text.split(" +");
        int found = 0;
        for (int i = 1; i < tokens.length; i++) if (inside(tokens, i)) found++;
        return found >= 2;
    }

    /**
     * The text with a capital inside a sentence dropped only where the plain reading of the same audio has that word
     * and never writes it with a capital. Words are matched by spelling, not by place, so a word the plain reading
     * writes both ways ("Apple makes apple pie") keeps what it had.
     */
    static String plainCapitals(String text, String plain) {
        Map<String, Boolean> small = new HashMap<>();
        for (String token : plain.split(" +")) {
            String word = bare(token);
            if (word.isEmpty()) continue;
            boolean lower = Character.isLowerCase(token.charAt(0));
            Boolean before = small.get(word);
            small.put(word, lower && (before == null || before));
        }
        String[] out = text.split(" +");
        String[] tokens = out.clone();
        for (int i = 1; i < tokens.length; i++) {
            if (inside(tokens, i) && Boolean.TRUE.equals(small.get(bare(tokens[i])))) {
                out[i] = Character.toLowerCase(tokens[i].charAt(0)) + tokens[i].substring(1);
            }
        }
        return String.join(" ", out);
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
