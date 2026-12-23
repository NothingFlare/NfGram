/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Lightweight ProfileActivity integration for NfGram 13.1.1 (classes9.dex):
 computes NfGramProfileColorPalette (15 OKLCH roles) and renders
 NfGramProfilePhotoFade smoothly on ProfileActivity$TopView without ThemeBind.

*/

package com.red.nfgram.chat;

import android.content.Context;
import android.graphics.Canvas;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

public final class NfGramProfileColor {
    private static final String TAG = "NfGramProfileColor";

    private static final WeakHashMap<Object, State> sStates = new WeakHashMap<Object, State>();

    private static volatile boolean sInitDone;
    private static Class<?> sProfileCls;
    private static Field sPeerColor;
    private static Field sTopView;
    private static Field sActionsView;
    private static Field sUserId;
    private static Field sChatId;
    private static Method sUpdateItemsUsername;
    private static Method sPeerGetBg1;
    private static Method sPeerGetBg2;
    private static Class<?> sThemeCls;
    private static Method sThemeIsDark;
    private static Method sThemeGetColor;
    private static int sKeyWindowBgGray = -1;

    private NfGramProfileColor() {}

    private static boolean ensureInit() {
        if (sInitDone) {
            return sProfileCls != null && sPeerColor != null && sTopView != null;
        }
        sInitDone = true;
        try {
            Class<?> prof = Class.forName("org.telegram.ui.ProfileActivity");
            sPeerColor = fieldAcc(prof, "peerColor");
            sTopView = fieldAcc(prof, "topView");
            sActionsView = fieldAcc(prof, "actionsView");
            sUserId = fieldAcc(prof, "userId");
            sChatId = fieldAcc(prof, "chatId");
            sUpdateItemsUsername = prof.getDeclaredMethod("updateItemsUsername");
            sUpdateItemsUsername.setAccessible(true);

            Class<?> pcCls = Class.forName("org.telegram.messenger.MessagesController$PeerColor");
            sPeerGetBg1 = pcCls.getDeclaredMethod("getBgColor1", boolean.class);
            sPeerGetBg1.setAccessible(true);
            sPeerGetBg2 = pcCls.getDeclaredMethod("getBgColor2", boolean.class);
            sPeerGetBg2.setAccessible(true);

            sThemeCls = Class.forName("org.telegram.ui.ActionBar.Theme");
            sThemeIsDark = sThemeCls.getDeclaredMethod("isCurrentThemeDark");
            sThemeIsDark.setAccessible(true);
            sThemeGetColor = sThemeCls.getDeclaredMethod("getColor", int.class);
            sThemeGetColor.setAccessible(true);
            Field fGray = sThemeCls.getDeclaredField("key_windowBackgroundGray");
            fGray.setAccessible(true);
            sKeyWindowBgGray = fGray.getInt(null);

            sProfileCls = prof;
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "init failed", t);
            return false;
        }
    }

    private static Field fieldAcc(Class<?> cls, String name) throws NoSuchFieldException {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static boolean isDark() {
        try {
            Object v = sThemeIsDark.invoke(null);
            return v instanceof Boolean && ((Boolean) v).booleanValue();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int windowBgGray(boolean dark) {
        if (sKeyWindowBgGray >= 0 && sThemeGetColor != null) {
            try {
                Object v = sThemeGetColor.invoke(null, Integer.valueOf(sKeyWindowBgGray));
                if (v instanceof Integer) {
                    return ((Integer) v).intValue();
                }
            } catch (Throwable ignored) {
            }
        }
        return dark ? 0xFF151B23 : 0xFFF0F2F5;
    }

    public static NfGramProfileColorPalette getLastPalette(Object profileActivity) {
        if (profileActivity == null) {
            return null;
        }
        State st = sStates.get(profileActivity);
        return st != null ? st.palette : null;
    }

    public static void onResumeTail(Object profileActivity) {
        if (profileActivity == null || !ensureInit()) {
            return;
        }
        try {
            sUpdateItemsUsername.invoke(profileActivity);
        } catch (Throwable t) {
            Log.e(TAG, "updateItemsUsername failed", t);
        }
        NfGramProfileEnhance.ensureTimeZonesDefault();
        NfGramProfileEnhance.applyDefaultTab(profileActivity);
        try {
            long uid = sUserId.getLong(profileActivity);
            long cid = sChatId.getLong(profileActivity);
            if (uid == 0L && cid == 0L) {
                hideFade(profileActivity);
                return;
            }
            Object peerColor = sPeerColor.get(profileActivity);
            if (peerColor == null) {
                hideFade(profileActivity);
                return;
            }
            boolean dark = isDark();
            int edge = ((Integer) sPeerGetBg1.invoke(peerColor, Boolean.valueOf(dark))).intValue();
            int center = ((Integer) sPeerGetBg2.invoke(peerColor, Boolean.valueOf(dark))).intValue();
            if (edge == 0) {
                hideFade(profileActivity);
                return;
            }
            if (center == 0) {
                center = edge;
            }
            ViewGroup topView = (ViewGroup) sTopView.get(profileActivity);
            if (topView == null) {
                return;
            }
            View actionsView = (View) sActionsView.get(profileActivity);
            State st = sStates.get(profileActivity);
            if (st == null) {
                st = new State();
                sStates.put(profileActivity, st);
            }
            if (st.palette == null || !st.palette.sameSource(edge, center)) {
                st.palette = new NfGramProfileColorPalette(edge, center);
            }
            int pageBg = windowBgGray(dark);
            int fadeColor = NfGramProfileColorPalette.blendARGB(
                    pageBg,
                    st.palette.colors[NfGramProfileColorPalette.ROLE_BACKGROUND],
                    dark ? 0.35f : 0.25f
            );
            if (st.fadeView == null || st.fadeView.getParent() != topView) {
                FadeView fv = new FadeView(topView.getContext());
                fv.setClickable(false);
                fv.setFocusable(false);
                fv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                );
                topView.addView(fv, 0, lp);
                st.fadeView = fv;
            }
            st.fadeView.setActionsView(actionsView);
            st.fadeView.update(fadeColor, 0.72f);
            st.fadeView.setVisibility(View.VISIBLE);
        } catch (Throwable t) {
            Log.e(TAG, "apply failed", t);
        }
    }

    private static void hideFade(Object profileActivity) {
        State st = sStates.get(profileActivity);
        if (st != null) {
            st.palette = null;
            if (st.fadeView != null) {
                st.fadeView.setVisibility(View.GONE);
            }
        }
    }

    private static final class State {
        NfGramProfileColorPalette palette;
        FadeView fadeView;
    }

    private static final class FadeView extends View {
        private final NfGramProfilePhotoFade fade = new NfGramProfilePhotoFade();
        private View actionsView;
        private int fadeColor;
        private float fadeAlpha;

        FadeView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        void setActionsView(View actionsView) {
            this.actionsView = actionsView;
        }

        void update(int color, float alpha) {
            if (this.fadeColor != color || this.fadeAlpha != alpha) {
                this.fadeColor = color;
                this.fadeAlpha = alpha;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || fadeAlpha <= 0f) {
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            int actionsH = 0;
            if (actionsView != null && actionsView.getVisibility() == View.VISIBLE) {
                actionsH = actionsView.getHeight();
            }
            if (actionsH <= 0) {
                actionsH = Math.round(52f * density);
            }
            fade.draw(canvas, w, h, actionsH, fadeColor, fadeAlpha, density);
        }
    }
}
