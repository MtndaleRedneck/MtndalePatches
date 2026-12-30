package app.mtndalepatches.extension.swiftkey.voice;

/**
 * Which of the words read so far become permanent, once the audio is too long to keep reading again. Whole
 * sentences go where there is one that ended a while ago; the last few seconds always stay open.
 */
final class Split {
    private Split() {}

    static final float SETTLE = 20f, FORCE = 26f, OPEN = 5f;

    /**
     * The first token that stays open, or 0 for none. Times are each token's start in seconds, in audio that is
     * `seconds` long. A token beginning with a space (or the model's word mark) starts a word.
     */
    static int at(String[] tokens, float[] times, float seconds) {
        if (seconds < SETTLE || tokens.length != times.length) return 0;
        int word = 0;
        for (int i = tokens.length - 1; i > 0; i--) {
            if (!startsWord(tokens[i]) || times[i] > seconds - OPEN) continue;
            if (word == 0) word = i;
            if (endsSentence(tokens[i - 1])) return i;
        }
        // One very long sentence: cut between two words.
        return seconds >= FORCE ? word : 0;
    }

    private static boolean startsWord(String token) {
        return !token.isEmpty() && (token.charAt(0) == ' ' || token.charAt(0) == '\u2581');
    }

    private static boolean endsSentence(String token) {
        return !token.isEmpty() && ".?!".indexOf(token.charAt(token.length() - 1)) >= 0;
    }

    /** The text of tokens from (inclusive) to (exclusive). */
    static String text(String[] tokens, int from, int to) {
        StringBuilder text = new StringBuilder();
        for (int i = from; i < to; i++) text.append(tokens[i]);
        return text.toString().replace('\u2581', ' ').trim();
    }
}
