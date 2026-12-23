/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Ported cleanly to NfGram 13.1.1 (classes9.dex, zero lambdas / inner classes):
 long-press attachButton (camera + 4 recent photos + All Media) and
 long-press emojiButton (5 recent stickers + Stickers) without blur overhead.

*/

package com.red.nfgram.chat;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class NfGramQuickMenus {
    private static final String TAG = "NfGramQuickMenus";
    private static final int MAX_PHOTOS = 4;
    private static final int MAX_STICKERS = 5;
    private static final int TYPE_IMAGE = 0;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final WeakHashMap<Object, AttachState> sAttached = new WeakHashMap<Object, AttachState>();

    private static volatile PopupWindow sActivePopup;
    private static volatile LinearLayout sActiveBar;
    private static volatile View sActiveAnchor;
    private static volatile View sHoveredTile;
    private static volatile boolean sDragMoved;
    private static volatile float sDownRawX;
    private static volatile float sDownRawY;
    private static final WeakHashMap<View, Runnable> sTileActions = new WeakHashMap<View, Runnable>();
    private static volatile boolean sInitDone;

    private static Class<?> sEnterViewCls;
    private static Field sEvAttachBtn;
    private static Field sEvEmojiBtn;
    private static Field sEvParentFragment;
    private static Field sEvCurrentAccount;
    private static Method sEvCheckChannelRights;
    private static Method sEvGetFieldText;

    private static Method sChatGetDialogId;
    private static Method sChatOpenAttachMenu;
    private static Method sChatGetReplyQuote;
    private static Field sChatReplyingMsg;

    private static Class<?> sThemeCls;
    private static Method sThemeGetColor;
    private static Method sThemeIsDark;

    private static Class<?> sAccountInstanceCls;
    private static Method sAccountGetInstance;
    private static Class<?> sSendHelperCls;
    private static Method sSendGetInstance;
    private static Method sSendSticker;
    private static Method sPrepareSendingPhoto;
    private static Method sPrepareSendingDoc;

    private static Class<?> sMdcCls;
    private static Method sMdcGetInstance;
    private static Method sMdcGetRecentStickers;
    private static Method sMdcLoadRecents;

    private static Class<?> sMcCls;
    private static Field sMcAllPhotosAlbum;
    private static Field sAlbumPhotos;
    private static Field sPeImageId;
    private static Field sPePath;
    private static Field sPeOrientation;

    private static Class<?> sBivCls;
    private static java.lang.reflect.Constructor<?> sBivCtor;
    private static Method sBivSetAspectFit;
    private static Method sBivSetRoundRadius;
    private static Method sBivGetReceiver;
    private static Method sImgLocGetForDoc;
    private static Method sImgLocGetForThumb;
    private static Method sFlGetClosestPhoto;
    private static Field sDocThumbs;
    private static Method sIrSetImage9;

    private NfGramQuickMenus() {}

    private static boolean ensureInit() {
        if (sInitDone) {
            return sEnterViewCls != null && sEvAttachBtn != null;
        }
        sInitDone = true;
        try {
            Class<?> ev = Class.forName("org.telegram.ui.Components.ChatActivityEnterView");
            sEvAttachBtn = fieldAcc(ev, "attachButton");
            sEvEmojiBtn = fieldAcc(ev, "emojiButton");
            sEvParentFragment = fieldAcc(ev, "parentFragment");
            sEvCurrentAccount = fieldAcc(ev, "currentAccount");
            sEvCheckChannelRights = ev.getDeclaredMethod("checkChannelRights");
            sEvCheckChannelRights.setAccessible(true);
            try {
                sEvGetFieldText = ev.getDeclaredMethod("getFieldText");
                sEvGetFieldText.setAccessible(true);
            } catch (Throwable ignored) {
            }

            Class<?> chatCls = Class.forName("org.telegram.ui.ChatActivity");
            sChatGetDialogId = chatCls.getDeclaredMethod("getDialogId");
            sChatGetDialogId.setAccessible(true);
            try {
                sChatOpenAttachMenu = chatCls.getDeclaredMethod("openAttachMenu");
                sChatOpenAttachMenu.setAccessible(true);
            } catch (Throwable ignored) {
            }
            try {
                sChatGetReplyQuote = chatCls.getDeclaredMethod("getReplyQuote");
                sChatGetReplyQuote.setAccessible(true);
            } catch (Throwable ignored) {
            }
            try {
                sChatReplyingMsg = fieldAcc(chatCls, "replyingMessageObject");
            } catch (Throwable ignored) {
            }

            sThemeCls = Class.forName("org.telegram.ui.ActionBar.Theme");
            sThemeGetColor = sThemeCls.getDeclaredMethod("getColor", int.class);
            sThemeGetColor.setAccessible(true);
            sThemeIsDark = sThemeCls.getDeclaredMethod("isCurrentThemeDark");
            sThemeIsDark.setAccessible(true);

            sAccountInstanceCls = Class.forName("org.telegram.messenger.AccountInstance");
            sAccountGetInstance = sAccountInstanceCls.getDeclaredMethod("getInstance", int.class);
            sAccountGetInstance.setAccessible(true);

            sSendHelperCls = Class.forName("org.telegram.messenger.SendMessagesHelper");
            sSendGetInstance = sSendHelperCls.getDeclaredMethod("getInstance", int.class);
            sSendGetInstance.setAccessible(true);
            Method[] smMethods = sSendHelperCls.getDeclaredMethods();
            for (int i = 0; i < smMethods.length; i++) {
                Method m = smMethods[i];
                String n = m.getName();
                Class<?>[] pt = m.getParameterTypes();
                if ("sendSticker".equals(n) && pt.length == 17 && pt[1] == String.class && pt[2] == long.class) {
                    m.setAccessible(true);
                    sSendSticker = m;
                } else if ("prepareSendingPhoto".equals(n) && pt.length == 17 && pt[1] == String.class && pt[3] == long.class) {
                    m.setAccessible(true);
                    sPrepareSendingPhoto = m;
                } else if ("prepareSendingDocument".equals(n) && sPrepareSendingDoc == null && pt.length >= 10 && pt[0] == sAccountInstanceCls && pt[1] == String.class) {
                    m.setAccessible(true);
                    sPrepareSendingDoc = m;
                }
            }

            sMdcCls = Class.forName("org.telegram.messenger.MediaDataController");
            sMdcGetInstance = sMdcCls.getDeclaredMethod("getInstance", int.class);
            sMdcGetInstance.setAccessible(true);
            sMdcGetRecentStickers = sMdcCls.getDeclaredMethod("getRecentStickersNoCopy", int.class);
            sMdcGetRecentStickers.setAccessible(true);
            sMdcLoadRecents = sMdcCls.getDeclaredMethod("loadRecents", int.class, boolean.class, boolean.class, boolean.class);
            sMdcLoadRecents.setAccessible(true);

            sMcCls = Class.forName("org.telegram.messenger.MediaController");
            try {
                sMcAllPhotosAlbum = fieldAcc(sMcCls, "allPhotosAlbumEntry");
                Class<?> albumCls = Class.forName("org.telegram.messenger.MediaController$AlbumEntry");
                sAlbumPhotos = fieldAcc(albumCls, "photos");
                Class<?> peCls = Class.forName("org.telegram.messenger.MediaController$PhotoEntry");
                sPeImageId = fieldAcc(peCls, "imageId");
                sPePath = fieldAcc(peCls, "path");
                sPeOrientation = fieldAcc(peCls, "orientation");
            } catch (Throwable ignored) {
            }

            try {
                sBivCls = Class.forName("org.telegram.ui.Components.BackupImageView");
                sBivCtor = sBivCls.getDeclaredConstructor(Context.class);
                sBivCtor.setAccessible(true);
                sBivSetAspectFit = sBivCls.getDeclaredMethod("setAspectFit", boolean.class);
                sBivSetAspectFit.setAccessible(true);
                sBivSetRoundRadius = sBivCls.getDeclaredMethod("setRoundRadius", int.class);
                sBivSetRoundRadius.setAccessible(true);
                sBivGetReceiver = sBivCls.getDeclaredMethod("getImageReceiver");
                sBivGetReceiver.setAccessible(true);

                Class<?> docCls = Class.forName("org.telegram.tgnet.TLRPC$Document");
                sDocThumbs = fieldAcc(docCls, "thumbs");
                Class<?> psCls = Class.forName("org.telegram.tgnet.TLRPC$PhotoSize");
                Class<?> ilCls = Class.forName("org.telegram.messenger.ImageLocation");
                sImgLocGetForDoc = ilCls.getDeclaredMethod("getForDocument", docCls);
                sImgLocGetForDoc.setAccessible(true);
                sImgLocGetForThumb = ilCls.getDeclaredMethod("getForDocument", psCls, docCls);
                sImgLocGetForThumb.setAccessible(true);
                Class<?> flCls = Class.forName("org.telegram.messenger.FileLoader");
                sFlGetClosestPhoto = flCls.getDeclaredMethod("getClosestPhotoSizeWithSize", ArrayList.class, int.class);
                sFlGetClosestPhoto.setAccessible(true);
                Class<?> irCls = Class.forName("org.telegram.messenger.ImageReceiver");
                sIrSetImage9 = irCls.getDeclaredMethod(
                        "setImage",
                        ilCls, String.class, ilCls, String.class,
                        Drawable.class, long.class, String.class, Object.class, int.class
                );
                sIrSetImage9.setAccessible(true);
            } catch (Throwable t) {
                Log.w(TAG, "BackupImageView init partial", t);
            }

            sEnterViewCls = ev;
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

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static boolean isDark() {
        try {
            Object v = sThemeIsDark.invoke(null);
            return v instanceof Boolean && ((Boolean) v).booleanValue();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int themeColor(String keyName, int fallback) {
        try {
            Field f = sThemeCls.getDeclaredField(keyName);
            f.setAccessible(true);
            int key = f.getInt(null);
            Object v = sThemeGetColor.invoke(null, Integer.valueOf(key));
            if (v instanceof Integer) {
                return ((Integer) v).intValue();
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    public static void onSetDialogIdHook(Object enterView) {
        if (enterView == null || !ensureInit()) {
            return;
        }
        try {
            sEvCheckChannelRights.invoke(enterView);
        } catch (Throwable t) {
            Log.e(TAG, "checkChannelRights failed", t);
        }
        try {
            View attachBtn = (View) sEvAttachBtn.get(enterView);
            View emojiBtn = (View) sEvEmojiBtn.get(enterView);
            if (attachBtn == null && emojiBtn == null) {
                return;
            }
            AttachState st = sAttached.get(enterView);
            if (st == null) {
                st = new AttachState();
                sAttached.put(enterView, st);
            }
            if (attachBtn != null && st.attachView != attachBtn) {
                st.attachView = attachBtn;
                attachBtn.setLongClickable(true);
                attachBtn.setOnLongClickListener(new MenuLongClick(enterView, attachBtn, true));
                attachBtn.setOnTouchListener(new MenuDragTouch(attachBtn));
            }
            if (emojiBtn != null && st.emojiView != emojiBtn) {
                st.emojiView = emojiBtn;
                emojiBtn.setLongClickable(true);
                emojiBtn.setOnLongClickListener(new MenuLongClick(enterView, emojiBtn, false));
                emojiBtn.setOnTouchListener(new MenuDragTouch(emojiBtn));
            }
        } catch (Throwable t) {
            Log.e(TAG, "attach failed", t);
        }
    }

    private static void dismissActive() {
        PopupWindow p = sActivePopup;
        sActivePopup = null;
        clearHoveredTile();
        sActiveBar = null;
        sActiveAnchor = null;
        sDragMoved = false;
        if (p != null) {
            try {
                if (p.isShowing()) {
                    p.dismiss();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void clearHoveredTile() {
        View prev = sHoveredTile;
        sHoveredTile = null;
        if (prev != null) {
            try {
                prev.animate().cancel();
                prev.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(110L).start();
                prev.setElevation(0f);
                if (Build.VERSION.SDK_INT >= 23) {
                    prev.setForeground(null);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void setHoveredTile(View tile) {
        if (tile == sHoveredTile) {
            return;
        }
        clearHoveredTile();
        sHoveredTile = tile;
        if (tile != null) {
            Context ctx = tile.getContext();
            try {
                tile.animate().cancel();
                tile.animate()
                        .scaleX(1.15f)
                        .scaleY(1.15f)
                        .translationY(-dp(ctx, 7f))
                        .setDuration(140L)
                        .setInterpolator(new OvershootInterpolator(1.6f))
                        .start();
                tile.setElevation(dp(ctx, 8f));
                if (Build.VERSION.SDK_INT >= 23) {
                    GradientDrawable fg = new GradientDrawable();
                    fg.setColor(isDark() ? 0x28FFFFFF : 0x201E88E5);
                    fg.setCornerRadius(dp(ctx, 14f));
                    int strokeCol = themeColor("key_windowBackgroundWhiteBlueText4", isDark() ? 0xFF64B5F6 : 0xFF1E88E5);
                    fg.setStroke(dp(ctx, 2f), strokeCol);
                    tile.setForeground(fg);
                }
                tile.performHapticFeedback(Build.VERSION.SDK_INT >= 21 ? HapticFeedbackConstants.CLOCK_TICK : HapticFeedbackConstants.KEYBOARD_TAP);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void collectActionTiles(View root, ArrayList<View> out) {
        if (root == null) return;
        if (sTileActions.containsKey(root)) {
            out.add(root);
            return;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectActionTiles(vg.getChildAt(i), out);
            }
        }
    }

    private static View hitTestTile(View bar, float rawX, float rawY) {
        if (bar == null) return null;
        ArrayList<View> tiles = new ArrayList<View>();
        collectActionTiles(bar, tiles);
        int slop = dp(bar.getContext(), 6f);
        int[] loc = new int[2];
        for (int i = 0; i < tiles.size(); i++) {
            View t = tiles.get(i);
            if (t.getVisibility() != View.VISIBLE || t.getWidth() == 0 || t.getHeight() == 0) continue;
            t.getLocationOnScreen(loc);
            if (rawX >= loc[0] - slop && rawX <= loc[0] + t.getWidth() + slop
                    && rawY >= loc[1] - slop - dp(bar.getContext(), 18f) && rawY <= loc[1] + t.getHeight() + slop + dp(bar.getContext(), 28f)) {
                return t;
            }
        }
        return null;
    }

    private static void animateTileCascade(ArrayList<View> tiles, boolean reverse) {
        for (int i = 0; i < tiles.size(); i++) {
            View t = tiles.get(i);
            int order = reverse ? (tiles.size() - 1 - i) : i;
            t.setAlpha(0f);
            t.setScaleX(0.58f);
            t.setScaleY(0.58f);
            t.setTranslationY(dp(t.getContext(), 14f));
            t.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setStartDelay(order * 28L)
                    .setDuration(220L)
                    .setInterpolator(new OvershootInterpolator(1.3f))
                    .start();
        }
    }

    private static LinearLayout createBarContainer(Context ctx) {
        boolean dark = isDark();
        int baseBg = themeColor("key_actionBarDefaultSubmenuBackground", dark ? 0xFF1F2733 : 0xFFFFFFFF);
        int bgCol = NfGramProfileColorPalette.setAlphaComponent(baseBg, dark ? 0xE8 : 0xF2);
        int borderCol = dark ? 0x33FFFFFF : 0x1A000000;
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        int p = dp(ctx, 8f);
        bar.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgCol);
        bg.setCornerRadius(dp(ctx, 20f));
        bg.setStroke(Math.max(1, dp(ctx, 1f)), borderCol);
        bar.setBackground(bg);
        bar.setElevation(dp(ctx, 12f));
        return bar;
    }

    private static void showBarPopup(View anchor, LinearLayout bar, boolean alignLeft) {
        dismissActive();
        Context ctx = anchor.getContext();
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        bar.measure(
                View.MeasureSpec.makeMeasureSpec(screenW - dp(ctx, 24f), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int bw = bar.getMeasuredWidth();
        int bh = bar.getMeasuredHeight();

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int margin = dp(ctx, 12f);
        int x;
        if (alignLeft) {
            x = loc[0];
        } else {
            x = loc[0] + anchor.getWidth() - bw;
        }
        if (x < margin) {
            x = margin;
        }
        if (x + bw > screenW - margin) {
            x = Math.max(margin, screenW - margin - bw);
        }
        int y = loc[1] - bh - dp(ctx, 10f);
        if (y < dp(ctx, 32f)) {
            y = loc[1] + anchor.getHeight() + dp(ctx, 8f);
        }

        PopupWindow pw = new PopupWindow(bar, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setOutsideTouchable(true);
        pw.setClippingEnabled(false);
        pw.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        pw.setElevation(dp(ctx, 12f));
        pw.setOnDismissListener(new ClearActiveOnDismiss(pw));
        sActivePopup = pw;
        sActiveBar = bar;
        sActiveAnchor = anchor;
        sDragMoved = false;

        bar.setPivotX(alignLeft ? dp(ctx, 24f) : Math.max(dp(ctx, 24f), bw - dp(ctx, 24f)));
        bar.setPivotY(bh);
        bar.setScaleX(0.82f);
        bar.setScaleY(0.82f);
        bar.setAlpha(0f);
        bar.setTranslationY(dp(ctx, 8f));
        try {
            pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y);
            bar.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(190L)
                    .setInterpolator(new OvershootInterpolator(1.2f))
                    .start();
            ArrayList<View> tiles = new ArrayList<View>();
            collectActionTiles(bar, tiles);
            animateTileCascade(tiles, !alignLeft);
        } catch (Throwable t) {
            Log.e(TAG, "showAtLocation failed", t);
            sActivePopup = null;
            sActiveBar = null;
            sActiveAnchor = null;
        }
    }

    private static View createActionChip(Context ctx, String label, int iconResId, View.OnClickListener click) {
        boolean dark = isDark();
        int fg = themeColor("key_windowBackgroundWhiteBlueText4", dark ? 0xFF64B5F6 : 0xFF1E88E5);
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.VERTICAL);
        chip.setGravity(Gravity.CENTER);
        int size = dp(ctx, 54f);
        chip.setMinimumWidth(size);
        chip.setPadding(dp(ctx, 8f), dp(ctx, 6f), dp(ctx, 8f), dp(ctx, 6f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(NfGramProfileColorPalette.setAlphaComponent(fg, 0x1A));
        bg.setCornerRadius(dp(ctx, 14f));
        chip.setBackground(bg);

        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setColorFilter(fg);
        if (iconResId != 0) {
            iv.setImageResource(iconResId);
        }
        chip.addView(iv, new LinearLayout.LayoutParams(dp(ctx, 22f), dp(ctx, 22f)));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(ctx, 2f);
        chip.addView(tv, tlp);

        chip.setClickable(true);
        chip.setOnClickListener(click);
        return chip;
    }

    private static int resDrawable(Context ctx, String name, int fallback) {
        int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        return id != 0 ? id : fallback;
    }

    private static void showAttachMenu(Object enterView, View anchor) {
        Context ctx = anchor.getContext();
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int tileSize = Math.min(dp(ctx, 54f), Math.max(dp(ctx, 42f), (screenW - dp(ctx, 84f)) / 6));
        int gap = dp(ctx, 6f);
        LinearLayout bar = createBarContainer(ctx);

        // Tile 0: Camera
        FrameLayout camTile = new FrameLayout(ctx);
        GradientDrawable camBg = new GradientDrawable();
        camBg.setColor(isDark() ? 0xFF2D3A4B : 0xFFE6ECF2);
        camBg.setCornerRadius(dp(ctx, 14f));
        camTile.setBackground(camBg);
        camTile.setClipToOutline(true);

        ImageView camThumbView = new ImageView(ctx);
        camThumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        camTile.addView(camThumbView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View camDim = new View(ctx);
        camDim.setBackgroundColor(0x44000000);
        camTile.addView(camDim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView camIcon = new ImageView(ctx);
        camIcon.setImageResource(resDrawable(ctx, "camera", android.R.drawable.ic_menu_camera));
        camIcon.setColorFilter(Color.WHITE);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(ctx, 24f), dp(ctx, 24f), Gravity.CENTER);
        camTile.addView(camIcon, iconLp);
        View.OnClickListener camClick = new OpenAttachClick(enterView, anchor);
        camTile.setOnClickListener(camClick);
        sTileActions.put(camTile, new ClickAction(camClick, camTile));
        bar.addView(camTile, new LinearLayout.LayoutParams(tileSize, tileSize));

        // Slots 1..4: Recent photos container
        LinearLayout photoRow = new LinearLayout(ctx);
        photoRow.setOrientation(LinearLayout.HORIZONTAL);
        photoRow.setGravity(Gravity.CENTER_VERTICAL);
        photoRow.setClipChildren(false);
        photoRow.setClipToPadding(false);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bar.addView(photoRow, prLp);

        // All media button
        View.OnClickListener allClick = new OpenFullClick(anchor);
        View allBtn = createActionChip(ctx, "Медиа", resDrawable(ctx, "msg_photos", android.R.drawable.ic_menu_gallery), allClick);
        sTileActions.put(allBtn, new ClickAction(allClick, allBtn));
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, tileSize);
        allLp.leftMargin = gap;
        bar.addView(allBtn, allLp);

        // Message export (PNG) button
        View.OnClickListener pngClick = new OpenExportClick(enterView);
        View pngBtn = createActionChip(ctx, "PNG", resDrawable(ctx, "msg_share", android.R.drawable.ic_menu_save), pngClick);
        sTileActions.put(pngBtn, new ClickAction(pngClick, pngBtn));
        LinearLayout.LayoutParams pngLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, tileSize);
        pngLp.leftMargin = gap;
        bar.addView(pngBtn, pngLp);

        showBarPopup(anchor, bar, true);
        PopupWindow shownPw = sActivePopup;

        // Async load camera thumb + 4 recent photos
        IO.execute(new LoadPhotosTask(ctx.getApplicationContext(), enterView, anchor, shownPw, camThumbView, photoRow, bar, tileSize, gap));
    }

    private static void showStickersMenu(Object enterView, View anchor, boolean retried) {
        try {
            int account = sEvCurrentAccount.getInt(enterView);
            Object mdc = sMdcGetInstance.invoke(null, Integer.valueOf(account));
            @SuppressWarnings("unchecked")
            List<Object> recents = (List<Object>) sMdcGetRecentStickers.invoke(mdc, Integer.valueOf(TYPE_IMAGE));
            if (recents == null || recents.isEmpty()) {
                if (!retried) {
                    sMdcLoadRecents.invoke(mdc, Integer.valueOf(TYPE_IMAGE), Boolean.FALSE, Boolean.TRUE, Boolean.FALSE);
                    MAIN.postDelayed(new RetryStickersRunnable(enterView, anchor), 350L);
                    return;
                }
            }
            Context ctx = anchor.getContext();
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int tileSize = Math.min(dp(ctx, 54f), Math.max(dp(ctx, 42f), (screenW - dp(ctx, 84f)) / 6));
            int gap = dp(ctx, 6f);
            LinearLayout bar = createBarContainer(ctx);

            int count = recents != null ? Math.min(MAX_STICKERS, recents.size()) : 0;
            for (int i = 0; i < count; i++) {
                Object doc = recents.get(i);
                View tile = createStickerTile(ctx, enterView, doc, tileSize);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileSize, tileSize);
                if (i > 0) {
                    lp.leftMargin = gap;
                }
                bar.addView(tile, lp);
            }
            View.OnClickListener fullClick = new OpenFullClick(anchor);
            View fullBtn = createActionChip(ctx, "Стикеры", resDrawable(ctx, "msg_sticker", android.R.drawable.ic_menu_edit), fullClick);
            sTileActions.put(fullBtn, new ClickAction(fullClick, fullBtn));
            LinearLayout.LayoutParams fullLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, tileSize);
            if (count > 0) {
                fullLp.leftMargin = gap;
            }
            bar.addView(fullBtn, fullLp);

            showBarPopup(anchor, bar, false);
        } catch (Throwable t) {
            Log.e(TAG, "showStickersMenu failed", t);
        }
    }

    private static View createStickerTile(Context ctx, Object enterView, Object doc, int tileSize) {
        FrameLayout wrap = new FrameLayout(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isDark() ? 0x18FFFFFF : 0x10000000);
        bg.setCornerRadius(dp(ctx, 14f));
        wrap.setBackground(bg);
        int pad = dp(ctx, 3f);
        wrap.setPadding(pad, pad, pad, pad);

        if (sBivCtor != null && sImgLocGetForDoc != null && sIrSetImage9 != null) {
            try {
                View biv = (View) sBivCtor.newInstance(ctx);
                sBivSetAspectFit.invoke(biv, Boolean.TRUE);
                Object ir = sBivGetReceiver.invoke(biv);
                Object thumb = null;
                if (sDocThumbs != null && sFlGetClosestPhoto != null) {
                    ArrayList<?> thumbs = (ArrayList<?>) sDocThumbs.get(doc);
                    if (thumbs != null) {
                        thumb = sFlGetClosestPhoto.invoke(null, thumbs, Integer.valueOf(90));
                    }
                }
                Object loc = thumb != null ? sImgLocGetForThumb.invoke(null, thumb, doc) : sImgLocGetForDoc.invoke(null, doc);
                Object thumbLoc = thumb != null ? sImgLocGetForThumb.invoke(null, thumb, doc) : null;
                sIrSetImage9.invoke(ir, loc, "66_66", thumbLoc, null, null, Long.valueOf(0L), "webp", "recent", Integer.valueOf(1));
                wrap.addView(biv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            } catch (Throwable t) {
                Log.w(TAG, "sticker thumb failed", t);
            }
        }
        View.OnClickListener sc = new SendStickerClick(enterView, doc);
        wrap.setOnClickListener(sc);
        sTileActions.put(wrap, new ClickAction(sc, wrap));
        return wrap;
    }

    private static void sendStickerNow(Object enterView, Object doc) {
        dismissActive();
        if (sSendSticker == null || doc == null) {
            return;
        }
        try {
            Object chat = sEvParentFragment.get(enterView);
            if (chat == null) {
                return;
            }
            int account = sEvCurrentAccount.getInt(enterView);
            long dialogId = ((Long) sChatGetDialogId.invoke(chat)).longValue();
            Object replyMsg = sChatReplyingMsg != null ? sChatReplyingMsg.get(chat) : null;
            Object replyQuote = sChatGetReplyQuote != null ? sChatGetReplyQuote.invoke(chat) : null;
            Object helper = sSendGetInstance.invoke(null, Integer.valueOf(account));
            // sendSticker(doc, parent, dialogId, replyMsg, replyTop, storyItem, replyQuote, animData, notify, scheduleDate, scheduleRepeat, hasEffect, effectParams, args, replyMonoforum, starsCount, suggestionParams)
            sSendSticker.invoke(helper,
                    doc, "recent", Long.valueOf(dialogId),
                    replyMsg, null, null, replyQuote, null,
                    Boolean.TRUE, Integer.valueOf(0), Integer.valueOf(0),
                    Boolean.FALSE, null, null,
                    Long.valueOf(0L), Long.valueOf(0L), null);
        } catch (Throwable t) {
            Log.e(TAG, "sendStickerNow failed", t);
        }
    }

    private static void sendPhotoNow(Object enterView, PhotoItem item) {
        dismissActive();
        if (sPrepareSendingPhoto == null || item == null) {
            return;
        }
        try {
            Object chat = sEvParentFragment.get(enterView);
            if (chat == null) {
                return;
            }
            int account = sEvCurrentAccount.getInt(enterView);
            long dialogId = ((Long) sChatGetDialogId.invoke(chat)).longValue();
            Object replyMsg = sChatReplyingMsg != null ? sChatReplyingMsg.get(chat) : null;
            Object replyQuote = sChatGetReplyQuote != null ? sChatGetReplyQuote.invoke(chat) : null;
            CharSequence caption = null;
            if (sEvGetFieldText != null) {
                Object raw = sEvGetFieldText.invoke(enterView);
                if (raw instanceof CharSequence && ((CharSequence) raw).length() > 0) {
                    caption = (CharSequence) raw;
                }
            }
            Object acctInst = sAccountGetInstance.invoke(null, Integer.valueOf(account));
            Object helper = sSendGetInstance.invoke(null, Integer.valueOf(account));
            sPrepareSendingPhoto.invoke(helper,
                    acctInst, item.path, null, Long.valueOf(dialogId),
                    replyMsg, null, replyQuote, caption,
                    null, null, null, Integer.valueOf(0), null,
                    Boolean.TRUE, Integer.valueOf(0), Integer.valueOf(0), null);
        } catch (Throwable t) {
            Log.e(TAG, "sendPhotoNow failed", t);
        }
    }

    private static void showPhotoPreview(View anchor, Object enterView, PhotoItem item) {
        dismissActive();
        Context ctx = anchor.getContext();
        boolean dark = isDark();
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 12f);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(themeColor("key_dialogBackground", dark ? 0xFF1F2733 : 0xFFFFFFFF));
        bg.setCornerRadius(dp(ctx, 18f));
        bg.setStroke(Math.max(1, dp(ctx, 0.75f)), dark ? 0x22FFFFFF : 0x16000000);
        card.setBackground(bg);
        card.setElevation(dp(ctx, 12f));

        ImageView preview = new ImageView(ctx);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (item.thumb != null) {
            preview.setImageBitmap(item.thumb);
        }
        GradientDrawable clipBg = new GradientDrawable();
        clipBg.setColor(dark ? 0xFF151B23 : 0xFFEAECEF);
        clipBg.setCornerRadius(dp(ctx, 12f));
        preview.setBackground(clipBg);
        preview.setClipToOutline(true);
        card.addView(preview, new LinearLayout.LayoutParams(dp(ctx, 220f), dp(ctx, 220f)));

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = dp(ctx, 10f);

        TextView cancelBtn = new TextView(ctx);
        cancelBtn.setText("Отмена");
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        cancelBtn.setTextColor(themeColor("key_windowBackgroundWhiteGrayText", dark ? 0xFF9AA5B1 : 0xFF6B7785));
        cancelBtn.setPadding(dp(ctx, 12f), dp(ctx, 8f), dp(ctx, 12f), dp(ctx, 8f));
        cancelBtn.setOnClickListener(new DismissClick());
        btnRow.addView(cancelBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int accent = themeColor("key_windowBackgroundWhiteBlueText4", dark ? 0xFF64B5F6 : 0xFF1E88E5);
        TextView sendBtn = new TextView(ctx);
        sendBtn.setText("Отправить");
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        sendBtn.setTextColor(Color.WHITE);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(accent);
        sbBg.setCornerRadius(dp(ctx, 12f));
        sendBtn.setBackground(sbBg);
        sendBtn.setPadding(dp(ctx, 14f), dp(ctx, 8f), dp(ctx, 14f), dp(ctx, 8f));
        sendBtn.setOnClickListener(new SendPhotoConfirmClick(enterView, item));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        sbLp.leftMargin = dp(ctx, 8f);
        btnRow.addView(sendBtn, sbLp);

        card.addView(btnRow, brLp);

        PopupWindow pw = new PopupWindow(card, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setOutsideTouchable(true);
        pw.setElevation(dp(ctx, 12f));
        pw.setOnDismissListener(new ClearActiveOnDismiss(pw));
        sActivePopup = pw;
        try {
            pw.showAtLocation(anchor, Gravity.CENTER, 0, 0);
        } catch (Throwable t) {
            sActivePopup = null;
        }
    }

    private static Bitmap decodeThumb(Context ctx, long imageId, String path, int targetPx) {
        if (Build.VERSION.SDK_INT >= 29 && imageId > 0L) {
            try {
                Uri itemUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageId);
                return ctx.getContentResolver().loadThumbnail(itemUri, new Size(targetPx, targetPx), null);
            } catch (Throwable ignored) {
            }
        }
        if (TextUtils.isEmpty(path)) {
            return null;
        }
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int maxDim = Math.max(opts.outWidth, opts.outHeight);
            int sample = 1;
            while (maxDim / (sample * 2) >= targetPx) {
                sample *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class AttachState {
        View attachView;
        View emojiView;
    }

    private static final class PhotoItem {
        final long imageId;
        final String path;
        final int orientation;
        Bitmap thumb;

        PhotoItem(long imageId, String path, int orientation) {
            this.imageId = imageId;
            this.path = path;
            this.orientation = orientation;
        }
    }

    private static final class MenuLongClick implements View.OnLongClickListener {
        private final Object enterView;
        private final View anchor;
        private final boolean isAttach;

        MenuLongClick(Object enterView, View anchor, boolean isAttach) {
            this.enterView = enterView;
            this.anchor = anchor;
            this.isAttach = isAttach;
        }

        @Override
        public boolean onLongClick(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (isAttach) {
                showAttachMenu(enterView, anchor);
            } else {
                showStickersMenu(enterView, anchor, false);
            }
            return true;
        }
    }

    private static final class OpenFullClick implements View.OnClickListener {
        private final View anchor;

        OpenFullClick(View anchor) {
            this.anchor = anchor;
        }

        @Override
        public void onClick(View v) {
            dismissActive();
            anchor.performClick();
        }
    }

    private static final class OpenExportClick implements View.OnClickListener {
        private final Object enterView;

        OpenExportClick(Object enterView) {
            this.enterView = enterView;
        }

        @Override
        public void onClick(View v) {
            dismissActive();
            try {
                Object chat = sEvParentFragment.get(enterView);
                if (chat != null) {
                    NfGramMessageExport.openForChat(chat);
                }
            } catch (Throwable t) {
                Log.e(TAG, "openExport failed", t);
            }
        }
    }

    private static final class OpenAttachClick implements View.OnClickListener {
        private final Object enterView;
        private final View anchor;

        OpenAttachClick(Object enterView, View anchor) {
            this.enterView = enterView;
            this.anchor = anchor;
        }

        @Override
        public void onClick(View v) {
            dismissActive();
            try {
                Object chat = sEvParentFragment.get(enterView);
                if (chat != null && sChatOpenAttachMenu != null) {
                    sChatOpenAttachMenu.invoke(chat);
                    return;
                }
            } catch (Throwable ignored) {
            }
            anchor.performClick();
        }
    }

    private static final class SendStickerClick implements View.OnClickListener {
        private final Object enterView;
        private final Object doc;

        SendStickerClick(Object enterView, Object doc) {
            this.enterView = enterView;
            this.doc = doc;
        }

        @Override
        public void onClick(View v) {
            sendStickerNow(enterView, doc);
        }
    }

    private static final class PhotoTileClick implements View.OnClickListener {
        private final View anchor;
        private final Object enterView;
        private final PhotoItem item;

        PhotoTileClick(View anchor, Object enterView, PhotoItem item) {
            this.anchor = anchor;
            this.enterView = enterView;
            this.item = item;
        }

        @Override
        public void onClick(View v) {
            showPhotoPreview(anchor, enterView, item);
        }
    }

    private static final class SendPhotoConfirmClick implements View.OnClickListener {
        private final Object enterView;
        private final PhotoItem item;

        SendPhotoConfirmClick(Object enterView, PhotoItem item) {
            this.enterView = enterView;
            this.item = item;
        }

        @Override
        public void onClick(View v) {
            sendPhotoNow(enterView, item);
        }
    }

    private static final class DismissClick implements View.OnClickListener {
        @Override
        public void onClick(View v) {
            dismissActive();
        }
    }

    private static final class ClickAction implements Runnable {
        private final View.OnClickListener listener;
        private final View view;

        ClickAction(View.OnClickListener listener, View view) {
            this.listener = listener;
            this.view = view;
        }

        @Override
        public void run() {
            if (listener != null) {
                listener.onClick(view);
            }
        }
    }

    private static final class SendPhotoDirectAction implements Runnable {
        private final Object enterView;
        private final PhotoItem item;

        SendPhotoDirectAction(Object enterView, PhotoItem item) {
            this.enterView = enterView;
            this.item = item;
        }

        @Override
        public void run() {
            sendPhotoNow(enterView, item);
        }
    }

    private static final class MenuDragTouch implements View.OnTouchListener {
        private final View anchor;
        private final int slop;

        MenuDragTouch(View anchor) {
            this.anchor = anchor;
            this.slop = ViewConfiguration.get(anchor.getContext()).getScaledTouchSlop();
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                sDownRawX = event.getRawX();
                sDownRawY = event.getRawY();
                sDragMoved = false;
                return false;
            }
            if (sActivePopup == null || !sActivePopup.isShowing() || sActiveAnchor != anchor || sActiveBar == null) {
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                float dx = event.getRawX() - sDownRawX;
                float dy = event.getRawY() - sDownRawY;
                if (dx * dx + dy * dy > slop * slop) {
                    sDragMoved = true;
                }
                if (sDragMoved) {
                    setHoveredTile(hitTestTile(sActiveBar, event.getRawX(), event.getRawY()));
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                View target = sDragMoved ? sHoveredTile : null;
                Runnable act = target != null ? sTileActions.get(target) : null;
                clearHoveredTile();
                if (act != null) {
                    anchor.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    act.run();
                    return true;
                }
                return false;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                clearHoveredTile();
                return false;
            }
            return false;
        }
    }

    private static final class ClearActiveOnDismiss implements PopupWindow.OnDismissListener {
        private final PopupWindow pw;

        ClearActiveOnDismiss(PopupWindow pw) {
            this.pw = pw;
        }

        @Override
        public void onDismiss() {
            if (sActivePopup == pw) {
                clearHoveredTile();
                sActivePopup = null;
                sActiveBar = null;
                sActiveAnchor = null;
                sDragMoved = false;
            }
        }
    }

    private static final class RetryStickersRunnable implements Runnable {
        private final Object enterView;
        private final View anchor;

        RetryStickersRunnable(Object enterView, View anchor) {
            this.enterView = enterView;
            this.anchor = anchor;
        }

        @Override
        public void run() {
            showStickersMenu(enterView, anchor, true);
        }
    }

    private static final class LoadPhotosTask implements Runnable {
        private final Context appCtx;
        private final Object enterView;
        private final View anchor;
        private final PopupWindow popup;
        private final ImageView camThumbView;
        private final LinearLayout photoRow;
        private final View bar;
        private final int tileSize;
        private final int gap;

        LoadPhotosTask(Context appCtx, Object enterView, View anchor, PopupWindow popup, ImageView camThumbView, LinearLayout photoRow, View bar, int tileSize, int gap) {
            this.appCtx = appCtx;
            this.enterView = enterView;
            this.anchor = anchor;
            this.popup = popup;
            this.camThumbView = camThumbView;
            this.photoRow = photoRow;
            this.bar = bar;
            this.tileSize = tileSize;
            this.gap = gap;
        }

        @Override
        public void run() {
            Bitmap camBmp = null;
            try {
                File f = new File(appCtx.getFilesDir(), "cthumb.jpg");
                if (f.exists() && f.length() > 0L) {
                    camBmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                }
            } catch (Throwable ignored) {
            }

            ArrayList<PhotoItem> items = new ArrayList<PhotoItem>();
            // Prefer Telegram's already-loaded gallery cache
            if (sMcAllPhotosAlbum != null && sAlbumPhotos != null) {
                try {
                    Object album = sMcAllPhotosAlbum.get(null);
                    if (album != null) {
                        @SuppressWarnings("unchecked")
                        List<Object> photos = (List<Object>) sAlbumPhotos.get(album);
                        if (photos != null) {
                            int n = Math.min(MAX_PHOTOS, photos.size());
                            for (int i = 0; i < n; i++) {
                                Object pe = photos.get(i);
                                if (pe == null) continue;
                                long id = sPeImageId.getInt(pe);
                                String path = (String) sPePath.get(pe);
                                int orient = sPeOrientation.getInt(pe);
                                if (!TextUtils.isEmpty(path)) {
                                    items.add(new PhotoItem(id, path, orient));
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (items.isEmpty()) {
                Cursor c = null;
                try {
                    String[] proj = {
                            MediaStore.Images.Media._ID,
                            MediaStore.Images.Media.DATA,
                            MediaStore.Images.Media.ORIENTATION
                    };
                    String sort = (Build.VERSION.SDK_INT > 28 ? MediaStore.Images.Media.DATE_MODIFIED : MediaStore.Images.Media.DATE_TAKEN) + " DESC";
                    ContentResolver cr = appCtx.getContentResolver();
                    Uri uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    if (Build.VERSION.SDK_INT >= 30) {
                        Bundle args = new Bundle();
                        args.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort);
                        args.putString(ContentResolver.QUERY_ARG_SQL_LIMIT, String.valueOf(MAX_PHOTOS * 2));
                        c = cr.query(uri, proj, args, null);
                    } else {
                        c = cr.query(uri, proj, null, null, sort);
                    }
                    while (c != null && items.size() < MAX_PHOTOS && c.moveToNext()) {
                        long id = c.getLong(0);
                        String path = c.getString(1);
                        int orient = c.getInt(2);
                        if (!TextUtils.isEmpty(path)) {
                            items.add(new PhotoItem(id, path, orient));
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "MediaStore query failed", t);
                } finally {
                    if (c != null) {
                        try {
                            c.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }

            int px = Math.max(128, tileSize * 2);
            for (int i = 0; i < items.size(); i++) {
                PhotoItem pi = items.get(i);
                pi.thumb = decodeThumb(appCtx, pi.imageId, pi.path, px);
            }

            MAIN.post(new ApplyPhotosUiTask(anchor, popup, camThumbView, camBmp, photoRow, bar, enterView, items, tileSize, gap));
        }
    }

    private static final class ApplyPhotosUiTask implements Runnable {
        private final View anchor;
        private final PopupWindow popup;
        private final ImageView camThumbView;
        private final Bitmap camBmp;
        private final LinearLayout photoRow;
        private final View bar;
        private final Object enterView;
        private final ArrayList<PhotoItem> items;
        private final int tileSize;
        private final int gap;

        ApplyPhotosUiTask(View anchor, PopupWindow popup, ImageView camThumbView, Bitmap camBmp, LinearLayout photoRow, View bar, Object enterView, ArrayList<PhotoItem> items, int tileSize, int gap) {
            this.anchor = anchor;
            this.popup = popup;
            this.camThumbView = camThumbView;
            this.camBmp = camBmp;
            this.photoRow = photoRow;
            this.bar = bar;
            this.enterView = enterView;
            this.items = items;
            this.tileSize = tileSize;
            this.gap = gap;
        }

        @Override
        public void run() {
            if (popup != sActivePopup || popup == null || !popup.isShowing()) {
                return;
            }
            if (camBmp != null && camThumbView != null) {
                camThumbView.setImageBitmap(camBmp);
            }
            if (photoRow == null || items.isEmpty()) {
                return;
            }
            Context ctx = photoRow.getContext();
            photoRow.removeAllViews();
            ArrayList<View> addedTiles = new ArrayList<View>();
            for (int i = 0; i < items.size(); i++) {
                PhotoItem pi = items.get(i);
                ImageView iv = new ImageView(ctx);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(isDark() ? 0xFF2B3544 : 0xFFE5E9EE);
                bg.setCornerRadius(dp(ctx, 14f));
                iv.setBackground(bg);
                iv.setClipToOutline(true);
                if (pi.thumb != null) {
                    iv.setImageBitmap(pi.thumb);
                }
                iv.setOnClickListener(new PhotoTileClick(anchor, enterView, pi));
                // Drag-and-release sends immediately without lifting finger twice
                sTileActions.put(iv, new SendPhotoDirectAction(enterView, pi));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileSize, tileSize);
                lp.leftMargin = gap;
                photoRow.addView(iv, lp);
                addedTiles.add(iv);
            }
            animateTileCascade(addedTiles, false);
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            bar.measure(
                    View.MeasureSpec.makeMeasureSpec(screenW - dp(ctx, 24f), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            );
            int bw = bar.getMeasuredWidth();
            int bh = bar.getMeasuredHeight();
            int[] loc = new int[2];
            anchor.getLocationOnScreen(loc);
            int margin = dp(ctx, 12f);
            int x = loc[0];
            if (x < margin) x = margin;
            if (x + bw > screenW - margin) x = Math.max(margin, screenW - margin - bw);
            int y = loc[1] - bh - dp(ctx, 10f);
            if (y < dp(ctx, 32f)) y = loc[1] + anchor.getHeight() + dp(ctx, 8f);
            try {
                popup.update(x, y, bw, bh);
            } catch (Throwable ignored) {
                bar.requestLayout();
            }
        }
    }
}
