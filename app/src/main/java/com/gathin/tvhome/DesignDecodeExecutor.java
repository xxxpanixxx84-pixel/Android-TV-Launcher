package com.gathin.tvhome;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One shared daemon thread that decodes the design wallpapers, so returning to Home never waits for them on the
 * UI thread. Shared and static: recreate() of Home makes new views but never a new thread.
 */
final class DesignDecodeExecutor {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "design-decode");
        thread.setDaemon(true);
        return thread;
    });

    private DesignDecodeExecutor() {
    }

    static void execute(Runnable task) {
        EXECUTOR.execute(task);
    }
}
