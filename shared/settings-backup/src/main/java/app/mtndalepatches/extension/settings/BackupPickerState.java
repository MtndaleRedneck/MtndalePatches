package app.mtndalepatches.extension.settings;

import java.util.concurrent.atomic.AtomicInteger;

/** Activity-owned UI-thread state. Retained with provider Work across a configuration change. */
final class BackupPickerState {
    static final int EXPORT = 4501;
    static final int IMPORT = 4502;
    private static final int LAST_REQUEST = 0x7FFF;
    private static final AtomicInteger NEXT_REQUEST = new AtomicInteger(IMPORT);
    private int operation;
    private int requestCode;
    private boolean recoverOnFocus;

    int operation() { return operation; }
    int requestCode() { return requestCode; }
    boolean pending() { return requestCode != 0; }

    int begin(int kind) {
        if (pending() || !supported(kind)) return 0;
        int code = NEXT_REQUEST.updateAndGet(current -> Math.min(current + 1, LAST_REQUEST + 1));
        if (code > LAST_REQUEST) return 0;
        operation = kind;
        requestCode = code;
        return code;
    }

    void restore(int kind, int code) {
        clear();
        if (!supported(kind) || code <= IMPORT || code > LAST_REQUEST) return;
        operation = kind;
        requestCode = code;
        recoverOnFocus = true;
        NEXT_REQUEST.accumulateAndGet(code, Math::max);
    }

    int accept(int code) {
        if (!pending() || requestCode != code) return 0;
        int kind = operation;
        clear();
        return kind;
    }

    boolean clearRecoveredOnFocus() {
        if (!recoverOnFocus) return false;
        clear();
        return true;
    }

    void clear() {
        operation = 0;
        requestCode = 0;
        recoverOnFocus = false;
    }

    private static boolean supported(int kind) { return kind == EXPORT || kind == IMPORT; }
}
