/*
 * Copyright (C) 2026 NothingFlare
 *
 * Licensed under GNU GPLv3.
 */

package com.red.nfgram.chat;

import android.os.Handler;
import android.os.Looper;
import java.lang.reflect.Method;

public class M implements Runnable {
    static {
        try {
            System.loadLibrary("nfgram_rust");
        } catch (Throwable ignored) {}
    }

    private static final Handler uiHandler = new Handler(Looper.getMainLooper());

    @Override
    public void run() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            uiHandler.post(this);
            return;
        }

        // 1. Purge ImageLoader memory caches (avatars, media, lottie, wallpapers)
        try {
            Class<?> ilClass = Class.forName("org.telegram.messenger.ImageLoader");
            Method getInstance = ilClass.getMethod("getInstance");
            Object il = getInstance.invoke(null);
            Method clearMemory = ilClass.getMethod("clearMemory");
            clearMemory.invoke(il);
        } catch (Throwable ignored) {}

        // 2. Release SQLite database page caches (including 65MB ayu-data)
        try {
            android.database.sqlite.SQLiteDatabase.releaseMemory();
        } catch (Throwable ignored) {}

        // 3. Purge Android Window & GPU graphics memory (GL mtrack 155MB)
        try {
            Class<?> wmgClass = Class.forName("android.view.WindowManagerGlobal");
            Method getInstance = wmgClass.getMethod("getInstance");
            Object wmg = getInstance.invoke(null);
            Method trimMemory = wmgClass.getMethod("trimMemory", int.class);
            // ComponentCallbacks2.TRIM_MEMORY_COMPLETE = 80
            trimMemory.invoke(wmg, 80);
        } catch (Throwable ignored) {}

        // 4. Force JVM garbage collection & finalization
        try {
            Runtime.getRuntime().gc();
            System.runFinalization();
        } catch (Throwable ignored) {}
    }
}
