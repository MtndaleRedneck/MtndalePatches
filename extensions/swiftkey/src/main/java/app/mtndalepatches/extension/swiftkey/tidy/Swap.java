package app.mtndalepatches.extension.swiftkey.tidy;

/**
 * Finds exactly what one dictation put into a text field, and replaces it only while the field is provably unchanged.
 * Plain Java, so every case runs on a desktop.
 */
public final class Swap {
    private Swap() {}

    /** Fields longer than this are left alone. */
    static final int MAX_FIELD = 100_000;
    /** The longest dictation that is offered for tidying. */
    static final int MAX_DICTATED = 6_000;

    /** The whole text of a field and its cursor. */
    public static final class Snapshot {
        final String text;
        final int from, to;

        public Snapshot(String text, int from, int to) {
            this.text = text;
            this.from = Math.min(from, to);
            this.to = Math.max(from, to);
        }

        boolean valid() {
            return text != null && text.length() <= MAX_FIELD && from >= 0 && to <= text.length();
        }
    }

    public interface Editor {
        /** Null unless the whole field can be read. */
        Snapshot read();
        boolean finishComposing();
        boolean select(int from, int to);
        boolean commit(String text);
    }

    /** One stretch of a field between two texts that must not change. */
    public static final class Span {
        final String head, text, tail;

        Span(String head, String text, String tail) {
            this.head = head;
            this.text = text;
            this.tail = tail;
        }

        Span with(String other) {
            return new Span(head, other, tail);
        }

        String field() {
            return head + text + tail;
        }

        int end() {
            return head.length() + text.length();
        }

        /** The field holds exactly this, with the cursor right after the span. */
        boolean holds(Snapshot now) {
            return now != null && now.valid() && now.from == end() && now.to == end() && now.text.equals(field());
        }
    }

    /** Where the next words will go: around the cursor, or around the selection they will replace. */
    static Span mark(Snapshot now) {
        if (now == null || !now.valid()) return null;
        return new Span(now.text.substring(0, now.from), "", now.text.substring(now.to));
    }

    /** What arrived since the mark, or null when anything around it changed. */
    static Span since(Span mark, Snapshot now) {
        if (mark == null || now == null || !now.valid() || now.from != now.to) return null;
        int start = mark.head.length(), end = now.from;
        if (end <= start || end - start > MAX_DICTATED || now.text.length() != end + mark.tail.length()
                || !now.text.startsWith(mark.head) || !now.text.endsWith(mark.tail)) return null;
        return new Span(mark.head, now.text.substring(start, end), mark.tail);
    }

    enum Result {
        /** The new text is in. */
        DONE,
        /** Nothing in the field was changed. */
        UNCHANGED,
        /** The field took the edit some other way; the old text should be offered back. */
        UNSURE
    }

    static Result replace(Editor editor, Span span, String replacement) {
        // A result too long to be read back could not be checked, so it is never written.
        if (!span.holds(editor.read()) || span.with(replacement).field().length() > MAX_FIELD) return Result.UNCHANGED;
        if (!editor.finishComposing() || !span.holds(editor.read())) return Result.UNCHANGED;
        // Writing over a selection is one step, so there is no moment with the words deleted and nothing in their place.
        boolean asked = editor.select(span.head.length(), span.end());
        Snapshot selected = editor.read();
        boolean ours = selected != null && selected.from == span.head.length() && selected.to == span.end();
        if (!asked || !ours || !span.field().equals(selected.text)) {
            // Undo only a selection that can be seen to be ours. Anything else is left where it is.
            if (ours) editor.select(span.end(), span.end());
            return Result.UNCHANGED;
        }
        boolean wrote = editor.commit(replacement);
        Snapshot after = editor.read();
        if (span.with(replacement).holds(after)) return Result.DONE;
        if (after != null && span.field().equals(after.text)) {
            if (after.from == span.head.length() && after.to == span.end()) editor.select(span.end(), span.end());
            return Result.UNCHANGED;
        }
        return wrote && restore(editor, span, replacement, after) ? Result.UNCHANGED : Result.UNSURE;
    }

    /** A field with a length limit keeps only the start of what is written. The old words fit, so put them back. */
    private static boolean restore(Editor editor, Span span, String replacement, Snapshot after) {
        if (after == null || !after.valid() || after.text.length() < span.head.length() + span.tail.length()
                || !after.text.startsWith(span.head) || !after.text.endsWith(span.tail)) return false;
        String wrote = after.text.substring(span.head.length(), after.text.length() - span.tail.length());
        int caret = span.head.length() + wrote.length();
        // A cut-off write leaves the cursor at its end. Anywhere else, someone else has been in the field.
        if (!replacement.startsWith(wrote) || after.from != caret || after.to != caret
                || !editor.select(span.head.length(), caret)) return false;
        Snapshot selected = editor.read();
        if (selected == null || selected.from != span.head.length()
                || selected.to != span.head.length() + wrote.length() || !after.text.equals(selected.text)) return false;
        return editor.commit(span.text) && span.holds(editor.read());
    }

    /**
     * For comparing what was recognized with what is in the field. Only spacing and capitals are the keyboard's to
     * change; every letter, mark, symbol and emoji must be there as it was heard.
     */
    static String unspaced(String text) {
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char at = text.charAt(i);
            if (!Character.isWhitespace(at)) plain.append(Character.toLowerCase(at));
        }
        return plain.toString();
    }
}
