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

    /** A capital and then small letters only: "Asking", not "I", "PR" or "iPhone". */
    private static final Pattern TITLED = Pattern.compile("\\p{Lu}[\\p{Ll}'\u2019]+");

    private static String bare(String token) {
        return trimEnd(token, ".,?!;:").toLowerCase(Locale.ROOT);
    }

    /** Whether the token is a titled word that nothing before it explains: it doesn't open a sentence. */
    private static boolean inside(String[] tokens, int at) {
        String word = trimEnd(tokens[at], ".,?!;:");
        return at > 0 && !ends(tokens[at - 1]) && TITLED.matcher(word).matches()
                && !word.startsWith("I'") && !word.startsWith("I\u2019");
    }

    static boolean capitalInside(String text) {
        String[] tokens = text.split(" +");
        for (int i = 1; i < tokens.length; i++) if (inside(tokens, i)) return true;
        return false;
    }

    /**
     * The text with each capital inside a sentence dropped where the plain reading of the same audio wrote that word
     * small. Words are lined up by their longest common run, so words the two readings differ on keep their capitals.
     */
    static String plainCapitals(String text, String plain) {
        String[] a = text.split(" +");
        String[] b = plain.split(" +");
        int[][] common = new int[a.length + 1][b.length + 1];
        for (int i = a.length - 1; i >= 0; i--) {
            for (int j = b.length - 1; j >= 0; j--) {
                common[i][j] = bare(a[i]).equals(bare(b[j])) ? common[i + 1][j + 1] + 1
                        : Math.max(common[i + 1][j], common[i][j + 1]);
            }
        }
        String[] out = a.clone();
        for (int i = 0, j = 0; i < a.length && j < b.length; ) {
            if (bare(a[i]).equals(bare(b[j]))) {
                if (inside(a, i) && Character.isLowerCase(b[j].charAt(0))) {
                    out[i] = Character.toLowerCase(a[i].charAt(0)) + a[i].substring(1);
                }
                i++;
                j++;
            } else if (common[i + 1][j] >= common[i][j + 1]) i++;
            else j++;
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
