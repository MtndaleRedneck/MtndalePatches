package app.mtndalepatches.extension.swiftkey.voice;

import java.util.ArrayDeque;
import java.util.ArrayList;

/**
 * The microphone's audio that is still being worked on. A pause never cuts it: the model reads all of it again as
 * it grows, so punctuation follows the whole of what was said and not how long the speaker stopped for. Words only
 * become permanent from its start, once it is long (see Split). Samples are 16 kHz.
 *
 * A long quiet stretch is shortened before the model sees it, since the model ends a sentence at a long silence:
 * the start of the quiet and its last half second are kept, so a word the detector hears late is still whole.
 * Audio the detector never fired in is dropped, because the model makes up sentences from noise.
 *
 * Fed by the listening thread, read and trimmed by the decoder thread.
 */
final class Capture {
    interface Sink {
        /** The first speech of the session. */
        void started();
        /** There is something new to read. False if it was not taken (the decoder is busy). */
        boolean changed();
    }

    /** Quiet kept at the start of a pause, on top of what the detector needs to call it quiet. */
    static final int HEAD = 1600;
    /** Quiet kept before speech comes back. */
    static final int TAIL = 8000;
    static final int LIVE_EVERY = 16000;

    private final Sink sink;
    private final ArrayList<float[]> audio = new ArrayList<>();
    private final ArrayDeque<float[]> tail = new ArrayDeque<>();
    private int length;
    private int tailLength;
    /** Quiet samples since the last speech. */
    private int quiet;
    /** The detector has fired in the audio still held. */
    private boolean voiced;
    private boolean started;
    /** Speech samples not yet handed to the decoder. */
    private int unread;

    Capture(Sink sink) { this.sink = sink; }

    /** One read and the detector's verdict on it. */
    void feed(float[] chunk, boolean speech) {
        boolean first = false;
        boolean due;
        synchronized (this) {
            if (speech) {
                for (float[] part : tail) add(part);
                tail.clear();
                tailLength = 0;
                quiet = 0;
                add(chunk);
                voiced = true;
                first = !started;
                started = true;
                unread += chunk.length;
                due = unread >= LIVE_EVERY;
            } else {
                quiet += chunk.length;
                if (voiced && quiet <= HEAD) add(chunk);
                else {
                    tail.add(chunk);
                    tailLength += chunk.length;
                    while (tailLength - tail.peek().length >= TAIL) tailLength -= tail.poll().length;
                }
                // The words said just before a pause show now.
                due = unread > 0;
            }
        }
        if (first) sink.started();
        if (due && sink.changed()) synchronized (this) { unread = 0; }
    }

    private void add(float[] part) {
        audio.add(part);
        length += part.length;
    }

    /**
     * The session is ending: the quiet still set aside belongs to it, as the last word's soft end can be heard as
     * quiet.
     */
    synchronized void end() {
        if (voiced) for (float[] part : tail) add(part);
        tail.clear();
        tailLength = 0;
    }

    /** All the audio still being worked on; empty when there is no speech in it. */
    synchronized float[] snapshot() {
        if (!voiced) return new float[0];
        float[] all = new float[length];
        int at = 0;
        for (float[] part : audio) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        return all;
    }

    /** Lets go of the oldest samples, whose words are now permanent. */
    synchronized void drop(int samples) {
        int left = Math.min(samples, length);
        length -= left;
        while (left > 0) {
            float[] part = audio.get(0);
            if (part.length <= left) {
                left -= part.length;
                audio.remove(0);
            } else {
                float[] rest = new float[part.length - left];
                System.arraycopy(part, left, rest, 0, rest.length);
                audio.set(0, rest);
                left = 0;
            }
        }
        if (length == 0) voiced = false;
    }
}
