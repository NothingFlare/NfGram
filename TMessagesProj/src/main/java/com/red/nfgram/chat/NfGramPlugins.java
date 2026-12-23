/*
 * Copyright (C) 2026 NothingFlare
 *
 * Licensed under GNU GPLv3.
 */

package com.red.nfgram.chat;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class NfGramPlugins {
    private static final String DEFAULT_SDK_VERSION = "1.4.6.5";
    private static final int MAX_METADATA_BYTES = 2 * 1024 * 1024;
    private static final String[] REQUIRED_SDK_MODULES = new String[]{
        "_sdk_version",
        "base_plugin",
        "plugin_settings",
        "extera_utils/metadata_parser"
    };

    private static final String[] META_KEYS = new String[]{
        "id", "name", "description", "author", "version", "icon",
        "app_version", "sdk_version", "requirements", "min_version", "category"
    };
    private static volatile boolean sHookRuntimeLoaded = false;

    private static synchronized void ensureHookRuntimeLoaded() {
        if (sHookRuntimeLoaded) return;
        try {
            // Load standalone exteraHook (hook-core 1.0.0) + lsplant 6.4-extera.8 (arm64-v8a)
            System.loadLibrary("nfgram_hook");
            sHookRuntimeLoaded = true;
            logI("Loaded libnfgram_hook.so");
            try {
                Class<?> xb = Class.forName("de.robv.android.xposed.XposedBridge");
                Field fHb = findField(xb, "hookBridge");
                Object hb = fHb != null ? fHb.get(null) : null;
                if (hb != null) {
                    Field fInit = findField(hb.getClass(), "c");
                    if (fInit != null && fInit.getType() == Boolean.TYPE) {
                        fInit.setBoolean(hb, false);
                    }
                }
            } catch (Throwable t) {
                logE("NfGramPlugins: failed resetting hookBridge init flag", t);
            }
            try {
                Class<?> jb = Class.forName("dev.exterahook.runtime.bridge.JniBridgeBindings");
                Method init0 = jb.getDeclaredMethod("initialize0");
                init0.setAccessible(true);
                Object res = init0.invoke(null);
                logI("JniBridgeBindings.initialize0() -> " + res);
            } catch (Throwable t) {
                logE("NfGramPlugins: initialize0() failed via libnfgram_hook", t);
            }
        } catch (UnsatisfiedLinkError ule) {
            logI("libnfgram_hook.so unavailable (likely non-arm64): " + ule.getMessage());
        } catch (Throwable t) {
            logE("NfGramPlugins: failed loading libnfgram_hook.so", t);
        }
    }

    private static Field findField(Class<?> cls, String name) {
        Class<?> c = cls;
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
            c = c.getSuperclass();
        }
        return null;
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        Class<?> c = cls;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
            c = c.getSuperclass();
        }
        return null;
    }

    private static void logI(String msg) {
        try {
            android.util.Log.i("NfGramPlugins", msg);
        } catch (Throwable ignored) {}
    }

    private static void logE(String msg, Throwable t) {
        try {
            if (t != null) {
                android.util.Log.e("NfGramPlugins", msg, t);
            } else {
                android.util.Log.e("NfGramPlugins", msg);
            }
        } catch (Throwable ignored) {}
        try {
            Class<?> fl = Class.forName("org.telegram.messenger.FileLog");
            if (t != null) {
                fl.getMethod("e", String.class, Throwable.class).invoke(null, msg, t);
            } else {
                fl.getMethod("e", String.class).invoke(null, msg);
            }
        } catch (Throwable ignored) {}
    }

    private static Context getAppContext() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            Object ctx = al.getField("applicationContext").get(null);
            if (ctx instanceof Context) return (Context) ctx;
        } catch (Throwable ignored) {}
        return null;
    }

    private static File getFilesDirFixed() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            Object f = al.getMethod("getFilesDirFixed").invoke(null);
            if (f instanceof File) return (File) f;
        } catch (Throwable ignored) {}
        Context ctx = getAppContext();
        return ctx != null ? ctx.getFilesDir() : null;
    }

    private static String readAssetText(Context ctx, String assetPath) {
        InputStream is = null;
        try {
            is = ctx.getAssets().open(assetPath);
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString().trim();
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (is != null) {
                try { is.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static String readFileText(File f, int maxBytes) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = fis.read(buf)) > 0) {
                int remain = maxBytes - total;
                if (remain <= 0) break;
                int write = Math.min(n, remain);
                bos.write(buf, 0, write);
                total += write;
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean writeFileText(File f, String text) {
        FileOutputStream fos = null;
        try {
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            fos = new FileOutputStream(f, false);
            fos.write(text.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = 0;
            int vb = 0;
            if (i < pa.length) {
                try { va = Integer.parseInt(pa[i].replaceAll("[^0-9]", "")); } catch (Throwable ignored) {}
            }
            if (i < pb.length) {
                try { vb = Integer.parseInt(pb[i].replaceAll("[^0-9]", "")); } catch (Throwable ignored) {}
            }
            if (va != vb) return va < vb ? -1 : 1;
        }
        return 0;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (int i = 0; i < kids.length; i++) {
                    deleteRecursive(kids[i]);
                }
            }
        }
        try { f.delete(); } catch (Throwable ignored) {}
    }

    private static boolean hasRequiredSdkFiles(File sdkDir) {
        if (sdkDir == null || !sdkDir.isDirectory()) return false;
        // Require patched base_plugin.py (replaces unpatched 1.4.6.5 base_plugin.pyc that accesses 13.2.2 ON_LONG_CLICK)
        if (new File(sdkDir, "base_plugin.pyc").exists()) {
            return false;
        }
        for (int i = 0; i < REQUIRED_SDK_MODULES.length; i++) {
            String mod = REQUIRED_SDK_MODULES[i];
            File py = new File(sdkDir, mod + ".py");
            File pyc = new File(sdkDir, mod + ".pyc");
            File so = new File(sdkDir, mod + ".so");
            boolean ok = (py.isFile() && py.length() > 0L)
                || (pyc.isFile() && pyc.length() > 0L)
                || (so.isFile() && so.length() > 0L);
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static InputStream openSdkZipAsset(Context ctx) {
        String[] abis = Build.SUPPORTED_ABIS;
        if (abis != null) {
            for (int i = 0; i < abis.length; i++) {
                String candidate = "plugins_pysdk/sdk-" + abis[i] + ".zip";
                try {
                    return ctx.getAssets().open(candidate);
                } catch (Throwable ignored) {}
            }
        }
        String[] fallbacks = new String[]{"arm64-v8a", "armeabi-v7a"};
        for (int i = 0; i < fallbacks.length; i++) {
            try {
                return ctx.getAssets().open("plugins_pysdk/sdk-" + fallbacks[i] + ".zip");
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean extractSdkFromApk(Context ctx, File sdkDir, String expectedVersion) {
        File parent = sdkDir.getParentFile();
        if (parent == null) return false;
        if (!parent.exists()) parent.mkdirs();

        File tmpDir = new File(parent, "plugins-sdk.nf.tmp");
        deleteRecursive(tmpDir);
        if (!tmpDir.mkdirs()) return false;

        InputStream raw = openSdkZipAsset(ctx);
        if (raw == null) {
            logE("NfGramPlugins: no plugins_pysdk zip asset found", null);
            deleteRecursive(tmpDir);
            return false;
        }

        ZipInputStream zis = null;
        try {
            String tmpCanonical = tmpDir.getCanonicalPath() + File.separator;
            zis = new ZipInputStream(raw);
            byte[] buf = new byte[16384];
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (TextUtils.isEmpty(name)) continue;
                File outFile = new File(tmpDir, name);
                String outCanonical = outFile.getCanonicalPath();
                if (!outCanonical.startsWith(tmpCanonical) && !outCanonical.equals(tmpDir.getCanonicalPath())) {
                    continue;
                }
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    File ep = outFile.getParentFile();
                    if (ep != null && !ep.exists()) ep.mkdirs();
                    FileOutputStream fos = new FileOutputStream(outFile, false);
                    try {
                        int n;
                        while ((n = zis.read(buf)) > 0) {
                            fos.write(buf, 0, n);
                        }
                        fos.flush();
                    } finally {
                        try { fos.close(); } catch (Throwable ignored) {}
                    }
                }
                zis.closeEntry();
            }

            if (!hasRequiredSdkFiles(tmpDir)) {
                logE("NfGramPlugins: extracted SDK missing required modules", null);
                deleteRecursive(tmpDir);
                return false;
            }
            File vFile = new File(tmpDir, "v.txt");
            if (!vFile.exists()) {
                writeFileText(vFile, expectedVersion + "|0");
            }

            deleteRecursive(sdkDir);
            if (!tmpDir.renameTo(sdkDir)) {
                copyDirectory(tmpDir, sdkDir);
                deleteRecursive(tmpDir);
            }
            return hasRequiredSdkFiles(sdkDir);
        } catch (Throwable t) {
            logE("NfGramPlugins: failed to extract SDK zip", t);
            deleteRecursive(tmpDir);
            return false;
        } finally {
            if (zis != null) {
                try { zis.close(); } catch (Throwable ignored) {}
            } else {
                try { raw.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void copyDirectory(File src, File dst) throws java.io.IOException {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) {
                throw new java.io.IOException("Cannot create dir " + dst);
            }
            File[] children = src.listFiles();
            if (children != null) {
                for (int i = 0; i < children.length; i++) {
                    copyDirectory(children[i], new File(dst, children[i].getName()));
                }
            }
        } else {
            FileInputStream in = new FileInputStream(src);
            FileOutputStream out = new FileOutputStream(dst, false);
            try {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
            } finally {
                try { in.close(); } catch (Throwable ignored) {}
                try { out.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static synchronized File ensureSdkExtracted(Object engine, Context ctx) {
        Class<?> engCls = engine.getClass();
        File sdkDir = null;
        try {
            Field fSdkDir = findField(engCls, "SDK_DIR");
            if (fSdkDir != null) {
                Object val = fSdkDir.get(null);
                if (val instanceof File) sdkDir = (File) val;
            }
            if (sdkDir == null) {
                File filesDir = getFilesDirFixed();
                if (filesDir == null) return null;
                sdkDir = new File(filesDir, "chaquopy/plugins-sdk");
                if (fSdkDir != null) fSdkDir.set(null, sdkDir);
            }
        } catch (Throwable t) {
            logE("NfGramPlugins: failed resolving SDK_DIR", t);
            return null;
        }

        // Remove stale .restoreSdk flag left by failed upstream _sdk_version.__start__
        try {
            File restoreMarker = new File(sdkDir.getParentFile(), ".restoreSdk");
            if (restoreMarker.exists()) {
                restoreMarker.delete();
            }
        } catch (Throwable ignored) {}

        String assetVer = readAssetText(ctx, "plugins_pysdk/v.txt");
        if (TextUtils.isEmpty(assetVer)) {
            assetVer = DEFAULT_SDK_VERSION;
        }
        int pipe = assetVer.indexOf('|');
        if (pipe > 0) {
            assetVer = assetVer.substring(0, pipe).trim();
        }

        boolean needExtract = !hasRequiredSdkFiles(sdkDir);
        if (!needExtract) {
            File localVerFile = new File(sdkDir, "v.txt");
            if (!localVerFile.exists()) {
                needExtract = true;
            } else {
                String localVer = readFileText(localVerFile, 128);
                if (TextUtils.isEmpty(localVer)) {
                    needExtract = true;
                } else {
                    localVer = localVer.trim();
                    int lp = localVer.indexOf('|');
                    if (lp > 0) localVer = localVer.substring(0, lp).trim();
                    if (compareVersions(assetVer, localVer) > 0) {
                        needExtract = true;
                    }
                }
            }
        }

        if (needExtract) {
            if (!extractSdkFromApk(ctx, sdkDir, assetVer)) {
                return null;
            }
        }

        // Ensure SDK_VERSION is never null/empty during plugin validation
        try {
            Field fVer = findField(engCls, "SDK_VERSION");
            if (fVer != null) {
                Object curVer = fVer.get(null);
                if (!(curVer instanceof String) || TextUtils.isEmpty((String) curVer)) {
                    fVer.set(null, assetVer);
                }
            }
        } catch (Throwable ignored) {}

        return sdkDir;
    }

    private static String getBuildVersionString() {
        try {
            Class<?> bv = Class.forName("org.telegram.messenger.BuildVars");
            Object v = bv.getField("BUILD_VERSION_STRING").get(null);
            return v != null ? v.toString() : "null";
        } catch (Throwable t) {
            return "err:" + t.getMessage();
        }
    }

    private static String getSafeModeString() {
        try {
            Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
            Object v = ec.getMethod("getPluginsSafeMode").invoke(null);
            return String.valueOf(v);
        } catch (Throwable t) {
            return "err:" + t.getMessage();
        }
    }

    private static Object getPythonInstance(Object engine) {
        try {
            Method m = findMethod(engine.getClass(), "getPython");
            if (m != null) {
                Object py = m.invoke(engine);
                if (py != null) return py;
            }
        } catch (Throwable t) {
            logE("NfGramPlugins: getPython failed", t);
        }
        // Diagnose why initPython() left Python null (FileLog.e is muted in release)
        try {
            Class<?> pyCls = Class.forName("com.chaquo.python.Python");
            Object started = pyCls.getMethod("isStarted").invoke(null);
            logI("getPython returned null; Python.isStarted=" + started);
            if (!Boolean.TRUE.equals(started)) {
                Context ctx = getAppContext();
                Class<?> apCls = Class.forName("com.chaquo.python.android.AndroidPlatform");
                Object platform = apCls.getConstructor(Context.class).newInstance(ctx);
                Class<?> platBase = Class.forName("com.chaquo.python.Python$Platform");
                pyCls.getMethod("start", platBase).invoke(null, platform);
            }
            Object py = pyCls.getMethod("getInstance").invoke(null);
            Field fPy = findField(engine.getClass(), "python");
            if (fPy != null && py != null) fPy.set(engine, py);
            logI("Python manual start/getInstance -> " + (py != null));
            return py;
        } catch (Throwable t) {
            logE("NfGramPlugins: diagnostic Python.start failed", t);
        }
        return null;
    }

    private static void ensureSysPath(Object py, String dirPath, boolean insertFirst) {
        if (py == null || TextUtils.isEmpty(dirPath)) return;
        try {
            Method getModule = py.getClass().getMethod("getModule", String.class);
            Object sysMod = getModule.invoke(py, "sys");
            if (sysMod == null) return;
            Method pyGet = sysMod.getClass().getMethod("get", Object.class);
            Object pathObj = pyGet.invoke(sysMod, "path");
            if (pathObj == null) return;
            Method callAttr = pathObj.getClass().getMethod("callAttr", String.class, Object[].class);
            Object containsObj = callAttr.invoke(pathObj, "__contains__", new Object[]{dirPath});
            boolean present = false;
            if (containsObj != null) {
                Object b = containsObj.getClass().getMethod("toBoolean").invoke(containsObj);
                present = Boolean.TRUE.equals(b);
            }
            if (!present) {
                if (insertFirst) {
                    callAttr.invoke(pathObj, "insert", new Object[]{Integer.valueOf(0), dirPath});
                } else {
                    callAttr.invoke(pathObj, "append", new Object[]{dirPath});
                }
            }
        } catch (Throwable t) {
            logE("NfGramPlugins: ensureSysPath failed for " + dirPath, t);
        }
    }

    private static void ensurePluginsDirOnSysPath(Object engine, Object py) {
        try {
            Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
            Object safe = ec.getMethod("getPluginsSafeMode").invoke(null);
            if (Boolean.TRUE.equals(safe)) return;
        } catch (Throwable ignored) {}
        try {
            Method getCtrl = findMethod(engine.getClass(), "getPluginsController");
            if (getCtrl == null) return;
            Object ctrl = getCtrl.invoke(engine);
            if (ctrl == null) return;
            Object pDir = ctrl.getClass().getMethod("getPluginsDir").invoke(ctrl);
            if (pDir instanceof File) {
                File f = (File) pDir;
                if (!f.exists()) f.mkdirs();
                ensureSysPath(py, f.getAbsolutePath(), false);
            }
        } catch (Throwable ignored) {}
    }

    private static void invalidateImportCaches(Object py) {
        try {
            Object imp = py.getClass().getMethod("getModule", String.class).invoke(py, "importlib");
            if (imp != null) {
                imp.getClass().getMethod("callAttr", String.class, Object[].class)
                    .invoke(imp, "invalidate_caches", new Object[0]);
            }
        } catch (Throwable ignored) {}
    }

    private static void setSdkInitialized(Class<?> engCls, boolean value) {
        try {
            Field f = findField(engCls, "sdkInitialized");
            if (f != null) {
                f.setBoolean(null, value);
            }
        } catch (Throwable ignored) {}
    }

    public static synchronized Boolean initSdk(Object engine) {
        logI("initSdk called engine=" + engine + " buildVer=" + getBuildVersionString() + " safeMode=" + getSafeModeString());
        if (engine == null) return Boolean.FALSE;
        Class<?> engCls = engine.getClass();
        setSdkInitialized(engCls, false);
        try {
            Context ctx = getAppContext();
            if (ctx == null) {
                logE("NfGramPlugins: applicationContext is null", null);
                return Boolean.FALSE;
            }
            logI("initSdk pkg=" + ctx.getPackageName() + " filesDir=" + getFilesDirFixed());
            Object py = getPythonInstance(engine);
            if (py == null) {
                logE("NfGramPlugins: Python interpreter is null", null);
                return Boolean.FALSE;
            }
            File sdkDir = ensureSdkExtracted(engine, ctx);
            if (sdkDir == null) {
                logE("NfGramPlugins: SDK directory could not be prepared", null);
                return Boolean.FALSE;
            }
            logI("initSdk sdkDir=" + sdkDir.getAbsolutePath() + " hasReq=" + hasRequiredSdkFiles(sdkDir));
            ensureHookRuntimeLoaded();
            ensureSysPath(py, sdkDir.getAbsolutePath(), true);
            ensurePluginsDirOnSysPath(engine, py);
            invalidateImportCaches(py);

            Method getModule = py.getClass().getMethod("getModule", String.class);
            try {
                Object sdkMod = getModule.invoke(py, "_sdk_version");
                logI("initSdk _sdk_version imported=" + (sdkMod != null));
                if (sdkMod != null) {
                    Method callAttr = sdkMod.getClass().getMethod("callAttr", String.class, Object[].class);
                    Method pyGet = sdkMod.getClass().getMethod("get", Object.class);
                    try {
                        Object startRes = callAttr.invoke(sdkMod, "__start__", new Object[0]);
                        logI("initSdk _sdk_version.__start__ returned=" + startRes);
                    } catch (Throwable startErr) {
                        logE("NfGramPlugins: _sdk_version.__start__ threw (continuing): " + startErr.getMessage(), startErr);
                    }
                    try {
                        Object verObj = pyGet.invoke(sdkMod, "__version__");
                        if (verObj != null) {
                            Object verJava = verObj.getClass().getMethod("toJava", Class.class).invoke(verObj, String.class);
                            if (verJava instanceof String && !TextUtils.isEmpty((String) verJava)) {
                                Field fVer = findField(engCls, "SDK_VERSION");
                                if (fVer != null) fVer.set(null, verJava);
                            }
                        }
                    } catch (Throwable ignored) {}
                    try {
                        Object betaObj = pyGet.invoke(sdkMod, "__beta__");
                        if (betaObj != null) {
                            Object betaJava = betaObj.getClass().getMethod("toJava", Class.class).invoke(betaObj, Boolean.TYPE);
                            if (betaJava instanceof Boolean) {
                                Field fBeta = findField(engCls, "SDK_BETA");
                                if (fBeta != null) fBeta.setBoolean(null, ((Boolean) betaJava).booleanValue());
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable impErr) {
                logE("NfGramPlugins: _sdk_version import threw (continuing): " + impErr.getMessage(), impErr);
            }

            try {
                Object baseMod = getModule.invoke(py, "base_plugin");
                if (baseMod != null) {
                    Object bpClass = baseMod.getClass().getMethod("get", Object.class).invoke(baseMod, "BasePlugin");
                    if (bpClass != null) {
                        Field fBp = findField(engCls, "basePluginClass");
                        if (fBp != null) fBp.set(engine, bpClass);
                        setSdkInitialized(engCls, true);
                        logI("initSdk SUCCESS basePluginClass=" + bpClass);
                        return Boolean.TRUE;
                    }
                }
                logE("NfGramPlugins: base_plugin.BasePlugin is null", null);
            } catch (Throwable bpErr) {
                logE("NfGramPlugins: failed importing base_plugin: " + bpErr.getMessage(), bpErr);
            }
            return Boolean.FALSE;
        } catch (Throwable t) {
            logE("NfGramPlugins: initSdk unexpected failure", t);
            return Boolean.FALSE;
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, String> parsePluginMetadata(Object engine, Object pathObj) {
        HashMap<String, String> result = new HashMap<String, String>();
        if (!(pathObj instanceof String)) return result;
        String path = (String) pathObj;
        File f = new File(path);
        if (!f.exists() || !f.isFile()) return result;

        try {
            Context ctx = getAppContext();
            Object py = engine != null ? getPythonInstance(engine) : null;
            if (py != null && ctx != null) {
                File sdkDir = ensureSdkExtracted(engine, ctx);
                if (sdkDir != null) {
                    ensureSysPath(py, sdkDir.getAbsolutePath(), true);
                }
                ensurePluginsDirOnSysPath(engine, py);
                try {
                    Object mod = py.getClass().getMethod("getModule", String.class).invoke(py, "extera_utils.metadata_parser");
                    if (mod != null) {
                        Object pyRes = mod.getClass().getMethod("callAttr", String.class, Object[].class)
                            .invoke(mod, "get_metadata", new Object[]{path});
                        if (pyRes != null) {
                            Object rawMap = pyRes.getClass().getMethod("asMap").invoke(pyRes);
                            if (rawMap instanceof Map) {
                                Set<?> entries = ((Map<?, ?>) rawMap).entrySet();
                                for (Object obj : entries) {
                                    if (obj instanceof Map.Entry) {
                                        Map.Entry<?, ?> e = (Map.Entry<?, ?>) obj;
                                        if (e.getKey() != null && e.getValue() != null) {
                                            result.put(e.getKey().toString(), e.getValue().toString());
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable pyErr) {
                    logE("NfGramPlugins: metadata_parser failed for " + path + ": " + pyErr.getMessage(), pyErr);
                }
            }
        } catch (Throwable t) {
            logE("NfGramPlugins: parsePluginMetadata python prep failed for " + path, t);
        }

        if (TextUtils.isEmpty(result.get("id")) || TextUtils.isEmpty(result.get("name"))) {
            try {
                parseMetadataFallback(f, result);
            } catch (Throwable fbErr) {
                logE("NfGramPlugins: fallback metadata parse failed for " + path, fbErr);
            }
        }
        return result;
    }

    private static boolean isMetaKey(String key) {
        for (int i = 0; i < META_KEYS.length; i++) {
            if (META_KEYS[i].equals(key)) return true;
        }
        return false;
    }

    private static void parseMetadataFallback(File f, Map<String, String> out) {
        String src = readFileText(f, MAX_METADATA_BYTES);
        if (src == null) return;
        if (src.startsWith("\uFEFF")) {
            src = src.substring(1);
        }
        int len = src.length();
        int i = 0;
        while (i < len) {
            int lineStart = i;
            // Must start at column 0 (top-level assignment)
            if (src.startsWith("__", i)) {
                int k = i + 2;
                while (k < len) {
                    char ch = src.charAt(k);
                    if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_') {
                        k++;
                    } else {
                        break;
                    }
                }
                String full = src.substring(i, k);
                if (full.length() > 4 && full.startsWith("__") && full.endsWith("__")) {
                    String key = full.substring(2, full.length() - 2);
                    int p = skipInlineSpaces(src, k, len);
                    // Skip optional type annotation: `: str`
                    if (p < len && src.charAt(p) == ':') {
                        p++;
                        while (p < len && src.charAt(p) != '=' && src.charAt(p) != '\n') p++;
                    }
                    if (p < len && src.charAt(p) == '=' && (p + 1 >= len || src.charAt(p + 1) != '=')) {
                        p = skipInlineSpaces(src, p + 1, len);
                        if (isMetaKey(key) && TextUtils.isEmpty(out.get(key))) {
                            int[] endPos = new int[]{p};
                            String val = parsePyLiteral(src, p, len, endPos);
                            if (val != null) {
                                out.put(key, val);
                                i = endPos[0];
                            }
                        }
                    }
                }
            }
            int nl = src.indexOf('\n', lineStart);
            if (nl < 0) break;
            if (nl >= i) {
                i = nl + 1;
            } else {
                // Multi-line literal advanced past lineStart; move to next line after i
                int nl2 = src.indexOf('\n', i);
                if (nl2 < 0) break;
                i = nl2 + 1;
            }
        }
    }

    private static int skipInlineSpaces(String s, int p, int len) {
        while (p < len) {
            char c = s.charAt(p);
            if (c == ' ' || c == '\t' || c == '\r') p++;
            else break;
        }
        return p;
    }

    private static int skipSpacesAndComments(String s, int p, int len) {
        while (p < len) {
            char c = s.charAt(p);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                p++;
            } else if (c == '#') {
                int nl = s.indexOf('\n', p);
                if (nl < 0) return len;
                p = nl + 1;
            } else {
                break;
            }
        }
        return p;
    }

    private static String parsePyLiteral(String s, int p, int len, int[] endPos) {
        p = skipSpacesAndComments(s, p, len);
        if (p >= len) return null;
        char c = s.charAt(p);
        if (c == '[' || c == '(') {
            char close = c == '[' ? ']' : ')';
            p++;
            ArrayList<String> items = new ArrayList<String>();
            while (p < len) {
                p = skipSpacesAndComments(s, p, len);
                if (p >= len) break;
                if (s.charAt(p) == close) {
                    endPos[0] = p + 1;
                    break;
                }
                int[] itemEnd = new int[]{p};
                String item = parsePyString(s, p, len, itemEnd);
                if (item == null) {
                    return null;
                }
                if (!TextUtils.isEmpty(item.trim())) {
                    items.add(item.trim());
                }
                p = skipSpacesAndComments(s, itemEnd[0], len);
                if (p < len && s.charAt(p) == ',') {
                    p++;
                } else if (p < len && s.charAt(p) == close) {
                    endPos[0] = p + 1;
                    break;
                } else {
                    break;
                }
            }
            if (items.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (int idx = 0; idx < items.size(); idx++) {
                if (idx > 0) sb.append(',');
                sb.append(items.get(idx));
            }
            return sb.toString();
        }
        return parsePyString(s, p, len, endPos);
    }

    private static String parsePyString(String s, int p, int len, int[] endPos) {
        boolean raw = false;
        while (p < len) {
            char c = s.charAt(p);
            if (c == 'r' || c == 'R') {
                raw = true;
                p++;
            } else if (c == 'u' || c == 'U' || c == 'f' || c == 'F') {
                p++;
            } else {
                break;
            }
        }
        if (p >= len) return null;
        char q = s.charAt(p);
        if (q != '\'' && q != '"') return null;

        boolean triple = (p + 2 < len && s.charAt(p + 1) == q && s.charAt(p + 2) == q);
        int i = triple ? p + 3 : p + 1;
        StringBuilder sb = new StringBuilder();
        while (i < len) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < len) {
                char next = s.charAt(i + 1);
                if (raw) {
                    sb.append(ch).append(next);
                    i += 2;
                    continue;
                }
                if (next == 'n') sb.append('\n');
                else if (next == 'r') sb.append('\r');
                else if (next == 't') sb.append('\t');
                else if (next == '\\') sb.append('\\');
                else if (next == '\'') sb.append('\'');
                else if (next == '"') sb.append('"');
                else if (next == '\n') { /* line continuation */ }
                else sb.append(next);
                i += 2;
                continue;
            }
            if (triple) {
                if (ch == q && i + 2 < len && s.charAt(i + 1) == q && s.charAt(i + 2) == q) {
                    endPos[0] = i + 3;
                    return sb.toString();
                }
            } else {
                if (ch == q) {
                    endPos[0] = i + 1;
                    return sb.toString();
                }
                if (ch == '\n') return null;
            }
            sb.append(ch);
            i++;
        }
        return null;
    }

    /**
     * exteraGram 13.2.2 parity: treat incomplete analysis (STATE_FAILED=2 or STATE_UNAVAILABLE=3)
     * as severity 3 so InstallPluginBottomSheet asks for explicit risk confirmation.
     */
    public static int getAnalysisMaxSeverity(Object section) {
        if (section == null) {
            return -1;
        }
        try {
            Class<?> cls = section.getClass();
            Field stateF = cls.getDeclaredField("state");
            stateF.setAccessible(true);
            int state = stateF.getInt(section);
            if (state == 1) {
                Field repF = cls.getDeclaredField("report");
                repF.setAccessible(true);
                Object report = repF.get(section);
                if (report != null) {
                    Method m = report.getClass().getDeclaredMethod("getMaxSeverity");
                    m.setAccessible(true);
                    Object v = m.invoke(report);
                    return v instanceof Integer ? ((Integer) v).intValue() : -1;
                }
                return -1;
            }
            if (state == 2 || state == 3) {
                return 3;
            }
            return -1;
        } catch (Throwable t) {
            logE("NfGramPlugins: getAnalysisMaxSeverity failed", t);
            return -1;
        }
    }
}
