/*
 * Copyright (C) 2026 NothingFlare
 *
 * Licensed under GNU GPLv3.
 */

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Random;

public class NfGramNewYear {
    private static final String PREFS_NAME = "nfgram_newyear";
    private static final String KEY_SNOW = "snow_enabled";
    private static final String KEY_HAT = "santa_hat_enabled";
    private static final String KEY_CUSTOM_TITLE_ON = "custom_title_enabled";
    private static final String KEY_CUSTOM_TITLE = "custom_title_text";
    private static final String HAT_OVERLAY_TAG = "nfgram_santa_hat_overlay";
    private static final String HAT_ASSET_NAME = "nfgram_santa_hat.png";

    private static final int ID_HEADER = 1;
    private static final int ID_GENERAL = 2;
    private static final int ID_APPEARANCE = 3;
    private static final int ID_CHATS = 4;
    private static final int ID_PLUGINS = 5;
    private static final int ID_OTHER = 6;
    private static final int ID_CHANNEL = 7;
    private static final int ID_EXTERA_PREFS = 8;
    private static final int ID_FORUM = 9;
    private static final int ID_AYU_PREFS = 10;
    private static final int ID_NFGRAM_PREFS = 11;
    private static final int ID_NFGRAM_GENERAL = 12;
    private static final int ID_NFGRAM_APPEARANCE = 13;
    private static final int ID_SNOW = 20;
    private static final int ID_SANTA_HAT = 21;
    private static final int ID_PROFILE_TAB = 22;
    private static final int ID_PILLSTACK = 23;
    private static final int ID_DATA_EXPORT = 24;
    private static final int ID_MUSIC_PLAYER = 25;
    private static final int ID_LYRICS_SOURCES = 26;

    private static final Handler uiHandler = new Handler(Looper.getMainLooper());
    private static final Runnable syncRunnable = new SyncTask();
    private static boolean runtimeTuned = false;
    private static final java.util.WeakHashMap<View, Boolean> tunedViews = new java.util.WeakHashMap<View, Boolean>();

    private static Bitmap hatBitmap = null;
    private static boolean hatLoadAttempted = false;
    private static HatPreDrawListener hatPreDrawListener = null;
    private static WeakReference<View> hatObservedDecor = null;
    private static WeakReference<Object> hatDialogsRef = null;
    private static WeakReference<SantaHatOverlayView> hatViewRef = null;
    private static Field mainTabsDialogsCache = null;
    private static Method mainTabsVisibleFragCache = null;
    private static boolean mainTabsCacheLookedUp = false;
    private static Field dialogsFolderIdCache = null;
    private static boolean dialogsFolderIdLookedUp = false;
    private static Field fragViewCache = null;
    private static Method getFragViewMethodCache = null;
    private static boolean fragViewLookedUp = false;
    private static Field dialogsActionBarCache = null;
    private static boolean dialogsActionBarLookedUp = false;

    private static SharedPreferences getPrefs() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            Context ctx = (Context) al.getField("applicationContext").get(null);
            if (ctx != null) {
                return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean isSnowEnabled() {
        SharedPreferences p = getPrefs();
        return p != null && p.getBoolean(KEY_SNOW, false);
    }

    public static void setSnowEnabled(boolean enabled) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putBoolean(KEY_SNOW, enabled).apply();
        }
        scheduleSyncOverlays();
    }

    public static boolean isSantaHatEnabled() {
        SharedPreferences p = getPrefs();
        return p != null && p.getBoolean(KEY_HAT, false);
    }

    public static void setSantaHatEnabled(boolean enabled) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putBoolean(KEY_HAT, enabled).apply();
        }
        scheduleSyncOverlays();
    }

    public static boolean isCustomTitleEnabled() {
        SharedPreferences p = getPrefs();
        return p != null && p.getBoolean(KEY_CUSTOM_TITLE_ON, false) && !TextUtils.isEmpty(getCustomTitle());
    }

    public static String getCustomTitle() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getString(KEY_CUSTOM_TITLE, "") : "";
    }

    public static void setCustomTitle(String text) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            String trimmed = text != null ? text.trim() : "";
            boolean enable = !TextUtils.isEmpty(trimmed);
            p.edit()
                .putBoolean(KEY_CUSTOM_TITLE_ON, enable)
                .putString(KEY_CUSTOM_TITLE, trimmed)
                .apply();
        }
        scheduleSyncOverlays();
    }

    public static void clearCustomTitle() {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putBoolean(KEY_CUSTOM_TITLE_ON, false).apply();
        }
    }

    public static void scheduleSyncOverlays() {
        uiHandler.removeCallbacks(syncRunnable);
        uiHandler.post(syncRunnable);
    }

    // Called from AppIconsActivity.createView hook via UpdaterUtils.showInstallDialog
    public static void ci() {
        NfGramCustomIcon.scheduleAttach();
    }

    // Called from LocaleUtils.getActionBarTitle(int)
    public static String resolveActionBarTitle() {
        scheduleSyncOverlays();
        NfGramVideoQuality.scheduleAttach();
        if (isCustomTitleEnabled()) {
            return getCustomTitle();
        }
        try {
            Class<?> exteraConfig = Class.forName("com.exteragram.messenger.ExteraConfig");
            int mode = ((Integer) exteraConfig.getMethod("getTitleText").invoke(null)).intValue();
            if (mode == 0) {
                return getLocaleString("AppName", "NfGram");
            }
            if (mode == 3) {
                return getLocaleString("FilterChats", "Chats");
            }
            Class<?> ucClass = Class.forName("org.telegram.messenger.UserConfig");
            int acc = ucClass.getField("selectedAccount").getInt(null);
            Object uc = ucClass.getMethod("getInstance", int.class).invoke(null, acc);
            Object user = uc.getClass().getMethod("getCurrentUser").invoke(uc);
            if (user != null) {
                if (mode == 1) {
                    Class<?> uo = Class.forName("org.telegram.messenger.UserObject");
                    String uname = (String) uo.getMethod("getPublicUsername", user.getClass()).invoke(null, user);
                    if (!TextUtils.isEmpty(uname)) {
                        return "@" + uname;
                    }
                }
                Class<?> uo = Class.forName("org.telegram.messenger.UserObject");
                String firstName = (String) uo.getMethod("getFirstName", user.getClass()).invoke(null, user);
                if (!TextUtils.isEmpty(firstName)) {
                    return firstName;
                }
            }
        } catch (Throwable ignored) {}
        return "NfGram";
    }

    private static String getLocaleString(String key, String fallback) {
        try {
            Class<?> lc = Class.forName("org.telegram.messenger.LocaleController");
            Class<?> rStr = Class.forName("org.telegram.messenger.R$string");
            int resId = rStr.getField(key).getInt(null);
            String s = (String) lc.getMethod("getString", int.class).invoke(null, resId);
            if (!TextUtils.isEmpty(s)) {
                return s;
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static int getDrawableId(String name) {
        try {
            Class<?> rDrw = Class.forName("org.telegram.messenger.R$drawable");
            return rDrw.getField(name).getInt(null);
        } catch (Throwable ignored) {}
        return 0;
    }

    private static Activity getLaunchActivity() {
        try {
            Class<?> la = Class.forName("org.telegram.ui.LaunchActivity");
            Object inst = la.getField("instance").get(null);
            if (inst instanceof Activity && !((Activity) inst).isFinishing()) {
                return (Activity) inst;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object getActionBarLayoutObj(Activity la) {
        if (la == null) return null;
        try {
            Field f = findField(la.getClass(), "actionBarLayout");
            if (f != null) {
                return f.get(la);
            }
        } catch (Throwable ignored) {}
        try {
            return la.getClass().getMethod("getActionBarLayout").invoke(la);
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object getTopFragment(Activity la) {
        try {
            Object layout = getActionBarLayoutObj(la);
            if (layout != null) {
                return layout.getClass().getMethod("getLastFragment").invoke(layout);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static void syncOverlaysNow() {
        Activity la = getLaunchActivity();
        if (la == null || la.getWindow() == null) return;
        lockHighRefreshRate(la);
        tuneRuntimeSmoothnessOnce(la);
        tuneFragmentLists(la);
        View decor = la.getWindow().getDecorView();
        if (decor instanceof ViewGroup) {
            ViewGroup root = (ViewGroup) decor;
            View snow = root.findViewWithTag("nfgram_snow_overlay");
            if (isSnowEnabled()) {
                if (snow == null) {
                    snow = new SnowOverlayView(la);
                    snow.setTag("nfgram_snow_overlay");
                    root.addView(snow, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                }
                snow.setVisibility(View.VISIBLE);
                snow.bringToFront();
                snow.invalidate();
            } else if (snow != null) {
                snow.setVisibility(View.GONE);
            }
            syncSantaHat(la, root);
        }
    }

    private static void detachHatPreDraw() {
        if (hatPreDrawListener != null && hatObservedDecor != null) {
            View oldDecor = hatObservedDecor.get();
            if (oldDecor != null) {
                ViewTreeObserver vto = oldDecor.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(hatPreDrawListener);
                }
            }
        }
        hatPreDrawListener = null;
        hatObservedDecor = null;
    }

    private static Bitmap getHatBitmap(Context context) {
        if (!hatLoadAttempted && context != null) {
            hatLoadAttempted = true;
            InputStream is = null;
            try {
                is = context.getAssets().open(HAT_ASSET_NAME);
                hatBitmap = BitmapFactory.decodeStream(is);
            } catch (Throwable ignored) {
                hatBitmap = null;
            } finally {
                if (is != null) {
                    try {
                        is.close();
                    } catch (Throwable ignored) {}
                }
            }
        }
        return hatBitmap;
    }

    private static boolean isMainDialogs(Object frag) {
        if (frag == null || !"org.telegram.ui.DialogsActivity".equals(frag.getClass().getName())) {
            return false;
        }
        try {
            if (!dialogsFolderIdLookedUp) {
                dialogsFolderIdLookedUp = true;
                dialogsFolderIdCache = findField(frag.getClass(), "folderId");
            }
            return dialogsFolderIdCache == null || dialogsFolderIdCache.getInt(frag) == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object unwrapToMainDialogs(Object frag) {
        if (frag == null) return null;
        if (isMainDialogs(frag)) return frag;
        if ("org.telegram.ui.MainTabsActivity".equals(frag.getClass().getName())) {
            try {
                if (!mainTabsCacheLookedUp) {
                    mainTabsCacheLookedUp = true;
                    mainTabsDialogsCache = findField(frag.getClass(), "dialogsActivity");
                    try {
                        mainTabsVisibleFragCache = frag.getClass().getMethod("getCurrentVisibleFragment");
                    } catch (Throwable ignored) {}
                }
                if (mainTabsDialogsCache != null) {
                    Object d = mainTabsDialogsCache.get(frag);
                    if (isMainDialogs(d)) return d;
                }
                if (mainTabsVisibleFragCache != null) {
                    Object cur = mainTabsVisibleFragCache.invoke(frag);
                    if (isMainDialogs(cur)) return cur;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Object resolveDialogsActivity(Activity la, boolean scanStack) {
        Object top = unwrapToMainDialogs(getTopFragment(la));
        if (top != null) return top;
        if (!scanStack) return null;
        try {
            Object layout = getActionBarLayoutObj(la);
            if (layout == null) return null;
            Object stackObj = null;
            try {
                stackObj = layout.getClass().getMethod("getFragmentStack").invoke(layout);
            } catch (Throwable ignored) {}
            if (stackObj == null) {
                Field f = findField(layout.getClass(), "fragmentsStack");
                if (f != null) stackObj = f.get(layout);
            }
            if (stackObj instanceof java.util.List) {
                java.util.List<?> stack = (java.util.List<?>) stackObj;
                for (int i = stack.size() - 1; i >= 0; i--) {
                    Object found = unwrapToMainDialogs(stack.get(i));
                    if (found != null) return found;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static ViewGroup getFragmentViewGroup(Object frag) {
        if (frag == null) return null;
        try {
            if (!fragViewLookedUp) {
                fragViewLookedUp = true;
                fragViewCache = findField(frag.getClass(), "fragmentView");
                try {
                    getFragViewMethodCache = frag.getClass().getMethod("getFragmentView");
                } catch (Throwable ignored) {}
            }
            Object fv = null;
            if (fragViewCache != null) {
                fv = fragViewCache.get(frag);
            }
            if (fv == null && getFragViewMethodCache != null) {
                fv = getFragViewMethodCache.invoke(frag);
            }
            if (fv instanceof ViewGroup) {
                return (ViewGroup) fv;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static View getDialogsActionBarView(Object dialogs) {
        if (dialogs == null) return null;
        try {
            if (!dialogsActionBarLookedUp) {
                dialogsActionBarLookedUp = true;
                dialogsActionBarCache = findField(dialogs.getClass(), "actionBar");
            }
            if (dialogsActionBarCache != null) {
                Object ab = dialogsActionBarCache.get(dialogs);
                if (ab instanceof View) return (View) ab;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean isDescendantOf(ViewGroup parent, View target) {
        if (parent == null || target == null) return false;
        View v = target;
        while (v != null) {
            if (v == parent) return true;
            android.view.ViewParent vp = v.getParent();
            v = (vp instanceof View) ? (View) vp : null;
        }
        return false;
    }

    private static ViewGroup resolveHatParent(Object dialogs, ViewGroup decor) {
        ViewGroup fv = getFragmentViewGroup(dialogs);
        View ab = getDialogsActionBarView(dialogs);
        if (fv != null && (ab == null || isDescendantOf(fv, ab))) {
            return fv;
        }
        if (ab != null && ab.getParent() instanceof ViewGroup) {
            ViewGroup abParent = (ViewGroup) ab.getParent();
            if (abParent != decor) {
                return abParent;
            }
        }
        return fv;
    }

    private static SantaHatOverlayView ensureHatAttached(Activity la, Object dialogs, ViewGroup decor, Bitmap bmp) {
        if (la == null || dialogs == null || bmp == null || bmp.isRecycled()) return null;
        ViewGroup targetParent = resolveHatParent(dialogs, decor);
        if (targetParent == null) return null;

        SantaHatOverlayView hat = hatViewRef != null ? hatViewRef.get() : null;
        if (hat == null) {
            View tagged = targetParent.findViewWithTag(HAT_OVERLAY_TAG);
            if (tagged instanceof SantaHatOverlayView) {
                hat = (SantaHatOverlayView) tagged;
            } else {
                hat = new SantaHatOverlayView(la, bmp);
                hat.setTag(HAT_OVERLAY_TAG);
            }
            hatViewRef = new WeakReference<SantaHatOverlayView>(hat);
        }
        if (hat.getParent() != targetParent) {
            if (hat.getParent() instanceof ViewGroup) {
                ((ViewGroup) hat.getParent()).removeView(hat);
            }
            targetParent.setClipChildren(false);
            targetParent.setClipToPadding(false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.max(1, hat.curW), Math.max(1, hat.curH), Gravity.TOP | Gravity.LEFT
            );
            targetParent.addView(hat, lp);
            hat.resetCache();
            hat.bringToFront();
        }
        return hat;
    }

    private static void removeHatOverlay(ViewGroup decor) {
        SantaHatOverlayView hat = hatViewRef != null ? hatViewRef.get() : null;
        if (hat != null) {
            hat.setVisibility(View.GONE);
            if (hat.getParent() instanceof ViewGroup) {
                ((ViewGroup) hat.getParent()).removeView(hat);
            }
        }
        if (decor != null) {
            View legacy = decor.findViewWithTag(HAT_OVERLAY_TAG);
            if (legacy != null) {
                legacy.setVisibility(View.GONE);
                decor.removeView(legacy);
            }
        }
        hatViewRef = null;
        hatDialogsRef = null;
    }

    private static void syncSantaHat(Activity la, ViewGroup decor) {
        try {
            Object pillDialogs = resolveDialogsActivity(la, true);
            if (pillDialogs != null) {
                ViewGroup dv = resolveHatParent(pillDialogs, decor);
                View dab = getDialogsActionBarView(pillDialogs);
                if (dv != null) {
                    NfGramPillStack.syncOverlay(dv, dab);
                }
            }
        } catch (Throwable ignored) {}
        if (!isSantaHatEnabled()) {
            detachHatPreDraw();
            removeHatOverlay(decor);
            return;
        }
        Bitmap bmp = getHatBitmap(la);
        if (bmp == null) {
            detachHatPreDraw();
            removeHatOverlay(decor);
            return;
        }
        View legacy = decor.findViewWithTag(HAT_OVERLAY_TAG);
        if (legacy != null) {
            decor.removeView(legacy);
            if (hatViewRef != null && hatViewRef.get() == legacy) {
                hatViewRef = null;
            }
        }

        View oldDecor = hatObservedDecor != null ? hatObservedDecor.get() : null;
        if (oldDecor != decor || hatPreDrawListener == null) {
            detachHatPreDraw();
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                hatPreDrawListener = new HatPreDrawListener(la);
                vto.addOnPreDrawListener(hatPreDrawListener);
                hatObservedDecor = new WeakReference<View>(decor);
            }
        }

        Object dialogs = resolveDialogsActivity(la, true);
        if (dialogs != null) {
            hatDialogsRef = new WeakReference<Object>(dialogs);
        }
        Object targetDialogs = hatDialogsRef != null ? hatDialogsRef.get() : null;
        if (targetDialogs != null) {
            SantaHatOverlayView hat = ensureHatAttached(la, targetDialogs, decor, bmp);
            if (hat != null && hat.getParent() instanceof ViewGroup) {
                hat.updateForDialogs(targetDialogs, (ViewGroup) hat.getParent());
            }
        }
    }

    private static void lockHighRefreshRate(Activity la) {
        try {
            android.view.Window window = la.getWindow();
            if (window == null) return;
            android.view.Display display = null;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                display = la.getDisplay();
            }
            if (display == null) {
                display = la.getWindowManager().getDefaultDisplay();
            }
            if (display != null && android.os.Build.VERSION.SDK_INT >= 23) {
                android.view.Display.Mode[] modes = display.getSupportedModes();
                if (modes != null && modes.length > 0) {
                    android.view.Display.Mode best = modes[0];
                    for (int i = 1; i < modes.length; i++) {
                        if (modes[i].getRefreshRate() > best.getRefreshRate()) {
                            best = modes[i];
                        }
                    }
                    android.view.WindowManager.LayoutParams lp = window.getAttributes();
                    if (lp != null && (lp.preferredDisplayModeId != best.getModeId() || lp.preferredRefreshRate != best.getRefreshRate())) {
                        lp.preferredDisplayModeId = best.getModeId();
                        lp.preferredRefreshRate = best.getRefreshRate();
                        window.setAttributes(lp);
                    }
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                View decor = window.getDecorView();
                if (decor != null) {
                    float highCategory = View.class.getField("REQUESTED_FRAME_RATE_CATEGORY_HIGH").getFloat(null);
                    View.class.getMethod("setRequestedFrameRate", float.class).invoke(decor, highCategory);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void tuneRuntimeSmoothnessOnce(Activity la) {
        if (runtimeTuned) return;
        runtimeTuned = true;

        // 1. ART Heap utilization tuning (reduces Young/CC GC frequency during fast scrolling)
        try {
            Class<?> vmRuntimeCls = Class.forName("dalvik.system.VMRuntime");
            Object rt = vmRuntimeCls.getMethod("getRuntime").invoke(null);
            vmRuntimeCls.getMethod("setTargetHeapUtilization", float.class).invoke(rt, 0.75f);
        } catch (Throwable ignored) {}

        // 2. Expand ImageLoader.memCache (LruCache.maxSize) on 6GB+ RAM devices without reducing image quality
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) la.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                if (mi.totalMem >= 5_500_000_000L) {
                    Class<?> ilCls = Class.forName("org.telegram.messenger.ImageLoader");
                    Object il = ilCls.getMethod("getInstance").invoke(null);
                    Field mcField = findField(ilCls, "memCache");
                    if (il != null && mcField != null) {
                        Object memCache = mcField.get(il);
                        if (memCache != null) {
                            Field maxField = findField(memCache.getClass(), "maxSize");
                            if (maxField != null) {
                                int curMax = maxField.getInt(memCache);
                                int targetMax = Math.min(curMax * 2, 96 * 1024 * 1024);
                                if (curMax > 0 && targetMax > curMax) {
                                    maxField.setInt(memCache, targetMax);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void tuneFragmentLists(Activity la) {
        try {
            Object frag = getTopFragment(la);
            if (frag == null) return;
            String clsName = frag.getClass().getName();
            if (!"org.telegram.ui.DialogsActivity".equals(clsName) && !"org.telegram.ui.ChatActivity".equals(clsName)) {
                return;
            }
            View root = (View) frag.getClass().getMethod("getFragmentView").invoke(frag);
            if (root == null || tunedViews.containsKey(root)) return;
            tunedViews.put(root, Boolean.TRUE);
            Class<?> rlvCls = Class.forName("org.telegram.ui.Components.RecyclerListView");
            tuneRecyclerViewsRecursive(root, rlvCls);
        } catch (Throwable ignored) {}
    }

    private static void tuneRecyclerViewsRecursive(View v, Class<?> rlvCls) {
        if (rlvCls.isInstance(v)) {
            try {
                v.getClass().getMethod("setItemViewCacheSize", int.class).invoke(v, 12);
                Object lm = v.getClass().getMethod("getLayoutManager").invoke(v);
                if (lm != null) {
                    lm.getClass().getMethod("setItemPrefetchEnabled", boolean.class).invoke(lm, true);
                }
            } catch (Throwable ignored) {}
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                tuneRecyclerViewsRecursive(vg.getChildAt(i), rlvCls);
            }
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

    // -------------------------------------------------------------------------
    // MainPreferencesActivity (Настройки -> NfGram)
    // -------------------------------------------------------------------------
    @SuppressWarnings("unchecked")
    public static void fillMainPreferences(Object fragment, Object itemsObj) {
        try {
            ArrayList<Object> items = (ArrayList<Object>) itemsObj;
            Class<?> uItemCls = Class.forName("org.telegram.ui.Components.UItem");
            Method asCustomShadow = uItemCls.getMethod("asCustomShadow", View.class, int.class);
            Method asHeader = uItemCls.getMethod("asHeader", CharSequence.class);
            Method asButton3 = uItemCls.getMethod("asButton", int.class, int.class, CharSequence.class);
            Method asButton4 = uItemCls.getMethod("asButton", int.class, int.class, CharSequence.class, CharSequence.class);
            Method asCheck = uItemCls.getMethod("asCheck", int.class, CharSequence.class);
            Method setId = uItemCls.getMethod("setId", int.class);
            Method setChecked = uItemCls.getMethod("setChecked", boolean.class);
            Method setColorfulIcon = uItemCls.getMethod("setColorfulIcon", int.class, int.class);

            Field hasOwnBgField = findField(fragment.getClass(), "hasOwnBackground");
            boolean isExteraSubmenu = hasOwnBgField != null && hasOwnBgField.getBoolean(fragment);
            android.os.Bundle args = (android.os.Bundle) fragment.getClass().getMethod("getArguments").invoke(fragment);
            boolean isNfGramSubmenu = !isExteraSubmenu && args != null && args.getBoolean("nfgram", false);
            boolean isNfGramGeneral = !isExteraSubmenu && args != null && args.getBoolean("nfgram_general", false);
            boolean isNfGramAppearance = !isExteraSubmenu && args != null && args.getBoolean("nfgram_appearance", false);

            Field headerField = findField(fragment.getClass(), "headerSettingsCell");
            Object headerCell = null;
            if (headerField != null) {
                headerField.setAccessible(true);
                headerCell = headerField.get(fragment);
            }
            if (!isExteraSubmenu && headerCell != null) {
                try {
                    Field titleTvF = findField(headerCell.getClass(), "titleTextView");
                    if (titleTvF != null) {
                        titleTvF.setAccessible(true);
                        TextView tv = (TextView) titleTvF.get(headerCell);
                        if (tv != null) tv.setText(getLocaleString("AppName", "NfGram"));
                    }
                    Field imgF = findField(headerCell.getClass(), "imageView");
                    if (imgF != null) {
                        imgF.setAccessible(true);
                        View iv = (View) imgF.get(headerCell);
                        if (iv != null) iv.setBackgroundColor(0xFF2ECC71);
                    }
                } catch (Throwable ignored) {}
            }

            Object headerItem = asCustomShadow.invoke(null, headerCell, 198);
            setId.invoke(headerItem, ID_HEADER);
            items.add(headerItem);

            items.add(asHeader.invoke(null, getLocaleString("Categories", "Categories")));

            if (!isExteraSubmenu && !isNfGramSubmenu && !isNfGramGeneral && !isNfGramAppearance) {
                int ayuIcon = 0x7f08036c;
                Object ayuBtn = asButton3.invoke(null, ID_AYU_PREFS, ayuIcon, "Настройки AyuGram");
                setColorfulIcon.invoke(ayuBtn, ayuIcon, 0xFF9570FF);
                items.add(ayuBtn);

                int exteraIcon = 0x7f08036b;
                Object exteraBtn = asButton3.invoke(null, ID_EXTERA_PREFS, exteraIcon, "Настройки exteraGram");
                setColorfulIcon.invoke(exteraBtn, exteraIcon, 0xFFE83030);
                items.add(exteraBtn);

                int nfIcon = 0x7f08036b;
                Object nfBtn = asButton3.invoke(null, ID_NFGRAM_PREFS, nfIcon, "Настройки NfGram");
                setColorfulIcon.invoke(nfBtn, nfIcon, 0xFF2ECC71);
                items.add(nfBtn);
            } else if (isNfGramSubmenu) {
                addPrefRow(items, asButton3, ID_NFGRAM_GENERAL, "msg_media", "General");
                addPrefRow(items, asButton3, ID_NFGRAM_APPEARANCE, "msg_theme", "Appearance");
            } else if (isNfGramGeneral) {
                int expIcon = getDrawableId("msg_download");
                if (expIcon == 0) expIcon = getDrawableId("msg_settings");
                items.add(asButton4.invoke(null, ID_DATA_EXPORT, expIcon, "Экспорт данных", "HTML / JSON"));

                int musIcon = getDrawableId("msg_voice_headphones");
                if (musIcon == 0) musIcon = getDrawableId("msg_media");
                items.add(asButton4.invoke(null, ID_MUSIC_PLAYER, musIcon, "Музыкальный плеер", "Пословные тексты"));

                int lyrIcon = getDrawableId("msg_text_outlined");
                if (lyrIcon == 0) lyrIcon = getDrawableId("msg_list");
                items.add(asButton4.invoke(null, ID_LYRICS_SOURCES, lyrIcon, "Источники текстов", NfGramLyrics.getSourcesSummary()));
            } else if (isNfGramAppearance) {
                Object snowCheck = asCheck.invoke(null, ID_SNOW, "Снег");
                setChecked.invoke(snowCheck, isSnowEnabled());
                items.add(snowCheck);

                Object hatCheck = asCheck.invoke(null, ID_SANTA_HAT, "Шапка");
                setChecked.invoke(hatCheck, isSantaHatEnabled());
                items.add(hatCheck);

                int tabIcon = getDrawableId("msg_folders");
                if (tabIcon == 0) tabIcon = getDrawableId("msg_media");
                items.add(asButton4.invoke(null, ID_PROFILE_TAB, tabIcon, "Вкладка профиля", NfGramProfileEnhance.getDefaultProfileTabLabel()));

                int pillIcon = getDrawableId("msg_stats");
                if (pillIcon == 0) pillIcon = getDrawableId("msg_settings");
                items.add(asButton4.invoke(null, ID_PILLSTACK, pillIcon, "Pill Stack", NfGramPillStack.getSummary()));
            } else {
                addPrefRow(items, asButton3, ID_GENERAL, "msg_media", "General");
                addPrefRow(items, asButton3, ID_APPEARANCE, "msg_theme", "Appearance");
                addPrefRow(items, asButton3, ID_CHATS, "msg_discussion", "SearchAllChatsShort");
                addPrefRow(items, asButton3, ID_PLUGINS, "msg_plugins", "Plugins");
                addPrefRow(items, asButton3, ID_OTHER, "msg_fave", "LocalOther");
            }

            if (!isNfGramGeneral && !isNfGramAppearance) {
                items.add(asHeader.invoke(null, getLocaleString("Links", "Links")));
                int chIcon = getDrawableId("msg_channel");
                String chTitle = getLocaleString("ProfileChannel", "Channel");
                String chSub = isExteraSubmenu ? "exteraGram" : "lighthouse_top";
                items.add(asButton4.invoke(null, ID_CHANNEL, chIcon, chTitle, chSub));
            }
        } catch (Throwable ignored) {}
    }

    private static void addPrefRow(ArrayList<Object> items, Method asButton3, int id, String iconName, String strKey) {
        try {
            int icon = getDrawableId(iconName);
            if (icon == 0) icon = getDrawableId("msg_settings");
            Object btn = asButton3.invoke(null, id, icon, getLocaleString(strKey, strKey));
            items.add(btn);
        } catch (Throwable ignored) {}
    }

    public static void onMainPreferencesClick(Object fragment, Object item) {
        try {
            Field idField = findField(item.getClass(), "id");
            if (idField == null) return;
            idField.setAccessible(true);
            int id = idField.getInt(item);

            Method present = fragment.getClass().getMethod("presentFragment", Class.forName("org.telegram.ui.ActionBar.BaseFragment"));

            if (id == ID_GENERAL) {
                present.invoke(fragment, Class.forName("com.exteragram.messenger.preferences.GeneralPreferencesActivity").getConstructor().newInstance());
            } else if (id == ID_APPEARANCE) {
                present.invoke(fragment, Class.forName("com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity").getConstructor().newInstance());
            } else if (id == ID_CHATS) {
                present.invoke(fragment, Class.forName("com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity").getConstructor().newInstance());
            } else if (id == ID_PLUGINS) {
                present.invoke(fragment, Class.forName("com.exteragram.messenger.plugins.ui.PluginsActivity").getConstructor().newInstance());
            } else if (id == ID_OTHER) {
                present.invoke(fragment, Class.forName("com.exteragram.messenger.preferences.OtherPreferencesActivity").getConstructor().newInstance());
            } else if (id == ID_AYU_PREFS) {
                present.invoke(fragment, Class.forName("com.radolyn.ayugram.preferences.AyuMainPreferencesActivity").getConstructor().newInstance());
            } else if (id == ID_EXTERA_PREFS) {
                Object sub = Class.forName("com.exteragram.messenger.preferences.MainPreferencesActivity").getConstructor().newInstance();
                Field hasOwnBg = findField(sub.getClass(), "hasOwnBackground");
                if (hasOwnBg != null) {
                    hasOwnBg.setAccessible(true);
                    hasOwnBg.setBoolean(sub, true);
                }
                present.invoke(fragment, sub);
            } else if (id == ID_NFGRAM_PREFS || id == ID_NFGRAM_GENERAL || id == ID_NFGRAM_APPEARANCE) {
                Object sub = Class.forName("com.exteragram.messenger.preferences.MainPreferencesActivity").getConstructor().newInstance();
                android.os.Bundle b = new android.os.Bundle();
                if (id == ID_NFGRAM_PREFS) {
                    b.putBoolean("nfgram", true);
                } else if (id == ID_NFGRAM_GENERAL) {
                    b.putBoolean("nfgram_general", true);
                } else {
                    b.putBoolean("nfgram_appearance", true);
                }
                Field argsField = findField(sub.getClass(), "arguments");
                if (argsField != null) {
                    argsField.setAccessible(true);
                    argsField.set(sub, b);
                }
                present.invoke(fragment, sub);
            } else if (id == ID_SNOW) {
                boolean next = !isSnowEnabled();
                setSnowEnabled(next);
                updateCheckItem(fragment, item, next);
            } else if (id == ID_SANTA_HAT) {
                boolean next = !isSantaHatEnabled();
                setSantaHatEnabled(next);
                updateCheckItem(fragment, item, next);
            } else if (id == ID_PROFILE_TAB) {
                Activity act = getLaunchActivity();
                if (act != null) {
                    NfGramProfileEnhance.showDefaultTabDialog(act, new RefreshListTask(fragment));
                }
            } else if (id == ID_PILLSTACK) {
                Activity act = getLaunchActivity();
                if (act != null) {
                    NfGramPillStack.showManagerDialog(act, new RefreshListTask(fragment));
                }
            } else if (id == ID_DATA_EXPORT) {
                Activity act = getLaunchActivity();
                if (act != null) {
                    NfGramDataExport.showExportDialog(act);
                }
            } else if (id == ID_MUSIC_PLAYER) {
                Activity act = getLaunchActivity();
                if (act != null) {
                    NfGramMusicPlayer.showPlayerDialog(act);
                }
            } else if (id == ID_LYRICS_SOURCES) {
                Activity act = getLaunchActivity();
                if (act != null) {
                    NfGramLyrics.showSourcesDialog(act, new RefreshListTask(fragment));
                }
            } else if (id == ID_CHANNEL) {
                Field hasOwnBgField = findField(fragment.getClass(), "hasOwnBackground");
                boolean isExteraSubmenu = hasOwnBgField != null && hasOwnBgField.getBoolean(fragment);
                String target = isExteraSubmenu ? "exteraGram" : "lighthouse_top";
                Method showNotice = fragment.getClass().getDeclaredMethod("showNoticeBeforeOpeningChat", String.class);
                showNotice.setAccessible(true);
                showNotice.invoke(fragment, target);
            }
        } catch (Throwable t) {
            try {
                Activity la = getLaunchActivity();
                if (la != null) {
                    android.widget.Toast.makeText(la, String.valueOf(t), android.widget.Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void updateCheckItem(Object fragment, Object item, boolean checked) {
        try {
            item.getClass().getMethod("setChecked", boolean.class).invoke(item, checked);
            refreshFragmentList(fragment);
        } catch (Throwable ignored) {}
    }

    private static void refreshFragmentList(Object fragment) {
        try {
            Field lvField = findField(fragment.getClass(), "listView");
            if (lvField != null) {
                lvField.setAccessible(true);
                Object lv = lvField.get(fragment);
                if (lv != null) {
                    Field adField = findField(lv.getClass(), "adapter");
                    if (adField != null) {
                        adField.setAccessible(true);
                        Object ad = adField.get(lv);
                        if (ad != null) {
                            ad.getClass().getMethod("update", boolean.class).invoke(ad, true);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static String lbl() {
        if (isCustomTitleEnabled()) {
            return getCustomTitle();
        }
        int idx = 0;
        try {
            Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
            idx = ((Integer) ec.getMethod("getTitleText").invoke(null)).intValue();
        } catch (Throwable ignored) {}
        try {
            Object frag = getTopFragment(getLaunchActivity());
            if (frag != null) {
                Field titlesF = findField(frag.getClass(), "titles");
                if (titlesF != null) {
                    CharSequence[] titles = (CharSequence[]) titlesF.get(frag);
                    if (titles != null && idx >= 0 && idx < titles.length && titles[idx] != null) {
                        return titles[idx].toString();
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (idx == 1) return getLocaleString("ActionBarTitleUsername", "Username");
        if (idx == 2) return getLocaleString("ActionBarTitleName", "First Name");
        if (idx == 3) return getLocaleString("FilterChats", "Chats");
        return getLocaleString("AppName", "NfGram");
    }

    // -------------------------------------------------------------------------
    // AppearancePreferencesActivity -> ActionBar Title ("Свой текст")
    // -------------------------------------------------------------------------
    public static void showTitleDialog() {
        Activity la = getLaunchActivity();
        if (la == null) return;
        Object frag = getTopFragment(la);
        if (frag == null) return;

        try {
            Field titlesF = findField(frag.getClass(), "titles");
            CharSequence[] origTitles = titlesF != null ? (CharSequence[]) titlesF.get(frag) : null;
            CharSequence[] items = new CharSequence[5];
            items[0] = (origTitles != null && origTitles.length > 0) ? origTitles[0] : "NfGram";
            items[1] = (origTitles != null && origTitles.length > 1) ? origTitles[1] : "Username";
            items[2] = (origTitles != null && origTitles.length > 2) ? origTitles[2] : "First Name";
            items[3] = (origTitles != null && origTitles.length > 3) ? origTitles[3] : "Chats";
            items[4] = "Свой текст";

            int selected = 0;
            if (isCustomTitleEnabled()) {
                selected = 4;
            } else {
                Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
                selected = ((Integer) ec.getMethod("getTitleText").invoke(null)).intValue();
                if (selected < 0 || selected > 3) selected = 0;
            }

            String dialogTitle = getLocaleString("ActionBarTitle", "Текст в заголовке");
            Class<?> popupCls = Class.forName("com.exteragram.messenger.utils.ui.PopupUtils");
            Class<?> listenerCls = Class.forName("com.exteragram.messenger.utils.ui.PopupUtils$OnItemClickListener");
            Object listener = Proxy.newProxyInstance(
                listenerCls.getClassLoader(),
                new Class<?>[]{listenerCls},
                new PopupTitleChoiceHandler(la, frag)
            );
            Method showDialog = popupCls.getMethod(
                "showDialog",
                CharSequence[].class,
                String.class,
                int.class,
                Context.class,
                listenerCls
            );
            showDialog.invoke(null, items, dialogTitle, selected, la, listener);
        } catch (Throwable ignored) {}
    }

    private static int getThemeColor(String keyField, int fallback) {
        try {
            Class<?> themeCls = Class.forName("org.telegram.ui.ActionBar.Theme");
            int key = themeCls.getField(keyField).getInt(null);
            return ((Integer) themeCls.getMethod("getColor", int.class).invoke(null, key)).intValue();
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static void showCustomTitleInputDialog(Activity la, Object frag) {
        try {
            float d = la.getResources().getDisplayMetrics().density;
            LinearLayout container = new LinearLayout(la);
            container.setOrientation(LinearLayout.VERTICAL);
            int padH = (int) (24 * d);
            int padTop = (int) (8 * d);
            container.setPadding(padH, padTop, padH, (int) (4 * d));

            EditText input;
            try {
                Class<?> etCls = Class.forName("org.telegram.ui.Components.EditTextBoldCursor");
                input = (EditText) etCls.getConstructor(Context.class).newInstance(la);
                int textColor = getThemeColor("key_dialogTextBlack", 0xFFFFFFFF);
                int hintColor = getThemeColor("key_dialogTextHint", 0xFF8E959E);
                int lineNormal = getThemeColor("key_windowBackgroundWhiteInputField", 0xFF555E68);
                int lineActive = getThemeColor("key_windowBackgroundWhiteInputFieldActivated", 0xFF5294E2);
                int lineError = getThemeColor("key_text_RedRegular", 0xFFE53935);
                input.setTextColor(textColor);
                input.setHintTextColor(hintColor);
                input.setBackground(null);
                etCls.getMethod("setLineColors", int.class, int.class, int.class).invoke(input, lineNormal, lineActive, lineError);
                etCls.getMethod("setCursorColor", int.class).invoke(input, lineActive);
                etCls.getMethod("setCursorSize", int.class).invoke(input, (int) (20 * d));
                etCls.getMethod("setCursorWidth", float.class).invoke(input, 1.5f);
            } catch (Throwable ignored) {
                input = new EditText(la);
            }
            input.setSingleLine(true);
            input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
            input.setHint("Введите текст заголовка...");
            String cur = getCustomTitle();
            if (!TextUtils.isEmpty(cur)) {
                input.setText(cur);
                input.setSelection(cur.length());
            }
            container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            Class<?> builderCls = Class.forName("org.telegram.ui.ActionBar.AlertDialog$Builder");
            Class<?> btnListenerCls = Class.forName("org.telegram.ui.ActionBar.AlertDialog$OnButtonClickListener");
            Object builder = builderCls.getConstructor(Context.class).newInstance(la);
            builderCls.getMethod("setTitle", CharSequence.class).invoke(builder, "Свой текст");
            builderCls.getMethod("setView", View.class).invoke(builder, container);
            Object applyListener = Proxy.newProxyInstance(
                btnListenerCls.getClassLoader(),
                new Class<?>[]{btnListenerCls},
                new CustomTitleApplyHandler(frag, input)
            );
            builderCls.getMethod("setPositiveButton", CharSequence.class, btnListenerCls).invoke(builder, "Применить", applyListener);
            builderCls.getMethod("setNegativeButton", CharSequence.class, btnListenerCls).invoke(builder, getLocaleString("Cancel", "Отмена"), null);
            builderCls.getMethod("show").invoke(builder);
        } catch (Throwable ignored) {}
    }

    private static void notifyTitleChanged(Object frag) {
        try {
            Method handle = frag.getClass().getDeclaredMethod("handleActionBarTitleClick");
            handle.setAccessible(true);
            handle.invoke(frag);
        } catch (Throwable ignored) {}
        try {
            Class<?> ncCls = Class.forName("org.telegram.messenger.NotificationCenter");
            Object globalNc = ncCls.getMethod("getGlobalInstance").invoke(null);
            int event = ncCls.getField("currentUserPremiumStatusChanged").getInt(null);
            ncCls.getMethod("postNotificationName", int.class, Object[].class).invoke(globalNc, event, new Object[0]);
        } catch (Throwable ignored) {}
        scheduleSyncOverlays();
        refreshFragmentList(frag);
    }

    private static final class SyncTask implements Runnable {
        @Override
        public void run() {
            syncOverlaysNow();
        }
    }

    private static final class PopupTitleChoiceHandler implements InvocationHandler {
        private final Activity la;
        private final Object frag;

        PopupTitleChoiceHandler(Activity la, Object frag) {
            this.la = la;
            this.frag = frag;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("onClick".equals(method.getName()) && args != null && args.length >= 1 && args[0] instanceof Integer) {
                int which = ((Integer) args[0]).intValue();
                if (which == 4) {
                    showCustomTitleInputDialog(la, frag);
                    return null;
                }
                try {
                    clearCustomTitle();
                    Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
                    ec.getMethod("setTitleText", int.class).invoke(null, which);
                    notifyTitleChanged(frag);
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    private static final class CustomTitleApplyHandler implements InvocationHandler {
        private final Object frag;
        private final EditText input;

        CustomTitleApplyHandler(Object frag, EditText input) {
            this.frag = frag;
            this.input = input;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("onClick".equals(method.getName())) {
                String val = input.getText() != null ? input.getText().toString() : "";
                setCustomTitle(val);
                notifyTitleChanged(frag);
            }
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Falling Snow Overlay View
    // -------------------------------------------------------------------------
    private static final class SnowOverlayView extends View {
        private static final int FLAKE_COUNT = 42;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] x = new float[FLAKE_COUNT];
        private final float[] y = new float[FLAKE_COUNT];
        private final float[] r = new float[FLAKE_COUNT];
        private final float[] speed = new float[FLAKE_COUNT];
        private final float[] phase = new float[FLAKE_COUNT];
        private final int[] alpha = new int[FLAKE_COUNT];
        private final Random rng = new Random();
        private long lastTimeNs = 0L;
        private boolean initialized = false;

        SnowOverlayView(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
        }

        private void initFlakes(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            for (int i = 0; i < FLAKE_COUNT; i++) {
                x[i] = rng.nextFloat() * w;
                y[i] = rng.nextFloat() * h;
                r[i] = (1.4f + rng.nextFloat() * 2.6f) * d;
                speed[i] = (32f + rng.nextFloat() * 58f) * d;
                phase[i] = rng.nextFloat() * 6.283f;
                alpha[i] = 110 + rng.nextInt(125);
            }
            initialized = true;
            lastTimeNs = System.nanoTime();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                initFlakes(w, h);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!isSnowEnabled() || getVisibility() != VISIBLE) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (!initialized) initFlakes(w, h);

            long now = System.nanoTime();
            float dt = (now - lastTimeNs) / 1_000_000_000f;
            if (dt <= 0f || dt > 0.1f) dt = 0.016f;
            lastTimeNs = now;

            float d = getResources().getDisplayMetrics().density;
            for (int i = 0; i < FLAKE_COUNT; i++) {
                y[i] += speed[i] * dt;
                phase[i] += 1.6f * dt;
                x[i] += (float) Math.sin(phase[i]) * 18f * d * dt;
                if (y[i] > h + r[i]) {
                    y[i] = -r[i];
                    x[i] = rng.nextFloat() * w;
                }
                if (x[i] < -r[i]) x[i] = w + r[i];
                if (x[i] > w + r[i]) x[i] = -r[i];
                paint.setAlpha(alpha[i]);
                canvas.drawCircle(x[i], y[i], r[i], paint);
            }
            postInvalidateOnAnimation();
        }
    }

    // -------------------------------------------------------------------------
    // Santa Hat Overlay View (positioned over DialogsActivity ActionBar title)
    // -------------------------------------------------------------------------
    private static final class HatPreDrawListener implements ViewTreeObserver.OnPreDrawListener {
        private final WeakReference<Activity> activityRef;

        HatPreDrawListener(Activity la) {
            this.activityRef = new WeakReference<Activity>(la);
        }

        @Override
        public boolean onPreDraw() {
            Activity la = activityRef.get();
            if (la == null || la.isFinishing() || !isSantaHatEnabled()) {
                ViewGroup decor = null;
                if (la != null && la.getWindow() != null && la.getWindow().getDecorView() instanceof ViewGroup) {
                    decor = (ViewGroup) la.getWindow().getDecorView();
                }
                removeHatOverlay(decor);
                detachHatPreDraw();
                return true;
            }
            if (la.getWindow() == null || !(la.getWindow().getDecorView() instanceof ViewGroup)) {
                return true;
            }
            ViewGroup decor = (ViewGroup) la.getWindow().getDecorView();
            Object top = resolveDialogsActivity(la, false);
            if (top != null) {
                if (hatDialogsRef == null || hatDialogsRef.get() != top) {
                    hatDialogsRef = new WeakReference<Object>(top);
                }
            }
            Object targetDialogs = hatDialogsRef != null ? hatDialogsRef.get() : null;
            if (targetDialogs == null) {
                return true;
            }
            SantaHatOverlayView hat = hatViewRef != null ? hatViewRef.get() : null;
            ViewGroup targetParent = resolveHatParent(targetDialogs, decor);
            if (targetParent == null) {
                return true;
            }
            if (hat == null || hat.getParent() != targetParent) {
                Bitmap bmp = getHatBitmap(la);
                if (bmp == null) return true;
                hat = ensureHatAttached(la, targetDialogs, decor, bmp);
            }
            if (hat != null && hat.getParent() instanceof ViewGroup) {
                hat.updateForDialogs(targetDialogs, (ViewGroup) hat.getParent());
            }
            return true;
        }
    }

    private static final class SantaHatOverlayView extends View {
        private final Bitmap bmp;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF dstRect = new RectF();
        private final float[] pt = new float[2];

        private Field actionBarField = null;
        private Field titlesContainerField = null;
        private Field offsetYField = null;
        private Field folderIdField = null;
        private Field storiesCellField = null;
        private Field storiesTitleField = null;
        private Field storiesCurrentTitleField = null;
        private Method getTitleViewMethod = null;
        private Method getTitleView2Method = null;
        private Method isActionModeMethod = null;
        private Method isSearchVisibleMethod = null;
        private Method getTextStartXMethod = null;
        private Method getTextWidthMethod = null;
        private Method getTextHeightMethod = null;
        private Method getTextPaintMethod = null;
        private Method getTextMethod = null;
        private Method storiesGetTextMethod = null;
        private Method storiesGetPaintMethod = null;
        private boolean actionBarLookedUp = false;
        private boolean titleMethodsLookedUp = false;
        private boolean storiesMethodsLookedUp = false;

        private final float[] abPos = new float[6];
        private final float[] abPos0 = new float[6];
        private final float[] abPos1 = new float[6];
        private final float[] stPos = new float[6];
        private final Paint.FontMetricsInt fm = new Paint.FontMetricsInt();

        int curW = 0;
        int curH = 0;
        private float lastTx = Float.NaN;
        private float lastTy = Float.NaN;
        private float lastAlpha = -1f;
        private float lastScaleX = Float.NaN;
        private float lastScaleY = Float.NaN;

        SantaHatOverlayView(Context context, Bitmap bmp) {
            super(context);
            this.bmp = bmp;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setVisibility(GONE);
        }

        void resetCache() {
            lastTx = Float.NaN;
            lastTy = Float.NaN;
            lastAlpha = -1f;
            lastScaleX = Float.NaN;
            lastScaleY = Float.NaN;
        }

        private void hideView() {
            if (getVisibility() != GONE) {
                setVisibility(GONE);
            }
        }

        private static View findDirectChild(ViewGroup parent, View target) {
            if (parent == null || target == null) return null;
            View v = target;
            while (v != null) {
                android.view.ViewParent vp = v.getParent();
                if (vp == parent) return v;
                v = (vp instanceof View) ? (View) vp : null;
            }
            return null;
        }

        private void ensureHatLayer(ViewGroup parent, View actionBar, View storiesCell) {
            View abChild = findDirectChild(parent, actionBar);
            View stChild = findDirectChild(parent, storiesCell);
            int abIdx = abChild != null ? parent.indexOfChild(abChild) : -1;
            int stIdx = stChild != null ? parent.indexOfChild(stChild) : -1;
            int hatIdx = parent.indexOfChild(this);
            if (hatIdx < abIdx || hatIdx < stIdx) {
                bringToFront();
            }
            float maxZ = 0f;
            if (actionBar != null && actionBar.getZ() > maxZ) maxZ = actionBar.getZ();
            if (abChild != null && abChild.getZ() > maxZ) maxZ = abChild.getZ();
            if (storiesCell != null && storiesCell.getZ() > maxZ) maxZ = storiesCell.getZ();
            if (stChild != null && stChild.getZ() > maxZ) maxZ = stChild.getZ();
            if (maxZ > 0f && getZ() <= maxZ) {
                setElevation(0f);
                setTranslationZ(maxZ + 1f);
            }
        }

        private boolean mapPointToParent(View child, ViewGroup parent, float x, float y, float[] outPt) {
            outPt[0] = x - child.getScrollX();
            outPt[1] = y - child.getScrollY();
            View v = child;
            while (v != null && v != parent) {
                android.graphics.Matrix m = v.getMatrix();
                if (m != null && !m.isIdentity()) {
                    m.mapPoints(outPt);
                }
                outPt[0] += v.getLeft();
                outPt[1] += v.getTop();
                android.view.ViewParent vp = v.getParent();
                if (vp instanceof View) {
                    View pv = (View) vp;
                    outPt[0] -= pv.getScrollX();
                    outPt[1] -= pv.getScrollY();
                    v = pv;
                } else {
                    return false;
                }
            }
            return v == parent;
        }

        private float computeScaleX(View child, ViewGroup parent) {
            float sx = 1f;
            View v = child;
            while (v != null && v != parent) {
                sx *= v.getScaleX();
                android.view.ViewParent vp = v.getParent();
                v = (vp instanceof View) ? (View) vp : null;
            }
            return sx;
        }

        private float computeScaleY(View child, ViewGroup parent) {
            float sy = 1f;
            View v = child;
            while (v != null && v != parent) {
                sy *= v.getScaleY();
                android.view.ViewParent vp = v.getParent();
                v = (vp instanceof View) ? (View) vp : null;
            }
            return sy;
        }

        private static float measureVisibleTextWidth(Paint tp, CharSequence cs) {
            if (tp == null || cs == null) return 0f;
            int end = cs.length();
            while (end > 0) {
                char ch = cs.charAt(end - 1);
                if (ch == ' ' || ch == '\u00A0' || ch == '\uFFFC' || ch == '\t' || ch == '\n') {
                    end--;
                } else {
                    break;
                }
            }
            if (end <= 0) return 0f;
            return tp.measureText(cs, 0, end);
        }

        private boolean fillHatPos(float[] out, View titleView, ViewGroup parent, float localTextX, float localOffsetY, float textHeight, float textWidth, float textSize, float scaleX, float scaleY, float d) {
            if (!mapPointToParent(titleView, parent, 0f, 0f, pt)) {
                return false;
            }
            float hatWf = textSize * 2.0f;
            float hatHf = hatWf * bmp.getHeight() / (float) bmp.getWidth();
            float anchorX = Math.min(textWidth * 0.51f, 41f * d);
            float hatLeft = pt[0] + (localTextX + anchorX) * scaleX - (hatWf * 0.39f) * scaleX;
            float capTop = pt[1] + (localOffsetY + textHeight * 0.5f - textSize * 0.36f) * scaleY;
            float hatBottom = capTop + textSize * 0.31f * scaleY;
            float hatTop = hatBottom - hatHf * scaleY;
            out[0] = hatLeft;
            out[1] = hatTop;
            out[2] = scaleX;
            out[3] = scaleY;
            out[4] = hatWf;
            out[5] = hatHf;
            return true;
        }

        private float computeSingleSimpleTitle(float[] out, View titleView, ViewGroup parent, float d) {
            try {
                if (titleView == null || titleView.getVisibility() != VISIBLE || titleView.getWidth() <= 0 || titleView.getHeight() <= 0) return 0f;
                if (getTextStartXMethod == null) {
                    Class<?> tvCls = titleView.getClass();
                    offsetYField = findField(tvCls, "offsetY");
                    try { getTextStartXMethod = tvCls.getMethod("getTextStartX"); } catch (Throwable ignored) {}
                    try { getTextWidthMethod = tvCls.getMethod("getTextWidth"); } catch (Throwable ignored) {}
                    try { getTextHeightMethod = tvCls.getMethod("getTextHeight"); } catch (Throwable ignored) {}
                    try { getTextPaintMethod = tvCls.getMethod("getTextPaint"); } catch (Throwable ignored) {}
                    try { getTextMethod = tvCls.getMethod("getText"); } catch (Throwable ignored) {}
                }

                float alpha = titleView.getAlpha();
                if (alpha < 0.01f) return 0f;

                float scaleX = computeScaleX(titleView, parent);
                float scaleY = computeScaleY(titleView, parent);
                if ((scaleX + scaleY) * 0.5f < 0.2f) return 0f;

                Paint tp = getTextPaintMethod != null ? (Paint) getTextPaintMethod.invoke(titleView) : null;
                float textSize = (tp != null && tp.getTextSize() > 0f) ? tp.getTextSize() : (20f * d);
                int rawStartX = getTextStartXMethod != null ? ((Integer) getTextStartXMethod.invoke(titleView)).intValue() : 0;
                float localTextX = rawStartX - titleView.getX();
                float localOffsetY = offsetYField != null ? offsetYField.getInt(titleView) : 0f;
                float textHeight = getTextHeightMethod != null ? ((Integer) getTextHeightMethod.invoke(titleView)).intValue() : 0f;
                if (textHeight <= 0f) textHeight = titleView.getHeight();

                float textWidth = 0f;
                if (getTextMethod != null && tp != null) {
                    CharSequence cs = (CharSequence) getTextMethod.invoke(titleView);
                    textWidth = measureVisibleTextWidth(tp, cs);
                }
                if (textWidth <= 0f && getTextWidthMethod != null) {
                    textWidth = ((Integer) getTextWidthMethod.invoke(titleView)).intValue();
                }
                if (textWidth <= 0f) return 0f;

                if (!fillHatPos(out, titleView, parent, localTextX, localOffsetY, textHeight, textWidth, textSize, scaleX, scaleY, d)) {
                    return 0f;
                }
                return alpha;
            } catch (Throwable ignored) {
                return 0f;
            }
        }

        private float computeActionBarHat(View actionBar, ViewGroup parent, float d) {
            try {
                float containerAlpha = 1f;
                if (titlesContainerField != null) {
                    Object tc = titlesContainerField.get(actionBar);
                    if (tc instanceof View) {
                        View titlesContainer = (View) tc;
                        if (titlesContainer.getVisibility() != VISIBLE) return 0f;
                        containerAlpha = titlesContainer.getAlpha();
                        if (containerAlpha < 0.01f) return 0f;
                    }
                }

                Object t0Obj = getTitleViewMethod != null ? getTitleViewMethod.invoke(actionBar) : null;
                Object t1Obj = getTitleView2Method != null ? getTitleView2Method.invoke(actionBar) : null;
                View t0 = t0Obj instanceof View ? (View) t0Obj : null;
                View t1 = t1Obj instanceof View ? (View) t1Obj : null;

                float a0 = computeSingleSimpleTitle(abPos0, t0, parent, d);
                float a1 = computeSingleSimpleTitle(abPos1, t1, parent, d);

                if (a0 >= 0.01f && a1 >= 0.01f) {
                    float sum = a0 + a1;
                    float t = a0 / sum;
                    for (int i = 0; i < 6; i++) {
                        abPos[i] = abPos1[i] + (abPos0[i] - abPos1[i]) * t;
                    }
                    return Math.min(1f, sum) * containerAlpha;
                } else if (a0 >= 0.01f) {
                    for (int i = 0; i < 6; i++) abPos[i] = abPos0[i];
                    return a0 * containerAlpha;
                } else if (a1 >= 0.01f) {
                    for (int i = 0; i < 6; i++) abPos[i] = abPos1[i];
                    return a1 * containerAlpha;
                }
                return 0f;
            } catch (Throwable ignored) {
                return 0f;
            }
        }

        private float computeStoriesHat(View cell, ViewGroup parent, float d) {
            try {
                if (cell == null || cell.getVisibility() != VISIBLE) return 0f;

                if (!storiesMethodsLookedUp) {
                    storiesMethodsLookedUp = true;
                    storiesTitleField = findField(cell.getClass(), "titleView");
                    storiesCurrentTitleField = findField(cell.getClass(), "currentTitle");
                }
                if (storiesTitleField == null) return 0f;
                Object stObj = storiesTitleField.get(cell);
                if (!(stObj instanceof View)) return 0f;
                View stView = (View) stObj;
                if (stView.getVisibility() != VISIBLE || stView.getWidth() <= 0 || stView.getHeight() <= 0) return 0f;

                if (storiesGetPaintMethod == null) {
                    try { storiesGetPaintMethod = stView.getClass().getMethod("getPaint"); } catch (Throwable ignored) {}
                    try { storiesGetTextMethod = stView.getClass().getMethod("getText"); } catch (Throwable ignored) {}
                }

                float alpha = cell.getAlpha() * stView.getAlpha();
                if (alpha < 0.01f) return 0f;

                float scaleX = computeScaleX(stView, parent);
                float scaleY = computeScaleY(stView, parent);
                if ((scaleX + scaleY) * 0.5f < 0.2f) return 0f;

                Paint tp = storiesGetPaintMethod != null ? (Paint) storiesGetPaintMethod.invoke(stView) : null;
                float textSize = (tp != null && tp.getTextSize() > 0f) ? tp.getTextSize() : (20f * d);
                float textHeight = textSize * 1.2f;
                if (tp != null) {
                    tp.getFontMetricsInt(fm);
                    int h = fm.descent - fm.ascent;
                    if (h > 0) textHeight = h;
                }

                CharSequence cs = storiesGetTextMethod != null ? (CharSequence) storiesGetTextMethod.invoke(stView) : null;
                if ((cs == null || cs.length() == 0) && storiesCurrentTitleField != null) {
                    Object cur = storiesCurrentTitleField.get(cell);
                    if (cur instanceof CharSequence) cs = (CharSequence) cur;
                }
                float textWidth = measureVisibleTextWidth(tp, cs);
                if (textWidth <= 0f) return 0f;

                float padTop = stView.getPaddingTop();
                float padBottom = stView.getPaddingBottom();
                float localOffsetY = padTop + (stView.getHeight() - padTop - padBottom - textHeight) * 0.5f;
                float localTextX = stView.getPaddingLeft();

                if (!fillHatPos(stPos, stView, parent, localTextX, localOffsetY, textHeight, textWidth, textSize, scaleX, scaleY, d)) {
                    return 0f;
                }
                return alpha;
            } catch (Throwable ignored) {
                return 0f;
            }
        }

        void updateForDialogs(Object frag, ViewGroup parent) {
            if (!isSantaHatEnabled() || bmp == null || bmp.isRecycled()) {
                hideView();
                return;
            }
            if (frag == null || parent == null) {
                hideView();
                return;
            }
            if (parent.getWidth() <= 0 || parent.getHeight() <= 0) {
                return;
            }
            try {
                if (!actionBarLookedUp) {
                    actionBarLookedUp = true;
                    actionBarField = findField(frag.getClass(), "actionBar");
                    folderIdField = findField(frag.getClass(), "folderId");
                    storiesCellField = findField(frag.getClass(), "dialogStoriesCell");
                }
                if (folderIdField != null && folderIdField.getInt(frag) != 0) {
                    hideView();
                    return;
                }
                if (actionBarField == null) {
                    hideView();
                    return;
                }
                Object actionBarObj = actionBarField.get(frag);
                if (!(actionBarObj instanceof View)) {
                    hideView();
                    return;
                }
                View actionBar = (View) actionBarObj;
                if (actionBar.getVisibility() != VISIBLE) {
                    hideView();
                    return;
                }

                if (!titleMethodsLookedUp) {
                    titleMethodsLookedUp = true;
                    titlesContainerField = findField(actionBar.getClass(), "titlesContainer");
                    try { getTitleViewMethod = actionBar.getClass().getMethod("getTitleTextView"); } catch (Throwable ignored) {}
                    try { getTitleView2Method = actionBar.getClass().getMethod("getTitleTextView2"); } catch (Throwable ignored) {}
                    try { isActionModeMethod = actionBar.getClass().getMethod("isActionModeShowed"); } catch (Throwable ignored) {}
                    try { isSearchVisibleMethod = actionBar.getClass().getMethod("isSearchFieldVisible"); } catch (Throwable ignored) {}
                }

                if (isActionModeMethod != null && Boolean.TRUE.equals(isActionModeMethod.invoke(actionBar))) {
                    hideView();
                    return;
                }
                if (isSearchVisibleMethod != null && Boolean.TRUE.equals(isSearchVisibleMethod.invoke(actionBar))) {
                    hideView();
                    return;
                }

                View storiesCell = null;
                if (storiesCellField != null) {
                    Object cellObj = storiesCellField.get(frag);
                    if (cellObj instanceof View) {
                        storiesCell = (View) cellObj;
                    }
                }

                float d = getResources().getDisplayMetrics().density;
                float abAlpha = computeActionBarHat(actionBar, parent, d);
                float stAlpha = computeStoriesHat(storiesCell, parent, d);

                float hatLeft, hatTop, scaleX, scaleY, hatWf, hatHf, finalAlpha;
                if (abAlpha >= 0.01f && stAlpha >= 0.01f) {
                    float sum = abAlpha + stAlpha;
                    float t = stAlpha / sum;
                    hatLeft = abPos[0] + (stPos[0] - abPos[0]) * t;
                    hatTop = abPos[1] + (stPos[1] - abPos[1]) * t;
                    scaleX = abPos[2] + (stPos[2] - abPos[2]) * t;
                    scaleY = abPos[3] + (stPos[3] - abPos[3]) * t;
                    hatWf = abPos[4] + (stPos[4] - abPos[4]) * t;
                    hatHf = abPos[5] + (stPos[5] - abPos[5]) * t;
                    finalAlpha = Math.min(1f, sum) * actionBar.getAlpha();
                } else if (stAlpha >= 0.01f) {
                    hatLeft = stPos[0];
                    hatTop = stPos[1];
                    scaleX = stPos[2];
                    scaleY = stPos[3];
                    hatWf = stPos[4];
                    hatHf = stPos[5];
                    finalAlpha = stAlpha * actionBar.getAlpha();
                } else if (abAlpha >= 0.01f) {
                    hatLeft = abPos[0];
                    hatTop = abPos[1];
                    scaleX = abPos[2];
                    scaleY = abPos[3];
                    hatWf = abPos[4];
                    hatHf = abPos[5];
                    finalAlpha = abAlpha * actionBar.getAlpha();
                } else {
                    hideView();
                    return;
                }

                if (finalAlpha < 0.05f) {
                    hideView();
                    return;
                }

                int targetW = Math.max(1, Math.round(hatWf));
                int targetH = Math.max(1, Math.round(hatHf));
                if (Math.abs(targetW - curW) > 1 || Math.abs(targetH - curH) > 1) {
                    curW = targetW;
                    curH = targetH;
                    dstRect.set(0f, 0f, curW, curH);
                    ViewGroup.LayoutParams lp = getLayoutParams();
                    if (lp != null) {
                        lp.width = curW;
                        lp.height = curH;
                        setLayoutParams(lp);
                    }
                }

                if (Float.isNaN(lastScaleX) || Math.abs(lastScaleX - scaleX) > 0.005f) {
                    lastScaleX = scaleX;
                    setScaleX(scaleX);
                }
                if (Float.isNaN(lastScaleY) || Math.abs(lastScaleY - scaleY) > 0.005f) {
                    lastScaleY = scaleY;
                    setScaleY(scaleY);
                }
                setPivotX(0f);
                setPivotY(0f);

                if (Float.isNaN(lastTx) || Math.abs(hatLeft - lastTx) >= 0.4f) {
                    lastTx = hatLeft;
                    setTranslationX(hatLeft);
                }
                if (Float.isNaN(lastTy) || Math.abs(hatTop - lastTy) >= 0.4f) {
                    lastTy = hatTop;
                    setTranslationY(hatTop);
                }
                if (Math.abs(finalAlpha - lastAlpha) >= 0.01f) {
                    lastAlpha = finalAlpha;
                    setAlpha(finalAlpha);
                }
                ensureHatLayer(parent, actionBar, storiesCell);
                if (getVisibility() != VISIBLE) {
                    setVisibility(VISIBLE);
                }
            } catch (Throwable ignored) {
                hideView();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (bmp == null || bmp.isRecycled() || curW <= 0 || curH <= 0) return;
            canvas.drawBitmap(bmp, null, dstRect, paint);
        }
    }

    private static final class RefreshListTask implements Runnable {
        private final Object fragment;

        RefreshListTask(Object fragment) {
            this.fragment = fragment;
        }

        @Override
        public void run() {
            refreshFragmentList(fragment);
        }
    }
}
