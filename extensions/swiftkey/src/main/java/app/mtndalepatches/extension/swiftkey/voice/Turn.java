package app.mtndalepatches.extension.swiftkey.voice;

/**
 * The lifecycle of one listening session, as one small state machine. Plain Java, so every order of events can
 * be run on a desktop.
 *
 * Microphone: off, on (while the listening thread holds any native capture object: from before the speech
 * detector and recorder are made until both are released), off. Only the listening thread moves it, and only
 * that thread ever touches the recorder.
 *
 * Session: open, then ending (a last callback is chosen; no more words), then over (it was made). Cancel goes to
 * over with no callback. The last callback is only made while the microphone is off.
 */
final class Turn {
    interface Check { boolean allowed(); }

    private final Runnable onOver;
    private boolean micOn;
    private Runnable last;
    private boolean over;
    private volatile boolean stopped;

    Turn(Runnable onOver) { this.onOver = onOver; }

    /** True while the listening thread should go on reading. */
    synchronized boolean listening() { return !stopped && !over && last == null; }
    /** True while words may still be handed over. */
    synchronized boolean open() { return !over && last == null; }
    /** Stop asked for: the microphone closes, and what was said is still delivered. */
    void stop() { stopped = true; }

    /**
     * Listening thread, before the start call. Claims the microphone if the session still listens and the check
     * allows it; false means it must not be started. The start call itself is made without this lock.
     */
    synchronized boolean micOn(Check check) {
        if (!listening() || (check != null && !check.allowed())) return false;
        micOn = true;
        return true;
    }

    /** Listening thread, once the recorder is released (or when it gives up before using it). */
    synchronized void micOff() { micOn = false; settle(); }

    /** A callback along the way. Never after an end or a cancel. */
    synchronized void words(Runnable send) { if (!over && last == null) send.run(); }

    /** Chooses the last callback; the first choice wins. It is made as soon as the microphone is off. */
    synchronized void end(Runnable send) {
        if (over || last != null) return;
        last = send;
        settle();
    }

    /** No callback at all from here. */
    synchronized void cancel() {
        if (over) return;
        over = true;
        last = null;
        onOver.run();
    }

    private void settle() {
        Runnable send = last;
        if (send == null || over || micOn) return;
        over = true;
        last = null;
        onOver.run();
        send.run();
    }
}
