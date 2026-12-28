package app.mtndalepatches.extension.swiftkey.voice;

import java.util.ArrayList;

/**
 * Cuts the microphone's audio into sentences. Driven one read at a time. Samples are 16 kHz. Used from one thread.
 *
 * Every read from the start of the microphone goes into the current segment, in order. Nothing is set aside or
 * trimmed. The speech detector only says where to cut, when to stop by itself, and that a segment had speech.
 * A segment is decoded if the detector fired in it or it holds SHORTEST audible samples; only a segment with
 * neither (a quiet room, a click) is left out, except that sound carrying straight on from a cut is kept. The
 * same rule applies however the segment ends. Cancel, withdrawal and errors never call end.
 */
final class Capture {
    interface Audio { float[] copy(); }
    interface Sink {
        /** Something that will be a sentence has started; what is composing is now permanent. */
        void started();
        /** The segment so far, for live words. False if it was not taken (the decoder is busy). */
        boolean live(Audio samples);
        /** A complete segment. */
        void sentence(float[] samples);
    }

    static final int SILENCE_STOP = 16000 * 2;
    static final int NOTHING_SAID_STOP = 16000 * 8;
    static final int ONSET_WAIT = 16000;
    static final int RECENT = 4800;
    static final int LIVE_EVERY = 16000;
    static final int LONGEST = 16000 * 30;
    static final int SHORTEST = 1600;
    static final double AUDIBLE = 0.01;

    private final Sink sink;
    private final ArrayList<float[]> segment = new ArrayList<>();
    private int length;
    /** The detector has fired in this segment. */
    private boolean voiced;
    private int loud;
    private boolean speaking;
    private boolean confirmed;
    private boolean submitted;
    /** Samples since the detector last heard speech, and since anything was last audible. */
    private int silent;
    private int quiet;
    private int sincePartial;
    /** The last decoded segment was cut in the middle of sound, and this one carries straight on from it. */
    private boolean broken;
    private boolean carried;

    Capture(Sink sink) { this.sink = sink; }

    private static boolean audible(float[] part) {
        double sum = 0;
        for (float x : part) sum += x * x;
        return part.length > 0 && sum / part.length > AUDIBLE * AUDIBLE;
    }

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
        boolean decode = voiced || carried || loud >= SHORTEST;
        if (decode) {
            if (!voiced) sink.started();
            submitted = true;
            sink.sentence(joined());
        }
        // What follows a cut through sound is the rest of that sound, however short. A quiet read ends that.
        broken = decode && !segment.isEmpty() && audible(segment.get(segment.size() - 1));
        segment.clear();
        length = 0;
        loud = 0;
        sincePartial = 0;
        voiced = false;
        speaking = false;
        carried = false;
    }

    /** One read and the detector's verdict on it. False once the session should end by itself. */
    boolean feed(float[] chunk, boolean speech) {
        if (segment.isEmpty() && broken && audible(chunk)) carried = true;
        broken = false;
        segment.add(chunk);
        length += chunk.length;
        if (audible(chunk)) {
            loud += chunk.length;
            quiet = 0;
        } else quiet += chunk.length;
        if (speech) {
            if (!voiced) {
                voiced = true;
                sink.started();
            }
            speaking = true;
            confirmed = true;
            silent = 0;
            sincePartial += chunk.length;
            if (sincePartial >= LIVE_EVERY && sink.live(this::joined)) sincePartial = 0;
        } else {
            silent += chunk.length;
            if (speaking) cut();
            // The rest of a cut sound ends at the first quiet read, and takes its pass with it.
            else if (carried && !voiced && !audible(chunk)) cut();
        }
        if (length >= LONGEST) cut();
        int limit = confirmed ? SILENCE_STOP : NOTHING_SAID_STOP;
        // Sound just now may be a word starting: it gets up to one more second.
        return silent <= limit || (quiet < RECENT && silent <= limit + ONSET_WAIT);
    }

    /** The session is ending normally. False if no segment was ever handed over to be decoded. */
    boolean end() {
        cut();
        return submitted;
    }
}
