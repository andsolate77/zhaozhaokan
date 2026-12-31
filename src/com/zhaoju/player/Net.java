package com.zhaoju.player;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny background-executor + main-thread handoff helper. */
public class Net {
    public static final ExecutorService EXEC = Executors.newFixedThreadPool(5);
    public static final Handler UI = new Handler(Looper.getMainLooper());

    public static void bg(Runnable r) {
        EXEC.execute(r);
    }

    public static void ui(Runnable r) {
        UI.post(r);
    }
}
