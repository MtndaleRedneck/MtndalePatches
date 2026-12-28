package app.mtndalepatches.extension.swiftkey.tidy;

/**
 * The words from before a Tidy up, held in memory for ten minutes. While a rescue is pending (there is no Undo to
 * get them back with) nothing may take their place. Plain Java, so every case runs on a desktop.
 */
final class Held {
    static final long KEEP_MS = 10 * 60 * 1000;

    private String words, earlier;
    private long until, earlierUntil;
    private boolean rescue;

    /** The held words, or null when there are none. */
    String words(long now) {
        if (words != null && now > until) clear();
        return words;
    }

    boolean rescuePending(long now) {
        return words(now) != null && rescue;
    }

    /** Takes these words before a write. False, and nothing may be written, while a rescue is pending. */
    boolean stage(String original, long now) {
        if (rescuePending(now)) return false;
        earlier = words;
        earlierUntil = until;
        words = original;
        until = now + KEEP_MS;
        rescue = false;
        return true;
    }

    /** The write staged last changed nothing. */
    void unchanged() {
        words = earlier;
        until = earlierUntil;
        rescue = false;
    }

    /** These words can no longer be had back with Undo. */
    void lost(String original, long now) {
        words = original;
        until = now + KEEP_MS;
        rescue = true;
    }

    /** The strip with Undo went away through no choice of the user. */
    void stripLost() {
        rescue = words != null;
    }

    void clear() {
        words = null;
        earlier = null;
        rescue = false;
    }
}
