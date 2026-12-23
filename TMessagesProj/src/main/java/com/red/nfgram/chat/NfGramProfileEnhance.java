/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Wave A surgical enhancements for NfGram 13.1.1 (classes9.dex):
  1. Enables ExteraConfig.inlineTimeZones by default once + warms InlineZonePlaces.
  2. Default Profile tab preference (DEFAULT / MEDIA / COMMON_GROUPS).
  3. Animated photo counter digits in ProfileActivity$PagerIndicatorView
     via Telegram's AnimatedTextView$AnimatedTextDrawable.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.Log;
import android.view.Gravity;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

public final class NfGramProfileEnhance {
    private static final String TAG = "NfGramProfileEnhance";
    private static final String PREFS_NAME = "nfgram_newyear";
    private static final String KEY_TZ_DEFAULT_V1 = "tz_default_v1";
    private static final String KEY_DEFAULT_PROFILE_TAB = "default_profile_tab";

    public static final int TAB_PREF_DEFAULT = 0;
    public static final int TAB_PREF_MEDIA = 1;
    public static final int TAB_PREF_COMMON_GROUPS = 2;

    private static final int SML_TAB_PHOTOVIDEO = 0;
    private static final int SML_TAB_COMMON_GROUPS = 6;

    private static volatile boolean sTzDone;
    private static final WeakHashMap<Object, Boolean> sAppliedTabProfiles = new WeakHashMap<Object, Boolean>();
    private static final WeakHashMap<Object, CounterState> sCounterStates = new WeakHashMap<Object, CounterState>();

    private static volatile boolean sTabInit;
    private static Field sProfSharedMedia;
    private static Field sSmlTabStrip;
    private static Field sSmlMediaPages;
    private static Field sMpSelectedType;
    private static Method sSmlSwitchMode;
    private static Method sStripHasTab;
    private static Method sStripSetInitialTab;
    private static Method sStripGetCurrentTab;

    private static volatile boolean sCounterInit;
    private static Method sPiGetCurrentTitle;
    private static Field sPiIndicatorRect;
    private static Field sPiTextPaint;
    private static Constructor<?> sAtdCtor;
    private static Method sAtdSetAnimProps;
    private static Method sAtdSetTextSize;
    private static Method sAtdSetTypeface;
    private static Method sAtdSetTextColor;
    private static Method sAtdSetGravity;
    private static Method sAtdSetText2;
    private static Object sEaseOutQuint;

    private NfGramProfileEnhance() {}

    private static Context getAppContext() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            return (Context) al.getField("applicationContext").get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static SharedPreferences getPrefs() {
        Context ctx = getAppContext();
        return ctx != null ? ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) : null;
    }

    public static void ensureTimeZonesDefault() {
        if (sTzDone) {
            return;
        }
        sTzDone = true;
        try {
            SharedPreferences p = getPrefs();
            if (p != null && !p.getBoolean(KEY_TZ_DEFAULT_V1, false)) {
                Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
                Method setter = ec.getDeclaredMethod("setInlineTimeZones", boolean.class);
                setter.setAccessible(true);
                setter.invoke(null, Boolean.TRUE);
                p.edit().putBoolean(KEY_TZ_DEFAULT_V1, true).apply();
                Log.i(TAG, "Enabled inlineTimeZones by default");
            }
            Class<?> ec = Class.forName("com.exteragram.messenger.ExteraConfig");
            Method getter = ec.getDeclaredMethod("getInlineTimeZones");
            getter.setAccessible(true);
            Object on = getter.invoke(null);
            if (on instanceof Boolean && ((Boolean) on).booleanValue()) {
                Class<?> zp = Class.forName("com.exteragram.messenger.inline.InlineZonePlaces");
                Object inst = zp.getField("INSTANCE").get(null);
                Method prep = zp.getDeclaredMethod("prepare");
                prep.setAccessible(true);
                prep.invoke(inst);
            }
        } catch (Throwable t) {
            Log.w(TAG, "ensureTimeZonesDefault failed", t);
        }
    }

    public static int getDefaultProfileTab() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getInt(KEY_DEFAULT_PROFILE_TAB, TAB_PREF_DEFAULT) : TAB_PREF_DEFAULT;
    }

    public static void setDefaultProfileTab(int tabPref) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putInt(KEY_DEFAULT_PROFILE_TAB, tabPref).apply();
        }
    }

    public static String getDefaultProfileTabLabel() {
        int pref = getDefaultProfileTab();
        if (pref == TAB_PREF_MEDIA) {
            return "Медиа";
        }
        if (pref == TAB_PREF_COMMON_GROUPS) {
            return "Общие группы";
        }
        return "По умолчанию";
    }

    public static void showDefaultTabDialog(Activity activity, Runnable onChanged) {
        if (activity == null) {
            return;
        }
        final CharSequence[] items = {"По умолчанию", "Медиа", "Общие группы"};
        int current = getDefaultProfileTab();
        if (current < 0 || current >= items.length) {
            current = 0;
        }
        NfGramDialogUi.showRadioDialog(activity, "Вкладка профиля по умолчанию", items, current, new TabChoiceClick(onChanged));
    }

    private static final class TabChoiceClick implements NfGramDialogUi.IndexCallback {
        private final Runnable onChanged;

        TabChoiceClick(Runnable onChanged) {
            this.onChanged = onChanged;
        }

        @Override
        public void onSelected(int which) {
            setDefaultProfileTab(which);
            if (onChanged != null) {
                onChanged.run();
            }
        }
    }

    private static boolean ensureTabInit() {
        if (sTabInit) {
            return sProfSharedMedia != null && sSmlTabStrip != null;
        }
        sTabInit = true;
        try {
            Class<?> prof = Class.forName("org.telegram.ui.ProfileActivity");
            sProfSharedMedia = fieldAcc(prof, "sharedMediaLayout");
            Class<?> sml = Class.forName("org.telegram.ui.Components.SharedMediaLayout");
            sSmlTabStrip = fieldAcc(sml, "scrollSlidingTextTabStrip");
            sSmlMediaPages = fieldAcc(sml, "mediaPages");
            sSmlSwitchMode = sml.getDeclaredMethod("switchToCurrentSelectedMode", boolean.class);
            sSmlSwitchMode.setAccessible(true);
            Class<?> mpCls = Class.forName("org.telegram.ui.Components.SharedMediaLayout$MediaPage");
            sMpSelectedType = fieldAcc(mpCls, "selectedType");

            Class<?> stripCls = sSmlTabStrip.getType();
            sStripHasTab = findMethod(stripCls, "hasTab", int.class);
            sStripSetInitialTab = findMethod(stripCls, "setInitialTabId", int.class);
            sStripGetCurrentTab = findMethod(stripCls, "getCurrentTabId");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "tab init failed", t);
            return false;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        Class<?> c = cls;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Field fieldAcc(Class<?> cls, String name) throws NoSuchFieldException {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    public static void applyDefaultTab(Object profileActivity) {
        if (profileActivity == null || sAppliedTabProfiles.containsKey(profileActivity)) {
            return;
        }
        int pref = getDefaultProfileTab();
        if (pref == TAB_PREF_DEFAULT) {
            return;
        }
        int targetTab = pref == TAB_PREF_MEDIA ? SML_TAB_PHOTOVIDEO : SML_TAB_COMMON_GROUPS;
        if (!ensureTabInit()) {
            return;
        }
        try {
            Object sml = sProfSharedMedia.get(profileActivity);
            if (sml == null) {
                return;
            }
            Object strip = sSmlTabStrip.get(sml);
            if (strip == null || sStripHasTab == null || sStripSetInitialTab == null) {
                return;
            }
            boolean has = ((Boolean) sStripHasTab.invoke(strip, Integer.valueOf(targetTab))).booleanValue();
            if (!has) {
                return;
            }
            sAppliedTabProfiles.put(profileActivity, Boolean.TRUE);
            int cur = sStripGetCurrentTab != null ? ((Integer) sStripGetCurrentTab.invoke(strip)).intValue() : -1;
            if (cur == targetTab) {
                return;
            }
            sStripSetInitialTab.invoke(strip, Integer.valueOf(targetTab));
            Object[] pages = (Object[]) sSmlMediaPages.get(sml);
            if (pages != null && pages.length > 0 && pages[0] != null) {
                sMpSelectedType.setInt(pages[0], targetTab);
            }
            sSmlSwitchMode.invoke(sml, Boolean.FALSE);
        } catch (Throwable t) {
            Log.w(TAG, "applyDefaultTab failed", t);
        }
    }

    private static boolean ensureCounterInit(Object view) {
        if (sCounterInit) {
            return sAtdCtor != null && sPiGetCurrentTitle != null;
        }
        sCounterInit = true;
        try {
            Class<?> piCls = view.getClass();
            sPiGetCurrentTitle = piCls.getDeclaredMethod("getCurrentTitle");
            sPiGetCurrentTitle.setAccessible(true);
            sPiIndicatorRect = fieldAcc(piCls, "indicatorRect");
            sPiTextPaint = fieldAcc(piCls, "textPaint");

            Class<?> atdCls = Class.forName("org.telegram.ui.Components.AnimatedTextView$AnimatedTextDrawable");
            sAtdCtor = atdCls.getDeclaredConstructor(Context.class, boolean.class, boolean.class, boolean.class);
            sAtdCtor.setAccessible(true);
            Class<?> interpCls = Class.forName("org.telegram.ui.Components.CubicBezierInterpolator");
            sEaseOutQuint = interpCls.getField("EASE_OUT_QUINT").get(null);
            sAtdSetAnimProps = atdCls.getDeclaredMethod("setAnimationProperties", float.class, long.class, long.class, android.animation.TimeInterpolator.class);
            sAtdSetAnimProps.setAccessible(true);
            sAtdSetTextSize = atdCls.getDeclaredMethod("setTextSize", float.class);
            sAtdSetTextSize.setAccessible(true);
            sAtdSetTypeface = atdCls.getDeclaredMethod("setTypeface", Typeface.class);
            sAtdSetTypeface.setAccessible(true);
            sAtdSetTextColor = atdCls.getDeclaredMethod("setTextColor", int.class);
            sAtdSetTextColor.setAccessible(true);
            sAtdSetGravity = atdCls.getDeclaredMethod("setGravity", int.class);
            sAtdSetGravity.setAccessible(true);
            sAtdSetText2 = atdCls.getDeclaredMethod("setText", CharSequence.class, boolean.class);
            sAtdSetText2.setAccessible(true);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "counter init failed", t);
            return false;
        }
    }

    public static void drawAnimatedCounter(Object pagerIndicatorView, Canvas canvas) {
        if (pagerIndicatorView == null || canvas == null || !ensureCounterInit(pagerIndicatorView)) {
            return;
        }
        try {
            String title = (String) sPiGetCurrentTitle.invoke(pagerIndicatorView);
            RectF rect = (RectF) sPiIndicatorRect.get(pagerIndicatorView);
            TextPaint paint = (TextPaint) sPiTextPaint.get(pagerIndicatorView);
            if (title == null || rect == null || paint == null) {
                return;
            }
            View view = (View) pagerIndicatorView;
            CounterState st = sCounterStates.get(pagerIndicatorView);
            if (st == null) {
                Drawable d = (Drawable) sAtdCtor.newInstance(view.getContext(), Boolean.FALSE, Boolean.TRUE, Boolean.TRUE);
                d.setCallback(view);
                sAtdSetAnimProps.invoke(d, Float.valueOf(0.3f), Long.valueOf(0L), Long.valueOf(280L), sEaseOutQuint);
                sAtdSetTextSize.invoke(d, Float.valueOf(paint.getTextSize()));
                sAtdSetTypeface.invoke(d, paint.getTypeface());
                sAtdSetTextColor.invoke(d, Integer.valueOf(paint.getColor()));
                sAtdSetGravity.invoke(d, Integer.valueOf(Gravity.CENTER_HORIZONTAL));
                st = new CounterState(d);
                sCounterStates.put(pagerIndicatorView, st);
            }
            if (!title.equals(st.lastTitle)) {
                boolean animate = st.lastTitle != null;
                st.lastTitle = title;
                sAtdSetText2.invoke(st.drawable, title, Boolean.valueOf(animate));
            }
            int color = paint.getColor();
            int alpha = paint.getAlpha();
            sAtdSetTextColor.invoke(st.drawable, Integer.valueOf(NfGramProfileColorPalette.setAlphaComponent(color, alpha)));
            st.drawable.setBounds(
                    Math.round(rect.left),
                    Math.round(rect.top),
                    Math.round(rect.right),
                    Math.round(rect.bottom)
            );
            st.drawable.draw(canvas);
        } catch (Throwable t) {
            try {
                String title = (String) sPiGetCurrentTitle.invoke(pagerIndicatorView);
                RectF rect = (RectF) sPiIndicatorRect.get(pagerIndicatorView);
                TextPaint paint = (TextPaint) sPiTextPaint.get(pagerIndicatorView);
                if (title != null && rect != null && paint != null) {
                    float density = ((View) pagerIndicatorView).getResources().getDisplayMetrics().density;
                    canvas.drawText(title, rect.centerX() - paint.measureText(title) / 2f, rect.top + 18.5f * density, paint);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class CounterState {
        final Drawable drawable;
        String lastTitle;

        CounterState(Drawable drawable) {
            this.drawable = drawable;
        }
    }
}
