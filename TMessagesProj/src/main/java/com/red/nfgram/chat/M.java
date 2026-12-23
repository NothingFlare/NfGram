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
    private static long lastCacheCleanTime = 0L;
    private final boolean isCacheTask;

    public M() {
        this.isCacheTask = false;
    }

    private M(boolean isCacheTask) {
        this.isCacheTask = isCacheTask;
    }

    private static native void nativeTrimProcessMemory();
    private static native long nativeCleanCacheDir(String path, long maxAgeSecs);

    @Override
    public void run() {
        if (isCacheTask) {
            try {
                Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
                Object ctx = al.getField("applicationContext").get(null);
                if (ctx != null) {
                    Method getCacheDir = ctx.getClass().getMethod("getCacheDir");
                    Object cacheDir = getCacheDir.invoke(ctx);
                    if (cacheDir != null) {
                        String path = (String) cacheDir.getClass().getMethod("getAbsolutePath").invoke(cacheDir);
                        if (path != null) {
                            nativeCleanCacheDir(path, 7L * 24L * 3600L);
                        }
                    }
                }
                nativeTrimProcessMemory();
            } catch (Throwable ignored) {}
            return;
        }

        if (Looper.myLooper() != Looper.getMainLooper()) {
            uiHandler.post(this);
            return;
        }

        // Ensure inlineTimeZones defaults to enabled once & warms InlineZonePlaces
        NfGramProfileEnhance.ensureTimeZonesDefault();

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

        // 4. Force JVM garbage collection & finalization, then purge native heap via Rust mallopt(M_PURGE)
        try {
            Runtime.getRuntime().gc();
            System.runFinalization();
            nativeTrimProcessMemory();
        } catch (Throwable ignored) {}

        // 5. Periodically trim stale temp cache files (> 7 days) in Rust without Java File/String allocations
        long now = System.currentTimeMillis();
        if (now - lastCacheCleanTime > 6L * 3600L * 1000L) {
            lastCacheCleanTime = now;
            new Thread(new M(true), "NfGramCacheTrim").start();
        }
    }
}
