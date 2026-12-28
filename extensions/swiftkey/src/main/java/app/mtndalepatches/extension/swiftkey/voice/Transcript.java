package app.mtndalepatches.extension.swiftkey.voice;

import java.util.ArrayList;

/**
 * What has been said so far and what the keyboard has been told of it. In a segmented session the keyboard keeps
 * one composing sentence: show replaces it, commit makes it permanent, and at the end of the session it commits
 * what is still composing itself. Used from one thread.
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
    private String composing;

    Transcript(boolean segmented, Text show, Text commit, Runnable clear) {
        this.segmented = segmented;
        this.show = show;
        this.commit = commit;
        this.clear = clear;
    }

    /** Makes the finished sentence permanent, once. Called before anything newer is shown. */
    void keep() {
        if (composing != null) commit.send(composing);
        composing = null;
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
        if (segmented) keep();
        said.add(text);
        show.send(segmented ? text : all());
        if (segmented) composing = text;
    }

    String all() { return String.join(" ", said); }
}
