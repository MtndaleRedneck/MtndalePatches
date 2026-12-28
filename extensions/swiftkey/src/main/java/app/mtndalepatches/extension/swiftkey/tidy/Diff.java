package app.mtndalepatches.extension.swiftkey.tidy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What changed between the dictated text and the tidied one, sentence by sentence. */
final class Diff {
    private Diff() {}

    static final int SAME = 0, ADDED = 1, REMOVED = 2;

    static final class Word {
        final String text;
        final int kind;
        Word(String text, int kind) { this.text = text; this.kind = kind; }
    }

    static final class Sentence {
        final List<Word> words;
        /** True when this sentence now comes first and did not before. */
        final boolean movedToTop;
        Sentence(List<Word> words, boolean movedToTop) { this.words = words; this.movedToTop = movedToTop; }
    }

    static List<Sentence> compare(String before, String after) {
        List<String[]> old = sentences(before);
        boolean[] used = new boolean[old.size()];
        List<Sentence> result = new ArrayList<>();
        int position = 0;
        for (String[] sentence : sentences(after)) {
            int best = -1, score = 0;
            for (int i = 0; i < old.size(); i++) {
                if (used[i]) continue;
                int common = common(old.get(i), sentence)[0][0];
                if (common > score) { best = i; score = common; }
            }
            if (best < 0) {
                result.add(new Sentence(all(sentence, ADDED), false));
            } else {
                used[best] = true;
                result.add(new Sentence(diff(old.get(best), sentence), position == 0 && best > 0));
            }
            position++;
        }
        for (int i = 0; i < old.size(); i++) {
            if (!used[i]) result.add(new Sentence(all(old.get(i), REMOVED), false));
        }
        return result;
    }

    private static List<Word> all(String[] sentence, int kind) {
        List<Word> words = new ArrayList<>();
        for (String word : sentence) words.add(new Word(word, kind));
        return words;
    }

    private static List<String[]> sentences(String text) {
        List<String[]> all = new ArrayList<>();
        for (String sentence : text.trim().split("(?<=[.!?])\\s+|\\n+")) {
            if (!sentence.trim().isEmpty()) all.add(sentence.trim().split("\\s+"));
        }
        return all;
    }

    private static String plain(String word) {
        return word.toLowerCase(Locale.ROOT).replaceAll("^\\p{Punct}+|\\p{Punct}+$", "");
    }

    /** Longest common subsequence lengths of the two tails. */
    private static int[][] common(String[] a, String[] b) {
        int[][] length = new int[a.length + 1][b.length + 1];
        String[] left = new String[a.length], right = new String[b.length];
        for (int i = 0; i < a.length; i++) left[i] = plain(a[i]);
        for (int j = 0; j < b.length; j++) right[j] = plain(b[j]);
        for (int i = a.length - 1; i >= 0; i--) {
            for (int j = b.length - 1; j >= 0; j--) {
                length[i][j] = left[i].equals(right[j])
                        ? length[i + 1][j + 1] + 1 : Math.max(length[i + 1][j], length[i][j + 1]);
            }
        }
        return length;
    }

    private static List<Word> diff(String[] a, String[] b) {
        int[][] length = common(a, b);
        List<Word> words = new ArrayList<>();
        int i = 0, j = 0;
        while (i < a.length || j < b.length) {
            if (i < a.length && j < b.length && plain(a[i]).equals(plain(b[j]))) {
                words.add(new Word(b[j], SAME));
                i++;
                j++;
            } else if (i < a.length && (j == b.length || length[i + 1][j] >= length[i][j + 1])) {
                words.add(new Word(a[i++], REMOVED));
            } else {
                words.add(new Word(b[j++], ADDED));
            }
        }
        return words;
    }
}
