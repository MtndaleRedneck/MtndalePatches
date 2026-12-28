package app.mtndalepatches.extension.swiftkey.tidy;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** The few threads Tidy up's waiting work shares, so it never piles up. */
final class Work {
    private Work() {}

    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), work -> new Thread(work, "mtndale-tidy"));

    static {
        POOL.allowCoreThreadTimeOut(true);
    }

    /** For ending things: hanging up and signing out. One thread, and nothing is turned away. */
    private static final ThreadPoolExecutor ENDING = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(), work -> new Thread(work, "mtndale-tidy-end"));

    static {
        ENDING.allowCoreThreadTimeOut(true);
    }

    static void end(Runnable work) {
        ENDING.execute(work);
    }

    /** False when too much is already waiting. */
    static boolean run(Runnable work) {
        try {
            POOL.execute(work);
            return true;
        } catch (RejectedExecutionException full) {
            return false;
        }
    }
}
