package app.mtndalepatches.extension.swiftkey.tidy;

/**
 * Whether dictated words that were in the field have since gone with all the rest of it, as when a message is sent.
 * Only a field seen holding text and now wholly empty counts: anything less certain keeps the words coming.
 * Plain Java, so every case runs on a desktop.
 */
final class Gone {
    /** How many times the field has been found emptied in this dictation. */
    int asked;
    private boolean written, held;

    void reset() {
        asked = 0;
        written = held = false;
    }

    /** Words are about to be written. */
    void wrote() { written = true; }

    /** A look a moment after writing. */
    void looked(boolean empty) {
        if (written && !empty) held = true;
    }

    /** True once for each time the field is found emptied; more words are then needed before it can be again. */
    boolean emptied(boolean empty) {
        if (!held || !empty) {
            looked(empty);
            return false;
        }
        asked++;
        written = held = false;
        return true;
    }
}
