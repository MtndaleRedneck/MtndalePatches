package app.mtndalepatches.extension.swiftkey.voice;

import java.util.ArrayList;

/**
 * The way it was, for the switch turned off: cuts the microphone's audio into sentences. Driven one read at a time. Samples are 16 kHz. Used from one thread.
 *
 * Every read from the start of the microphone goes into the current segment, in order. Nothing is set aside or
 * trimmed, except the start of a long quiet stretch. The speech detector says where to cut and which segments go to
 * the model: one it never fired in is dropped, because the model makes up sentences from noise ("I'm not sure if I
 * can do it" from three seconds of hum). Quiet never ends a session: it goes on until the user stops it.
 * The same rule applies however the segment ends. Cancel, withdrawal and errors never call end.
 */
final class Sentences {
    interface Audio { float[] copy(); }
    interface Sink {
        /** Something that will be a sentence has started; what is composing is now permanent. */
        void started();
        /** The segment so far, for live words. False if it was not taken (the decoder is busy). */
        boolean live(Audio samples);
        /** A complete segment. */
        void sentence(float[] samples);
    }

    static final int RECENT = 4800;
    static final int LIVE_EVERY = 16000;
    static final int LONGEST = 16000 * 30;

    private final Sink sink;
    private final ArrayList<float[]> segment = new ArrayList<>();
    private int length;
    /** The detector has fired in this segment. */
    private boolean voiced;
    private boolean speaking;
    private boolean submitted;
    private int sincePartial;

    Sentences(Sink sink) { this.sink = sink; }

    private float[] joined() {
        float[] all = new float[length];
        int at = 0;
        for (float[] part : segment) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        return all;
    }

    private void cut() {
        if (voiced) {
            submitted = true;
            sink.sentence(joined());
        }
        segment.clear();
        length = 0;
        sincePartial = 0;
        voiced = false;
        speaking = false;
    }

    /** One read and the detector's verdict on it. */
    void feed(float[] chunk, boolean speech) {
        segment.add(chunk);
        length += chunk.length;
        if (speech) {
            if (!voiced) {
                voiced = true;
                sink.started();
            }
            speaking = true;
            sincePartial += chunk.length;
            if (sincePartial >= LIVE_EVERY && sink.live(this::joined)) sincePartial = 0;
        } else if (speaking) cut();
        if (length >= LONGEST) {
            if (voiced) cut();
            // Nothing in it: only the latest sound is kept, in case a word is just starting.
            else while (length > RECENT) length -= segment.remove(0).length;
        }
    }

    /** The session is ending normally. False if no segment was ever handed over to be decoded. */
    boolean end() {
        cut();
        return submitted;
    }
}
