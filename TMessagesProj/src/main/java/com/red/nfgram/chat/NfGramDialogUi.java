/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Native Telegram / exteraGram dialog and theming bridge for NfGram 13.1.1
 (classes9.dex, zero lambdas, zero anonymous inner classes).
 Wraps org.telegram.ui.ActionBar.AlertDialog$Builder, PopupUtils, Theme,
 EditTextBoldCursor, and CheckBox2 via reflection so settings dialogs match
 the active dark/light exteraGram theme seamlessly.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class NfGramDialogUi {
    public static final int BUTTON_POSITIVE = -1;
    public static final int BUTTON_NEGATIVE = -2;
    public static final int BUTTON_NEUTRAL = -3;

    private NfGramDialogUi() {}

    public interface IndexCallback {
        void onSelected(int index);
    }

    public interface ButtonCallback {
        void onClick(Object dialog, int which);
    }

    public static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    public static boolean isDark() {
        try {
            Class<?> t = Class.forName("org.telegram.ui.ActionBar.Theme");
            return Boolean.TRUE.equals(t.getMethod("isCurrentThemeDark").invoke(null));
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static int themeKey(String keyName) {
        try {
            Class<?> t = Class.forName("org.telegram.ui.ActionBar.Theme");
            return t.getField(keyName).getInt(null);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public static int themeColor(String keyName, int fallback) {
        try {
            Class<?> t = Class.forName("org.telegram.ui.ActionBar.Theme");
            int key = t.getField(keyName).getInt(null);
            return ((Integer) t.getMethod("getColor", int.class).invoke(null, Integer.valueOf(key))).intValue();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static int drawableId(String name) {
        try {
            Class<?> r = Class.forName("org.telegram.messenger.R$drawable");
            return r.getField(name).getInt(null);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static Drawable getSelectorDrawable(boolean white) {
        try {
            Class<?> t = Class.forName("org.telegram.ui.ActionBar.Theme");
            int key = t.getField("key_listSelector").getInt(null);
            int color = ((Integer) t.getMethod("getColor", int.class).invoke(null, Integer.valueOf(key))).intValue();
            return (Drawable) t.getMethod("createSelectorDrawable", int.class, int.class).invoke(null, Integer.valueOf(color), Integer.valueOf(white ? 2 : 2));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Drawable createRoundSelectorDrawable(int color) {
        try {
            Class<?> t = Class.forName("org.telegram.ui.ActionBar.Theme");
            return (Drawable) t.getMethod("createSelectorDrawable", int.class, int.class).invoke(null, Integer.valueOf(color), Integer.valueOf(1));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int setAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }

    public static View createDivider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(themeColor("key_divider", isDark() ? 0x22FFFFFF : 0x1A000000));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        v.setLayoutParams(lp);
        return v;
    }

    public static ImageView createTintedIcon(Context ctx, String drawableName, int sizeDp, int tintColor, float rotationDeg) {
        ImageView iv = new ImageView(ctx);
        int id = drawableId(drawableName);
        if (id != 0) {
            iv.setImageResource(id);
            iv.setColorFilter(new PorterDuffColorFilter(tintColor, PorterDuff.Mode.MULTIPLY));
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setRotation(rotationDeg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp));
        iv.setLayoutParams(lp);
        return iv;
    }

    public static View createCheckWidget(Context ctx, boolean checked) {
        try {
            Class<?> cbCls = Class.forName("org.telegram.ui.Components.CheckBox2");
            Constructor<?> ctor = cbCls.getConstructor(Context.class, int.class);
            View cb = (View) ctor.newInstance(ctx, Integer.valueOf(21));
            int kBg = themeKey("key_dialogRoundCheckBox");
            int kBorder = themeKey("key_dialogRadioBackground");
            int kCheck = themeKey("key_dialogRoundCheckBoxCheck");
            if (kBg >= 0 && kBorder >= 0 && kCheck >= 0) {
                cbCls.getMethod("setColor", int.class, int.class, int.class)
                        .invoke(cb, Integer.valueOf(kBg), Integer.valueOf(kBorder), Integer.valueOf(kCheck));
            }
            cbCls.getMethod("setDrawUnchecked", boolean.class).invoke(cb, Boolean.TRUE);
            cbCls.getMethod("setDrawBackgroundAsArc", int.class).invoke(cb, Integer.valueOf(10));
            cbCls.getMethod("setChecked", boolean.class, boolean.class).invoke(cb, Boolean.valueOf(checked), Boolean.FALSE);
            cb.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 24f), dp(ctx, 24f)));
            return cb;
        } catch (Throwable ignored) {
            TextView tv = new TextView(ctx);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            updateFallbackCheck(ctx, tv, checked);
            tv.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 22f), dp(ctx, 22f)));
            return tv;
        }
    }

    public static void setCheckWidgetChecked(Context ctx, View cb, boolean checked, boolean animated) {
        if (cb == null) return;
        try {
            if ("org.telegram.ui.Components.CheckBox2".equals(cb.getClass().getName())) {
                cb.getClass().getMethod("setChecked", boolean.class, boolean.class)
                        .invoke(cb, Boolean.valueOf(checked), Boolean.valueOf(animated));
                return;
            }
        } catch (Throwable ignored) {}
        if (cb instanceof TextView) {
            updateFallbackCheck(ctx, (TextView) cb, checked);
        }
    }

    private static void updateFallbackCheck(Context ctx, TextView tv, boolean checked) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        int accent = themeColor("key_featuredStickers_addButton", 0xFF5294E2);
        if (checked) {
            gd.setColor(accent);
            tv.setText("✓");
            tv.setTextColor(0xFFFFFFFF);
        } else {
            gd.setColor(0x00000000);
            gd.setStroke(dp(ctx, 1.5f), themeColor("key_dialogRadioBackground", 0xFF8C9CAC));
            tv.setText("");
        }
        tv.setBackground(gd);
    }

    public static EditText createThemedEditText(Context ctx, String hint, String initialText) {
        EditText input;
        float d = ctx.getResources().getDisplayMetrics().density;
        try {
            Class<?> etCls = Class.forName("org.telegram.ui.Components.EditTextBoldCursor");
            input = (EditText) etCls.getConstructor(Context.class).newInstance(ctx);
            int textColor = themeColor("key_dialogTextBlack", isDark() ? 0xFFFFFFFF : 0xFF222222);
            int hintColor = themeColor("key_dialogTextHint", 0xFF8E959E);
            int lineNormal = themeColor("key_windowBackgroundWhiteInputField", isDark() ? 0xFF555E68 : 0xFFBDBDBD);
            int lineActive = themeColor("key_windowBackgroundWhiteInputFieldActivated", 0xFF5294E2);
            int lineError = themeColor("key_text_RedRegular", 0xFFE53935);
            input.setTextColor(textColor);
            input.setHintTextColor(hintColor);
            input.setBackground(null);
            etCls.getMethod("setLineColors", int.class, int.class, int.class)
                    .invoke(input, Integer.valueOf(lineNormal), Integer.valueOf(lineActive), Integer.valueOf(lineError));
            etCls.getMethod("setCursorColor", int.class).invoke(input, Integer.valueOf(lineActive));
            etCls.getMethod("setCursorSize", int.class).invoke(input, Integer.valueOf((int) (20f * d)));
            etCls.getMethod("setCursorWidth", float.class).invoke(input, Float.valueOf(1.5f));
        } catch (Throwable ignored) {
            input = new EditText(ctx);
            input.setTextColor(themeColor("key_dialogTextBlack", isDark() ? 0xFFFFFFFF : 0xFF222222));
            input.setHintTextColor(themeColor("key_dialogTextHint", 0xFF8E959E));
        }
        input.setSingleLine(true);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
        input.setHint(hint);
        if (!TextUtils.isEmpty(initialText)) {
            input.setText(initialText);
            input.setSelection(initialText.length());
        }
        return input;
    }

    public static void showRadioDialog(Activity act, String title, CharSequence[] items, int selected, IndexCallback cb) {
        if (act == null) return;
        try {
            Class<?> popupCls = Class.forName("com.exteragram.messenger.utils.ui.PopupUtils");
            Class<?> listenerCls = Class.forName("com.exteragram.messenger.utils.ui.PopupUtils$OnItemClickListener");
            Object listener = Proxy.newProxyInstance(
                    listenerCls.getClassLoader(),
                    new Class<?>[]{listenerCls},
                    new PopupIndexHandler(cb)
            );
            popupCls.getMethod("showDialog", CharSequence[].class, String.class, int.class, Context.class, listenerCls)
                    .invoke(null, items, title, Integer.valueOf(selected), act, listener);
            return;
        } catch (Throwable ignored) {}
        showItemsDialog(act, title, items, null, "Отмена", cb);
    }

    public static void showItemsDialog(Activity act, String title, CharSequence[] items, int[] icons, String negativeText, IndexCallback cb) {
        if (act == null) return;
        Object b = createBuilder(act);
        if (b == null) return;
        setTitle(b, title);
        try {
            if (icons != null && icons.length == items.length) {
                b.getClass().getMethod("setItems", CharSequence[].class, int[].class, DialogInterface.OnClickListener.class)
                        .invoke(b, items, icons, new DialogItemClick(cb));
            } else {
                b.getClass().getMethod("setItems", CharSequence[].class, DialogInterface.OnClickListener.class)
                        .invoke(b, items, new DialogItemClick(cb));
            }
        } catch (Throwable ignored) {}
        if (negativeText != null) {
            setNegativeButton(b, negativeText, null);
        }
        showBuilder(b);
    }

    public static Object createBuilder(Context ctx) {
        try {
            Class<?> cls = Class.forName("org.telegram.ui.ActionBar.AlertDialog$Builder");
            return cls.getConstructor(Context.class).newInstance(ctx);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void setTitle(Object builder, CharSequence title) {
        if (builder == null) return;
        try {
            builder.getClass().getMethod("setTitle", CharSequence.class).invoke(builder, title);
        } catch (Throwable ignored) {}
    }

    public static void setMessage(Object builder, CharSequence message) {
        if (builder == null) return;
        try {
            builder.getClass().getMethod("setMessage", CharSequence.class).invoke(builder, message);
        } catch (Throwable ignored) {}
    }

    public static void setView(Object builder, View view) {
        if (builder == null) return;
        try {
            builder.getClass().getMethod("setView", View.class).invoke(builder, view);
        } catch (Throwable ignored) {}
    }

    public static void setPositiveButton(Object builder, CharSequence text, ButtonCallback cb) {
        setButton(builder, "setPositiveButton", text, cb);
    }

    public static void setNegativeButton(Object builder, CharSequence text, ButtonCallback cb) {
        setButton(builder, "setNegativeButton", text, cb);
    }

    public static void setNeutralButton(Object builder, CharSequence text, ButtonCallback cb) {
        setButton(builder, "setNeutralButton", text, cb);
    }

    private static void setButton(Object builder, String methodName, CharSequence text, ButtonCallback cb) {
        if (builder == null) return;
        try {
            Class<?> listenerCls = Class.forName("org.telegram.ui.ActionBar.AlertDialog$OnButtonClickListener");
            Object proxy = cb == null ? null : Proxy.newProxyInstance(
                    listenerCls.getClassLoader(),
                    new Class<?>[]{listenerCls},
                    new ButtonClickHandler(cb)
            );
            builder.getClass().getMethod(methodName, CharSequence.class, listenerCls).invoke(builder, text, proxy);
        } catch (Throwable ignored) {}
    }

    public static void makeRed(Object builder, int buttonType) {
        if (builder == null) return;
        try {
            builder.getClass().getMethod("makeRed", int.class).invoke(builder, Integer.valueOf(buttonType));
        } catch (Throwable ignored) {}
    }

    public static Object create(Object builder) {
        if (builder == null) return null;
        try {
            return builder.getClass().getMethod("create").invoke(builder);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object showBuilder(Object builder) {
        if (builder == null) return null;
        try {
            return builder.getClass().getMethod("show").invoke(builder);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void showDialog(Object dialog) {
        if (dialog == null) return;
        try {
            dialog.getClass().getMethod("show").invoke(dialog);
        } catch (Throwable ignored) {}
    }

    public static void setCancelable(Object dialog, boolean cancelable) {
        if (dialog == null) return;
        try {
            dialog.getClass().getMethod("setCancelable", boolean.class).invoke(dialog, Boolean.valueOf(cancelable));
            dialog.getClass().getMethod("setCanceledOnTouchOutside", boolean.class).invoke(dialog, Boolean.valueOf(cancelable));
        } catch (Throwable ignored) {}
    }

    public static void dismiss(Object dialog) {
        if (dialog == null) return;
        try {
            boolean showing = Boolean.TRUE.equals(dialog.getClass().getMethod("isShowing").invoke(dialog));
            if (showing) {
                dialog.getClass().getMethod("dismiss").invoke(dialog);
            }
        } catch (Throwable ignored) {}
    }

    public static void attachPressHighlight(View v, float radiusDp) {
        if (v == null) return;
        v.setOnTouchListener(new GlassPressTouch(radiusDp));
    }

    private static final class GlassPressTouch implements View.OnTouchListener {
        private final float radiusDp;

        GlassPressTouch(float radiusDp) {
            this.radiusDp = radiusDp;
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90L).start();
                if (Build.VERSION.SDK_INT >= 23) {
                    GradientDrawable hl = new GradientDrawable();
                    hl.setColor(isDark() ? 0x1EFFFFFF : 0x12000000);
                    hl.setCornerRadius(dp(v.getContext(), radiusDp));
                    v.setForeground(hl);
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(140L).start();
                if (Build.VERSION.SDK_INT >= 23) {
                    v.setForeground(null);
                }
            }
            return false;
        }
    }

    private static final class PopupIndexHandler implements InvocationHandler {
        private final IndexCallback cb;

        PopupIndexHandler(IndexCallback cb) {
            this.cb = cb;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("onClick".equals(method.getName()) && cb != null && args != null && args.length >= 1 && args[0] instanceof Integer) {
                cb.onSelected(((Integer) args[0]).intValue());
            }
            return null;
        }
    }

    private static final class DialogItemClick implements DialogInterface.OnClickListener {
        private final IndexCallback cb;

        DialogItemClick(IndexCallback cb) {
            this.cb = cb;
        }

        @Override
        public void onClick(DialogInterface dialog, int which) {
            if (cb != null) {
                cb.onSelected(which);
            }
        }
    }

    private static final class ButtonClickHandler implements InvocationHandler {
        private final ButtonCallback cb;

        ButtonClickHandler(ButtonCallback cb) {
            this.cb = cb;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("onClick".equals(method.getName()) && cb != null && args != null && args.length >= 2) {
                int which = args[1] instanceof Integer ? ((Integer) args[1]).intValue() : 0;
                cb.onClick(args[0], which);
            }
            return null;
        }
    }
}
