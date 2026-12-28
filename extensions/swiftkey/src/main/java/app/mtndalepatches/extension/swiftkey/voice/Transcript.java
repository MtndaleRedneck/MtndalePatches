package app.mtndalepatches.extension.swiftkey.voice;

import java.util.ArrayList;

/**
 * What has been said so far and what the keyboard has been told of it. In a segmented session the keyboard keeps
 * one composing sentence: show replaces it and commit makes it permanent. A finished sentence is committed at once.
 * One left composing is written again by the keyboard after the user has sent or cleared the text, so it comes back.
 * Used from one thread.
 */
final class Transcript {
    interface Text { void send(String text); }

    private final boolean segmented;
    private final Text show;
    private final Text commit;
    private final Runnable clear;
    /** True while live words are on screen that no finished sentence has confirmed. */
    private boolean guessing;
    private final ArrayList<String> said = new ArrayList<>();

    Transcript(boolean segmented, Text show, Text commit, Runnable clear) {
        this.segmented = segmented;
        this.show = show;
        this.commit = commit;
        this.clear = clear;
    }

    /** Live words of the sentence still being spoken. */
    void speaking(String text) {
        if (text.isEmpty()) return;
        guessing = true;
        if (segmented) show.send(text);
        else show.send(said.isEmpty() ? text : all() + " " + text);
    }

    /** A sentence is complete. An empty one takes back its own live words and nothing else. */
    void sentence(String text) {
        boolean guessed = guessing;
        guessing = false;
        if (text.isEmpty()) {
            if (guessed) {
                if (segmented || said.isEmpty()) clear.run();
                else show.send(all());
            }
            return;
        }
        said.add(text);
        show.send(segmented ? text : all());
        if (segmented) commit.send(text);
    }

    String all() { return String.join(" ", said); }
}
