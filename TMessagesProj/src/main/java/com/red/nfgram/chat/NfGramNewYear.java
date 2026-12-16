/*
 * Copyright (C) 2026 NothingFlare
 *
 * Licensed under GNU GPLv3.
 */

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Random;

public class NfGramNewYear {
    private static final String PREFS_NAME = "nfgram_newyear";
    private static final String KEY_SNOW = "snow_enabled";
    private static final String KEY_CUSTOM_TITLE_ON = "custom_title_enabled";
    private static final String KEY_CUSTOM_TITLE = "custom_title_text";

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
    private static final int ID_SNOW = 20;

    private static final Handler uiHandler = new Handler(Looper.getMainLooper());
    private static final Runnable syncRunnable = new SyncTask();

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

    // Called from LocaleUtils.getActionBarTitle(int)
    public static String resolveActionBarTitle() {
        scheduleSyncOverlays();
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

            if (!isExteraSubmenu) {
                int ayuIcon = 0x7f08036c;
                Object ayuBtn = asButton3.invoke(null, ID_AYU_PREFS, ayuIcon, "Настройки AyuGram");
                setColorfulIcon.invoke(ayuBtn, ayuIcon, 0xFF9570FF);
                items.add(ayuBtn);

                int exteraIcon = 0x7f08036b;
                Object exteraBtn = asButton3.invoke(null, ID_EXTERA_PREFS, exteraIcon, "Настройки exteraGram");
                setColorfulIcon.invoke(exteraBtn, exteraIcon, 0xFFE83030);
                items.add(exteraBtn);

                Object snowCheck = asCheck.invoke(null, ID_SNOW, "Снег");
                setChecked.invoke(snowCheck, isSnowEnabled());
                items.add(snowCheck);
            } else {
                addPrefRow(items, asButton3, ID_GENERAL, "msg_media", "General");
                addPrefRow(items, asButton3, ID_APPEARANCE, "msg_theme", "Appearance");
                addPrefRow(items, asButton3, ID_CHATS, "msg_discussion", "SearchAllChatsShort");
                addPrefRow(items, asButton3, ID_PLUGINS, "msg_plugins", "Plugins");
                addPrefRow(items, asButton3, ID_OTHER, "msg_fave", "LocalOther");
            }

            items.add(asHeader.invoke(null, getLocaleString("Links", "Links")));
            int chIcon = getDrawableId("msg_channel");
            String chTitle = getLocaleString("ProfileChannel", "Channel");
            String chSub = isExteraSubmenu ? "exteraGram" : "lighthouse_top";
            items.add(asButton4.invoke(null, ID_CHANNEL, chIcon, chTitle, chSub));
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
            } else if (id == ID_SNOW) {
                boolean next = !isSnowEnabled();
                setSnowEnabled(next);
                updateCheckItem(fragment, item, next);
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
}
