/*
 * Copyright (C) 2026 NothingFlare
 *
 * Licensed under GNU GPLv3.
 */

package com.red.nfgram.chat;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Icon;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.WeakHashMap;

public class NfGramCustomIcon {
    private static final String CUSTOM_ICON_ID = "nfgram_custom_photo";
    private static final String CUSTOM_ICON_TITLE = "Своё фото";
    private static final String FILE_NAME = "nfgram_custom_icon.png";
    private static final String TILE_TAG = "nfgram_custom_icon_tile";
    private static final int ICON_SIZE_PX = 512;

    private static final Handler uiHandler = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Object, Boolean> attachedActivities = new WeakHashMap<Object, Boolean>();
    private static final Runnable attachTask = new AttachTask(0);

    private static Object sentinelIcon = null;
    private static Bitmap cachedBitmap = null;
    private static boolean bitmapLoaded = false;

    public static void scheduleAttach() {
        uiHandler.removeCallbacks(attachTask);
        uiHandler.post(new AttachTask(0));
    }

    private static Context getAppContext() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            Object ctx = al.getField("applicationContext").get(null);
            if (ctx instanceof Context) {
                return (Context) ctx;
            }
        } catch (Throwable ignored) {}
        return null;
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

    private static Object getTopFragment(Activity la) {
        if (la == null) return null;
        try {
            Field f = findField(la.getClass(), "actionBarLayout");
            Object layout = f != null ? f.get(la) : la.getClass().getMethod("getActionBarLayout").invoke(la);
            if (layout != null) {
                return layout.getClass().getMethod("getLastFragment").invoke(layout);
            }
        } catch (Throwable ignored) {}
        return null;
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

    private static int getThemeColor(String keyField, int fallback) {
        try {
            Class<?> themeCls = Class.forName("org.telegram.ui.ActionBar.Theme");
            int key = themeCls.getField(keyField).getInt(null);
            return ((Integer) themeCls.getMethod("getColor", int.class).invoke(null, key)).intValue();
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static String getAppName() {
        try {
            Class<?> lc = Class.forName("org.telegram.messenger.LocaleController");
            Class<?> rStr = Class.forName("org.telegram.messenger.R$string");
            int resId = rStr.getField("AppName").getInt(null);
            String s = (String) lc.getMethod("getString", int.class).invoke(null, resId);
            if (!TextUtils.isEmpty(s)) {
                return s;
            }
        } catch (Throwable ignored) {}
        return "NfGram";
    }

    private static File getIconFile(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    static Bitmap getCustomBitmap(Context ctx) {
        if (!bitmapLoaded && ctx != null) {
            bitmapLoaded = true;
            File f = getIconFile(ctx);
            if (f.exists() && f.length() > 0) {
                FileInputStream fis = null;
                try {
                    fis = new FileInputStream(f);
                    cachedBitmap = BitmapFactory.decodeStream(fis);
                } catch (Throwable ignored) {
                    cachedBitmap = null;
                } finally {
                    if (fis != null) {
                        try { fis.close(); } catch (Throwable ignored) {}
                    }
                }
            }
        }
        return cachedBitmap;
    }

    private static Object getSentinelIcon() {
        if (sentinelIcon != null) {
            return sentinelIcon;
        }
        try {
            Class<?> ctrlCls = Class.forName("com.exteragram.messenger.appicons.AppIconController");
            Object def = ctrlCls.getMethod("getDefaultIcon").invoke(null);
            int bg = 0xFF232B34;
            boolean bgIsColor = true;
            int fg = 0;
            int mono = 0;
            String comp = "com.exteragram.messenger.DefaultIcon";
            if (def != null) {
                Field bgF = findField(def.getClass(), "background");
                Field bgCF = findField(def.getClass(), "backgroundIsColor");
                Field fgF = findField(def.getClass(), "foreground");
                Field mF = findField(def.getClass(), "monochrome");
                Field compF = findField(def.getClass(), "component");
                if (bgF != null) bg = bgF.getInt(def);
                if (bgCF != null) bgIsColor = bgCF.getBoolean(def);
                if (fgF != null) fg = fgF.getInt(def);
                if (mF != null) mono = mF.getInt(def);
                if (compF != null) {
                    Object c = compF.get(def);
                    if (c instanceof String && !TextUtils.isEmpty((String) c)) {
                        comp = (String) c;
                    }
                }
            }
            Class<?> iconCls = Class.forName("com.exteragram.messenger.appicons.AppIcon");
            Method of = iconCls.getMethod(
                "of",
                String.class, String.class, String.class, int.class,
                String.class, int.class, String.class, int.class,
                String.class, String.class, int.class, boolean.class,
                int.class, int.class
            );
            sentinelIcon = of.invoke(
                null,
                CUSTOM_ICON_ID, comp, null, Integer.valueOf(0),
                CUSTOM_ICON_TITLE, Integer.valueOf(0), null, Integer.valueOf(0xFF2ECC71),
                null, null, Integer.valueOf(bg), Boolean.valueOf(bgIsColor),
                Integer.valueOf(fg), Integer.valueOf(mono)
            );
        } catch (Throwable ignored) {}
        return sentinelIcon;
    }

    private static boolean isCustomAppIcon(Object obj) {
        if (obj == null) return false;
        if (obj == sentinelIcon) return true;
        try {
            Field idF = findField(obj.getClass(), "id");
            if (idF != null) {
                Object id = idF.get(obj);
                return CUSTOM_ICON_ID.equals(id);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean attachToFragment(Object frag) {
        if (frag == null || !"com.exteragram.messenger.appicons.ui.AppIconsActivity".equals(frag.getClass().getName())) {
            return false;
        }
        if (attachedActivities.containsKey(frag)) {
            return true;
        }
        try {
            Field lvField = findField(frag.getClass(), "listView");
            if (lvField == null) return false;
            Object lvObj = lvField.get(frag);
            if (!(lvObj instanceof ViewGroup)) return false;
            ViewGroup listView = (ViewGroup) lvObj;

            // Restore setDrawSelection(false) that our hook replaced in AppIconsActivity.createView
            try {
                listView.getClass().getMethod("setDrawSelection", boolean.class).invoke(listView, Boolean.FALSE);
            } catch (Throwable ignored) {}

            Field adField = findField(listView.getClass(), "adapter");
            if (adField == null) return false;
            Object adapter = adField.get(listView);
            if (adapter == null) return false;

            // 1. Wrap UniversalAdapter.fillItems to prepend custom "+" icon item at index 0
            Field fillField = findField(adapter.getClass(), "fillItems");
            if (fillField != null) {
                Object origFill = fillField.get(adapter);
                if (origFill != null && !Proxy.isProxyClass(origFill.getClass())) {
                    Class<?> cb2Cls = Class.forName("org.telegram.messenger.Utilities$Callback2");
                    Object wrappedFill = Proxy.newProxyInstance(
                        cb2Cls.getClassLoader(),
                        new Class<?>[]{cb2Cls},
                        new FillItemsProxy(origFill, listView)
                    );
                    fillField.set(adapter, wrappedFill);
                }
            }

            // 2. Wrap RecyclerListView click listeners so tapping slot #0 opens gallery / shortcut menu
            Field clickField = findField(listView.getClass(), "onItemClickListener");
            if (clickField != null) {
                Object origClick = clickField.get(listView);
                if (origClick != null && !Proxy.isProxyClass(origClick.getClass())) {
                    Class<?> cls = Class.forName("org.telegram.ui.Components.RecyclerListView$OnItemClickListener");
                    Object wrapped = Proxy.newProxyInstance(
                        cls.getClassLoader(),
                        new Class<?>[]{cls},
                        new ItemClickProxy(origClick, frag)
                    );
                    clickField.set(listView, wrapped);
                }
            }
            Field clickExtField = findField(listView.getClass(), "onItemClickListenerExtended");
            if (clickExtField != null) {
                Object origExt = clickExtField.get(listView);
                if (origExt != null && !Proxy.isProxyClass(origExt.getClass())) {
                    Class<?> cls = Class.forName("org.telegram.ui.Components.RecyclerListView$OnItemClickListenerExtended");
                    Object wrapped = Proxy.newProxyInstance(
                        cls.getClassLoader(),
                        new Class<?>[]{cls},
                        new ItemClickProxy(origExt, frag)
                    );
                    clickExtField.set(listView, wrapped);
                }
            }

            // 3. Observe RecyclerView child attachments to swap previewView <-> CustomIconTileView
            try {
                Class<?> attachCls = Class.forName("androidx.recyclerview.widget.RecyclerView$OnChildAttachStateChangeListener");
                Object listener = Proxy.newProxyInstance(
                    attachCls.getClassLoader(),
                    new Class<?>[]{attachCls},
                    new ChildAttachProxy()
                );
                listView.getClass().getMethod("addOnChildAttachStateChangeListener", attachCls).invoke(listView, listener);
            } catch (Throwable ignored) {}

            attachedActivities.put(frag, Boolean.TRUE);

            // Trigger immediate refill so "+" tile appears as item #0 right away
            adapter.getClass().getMethod("update", boolean.class).invoke(adapter, Boolean.FALSE);
            listView.post(new RefreshCellsTask(listView));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void decorateCell(View cell) {
        if (cell == null || !"com.exteragram.messenger.appicons.ui.components.AppIconCell".equals(cell.getClass().getName())) {
            return;
        }
        try {
            Field iconF = findField(cell.getClass(), "icon");
            Field containerF = findField(cell.getClass(), "previewContainer");
            Field previewF = findField(cell.getClass(), "previewView");
            Field titleF = findField(cell.getClass(), "titleView");
            if (iconF == null || containerF == null) return;
            Object icon = iconF.get(cell);
            Object containerObj = containerF.get(cell);
            if (!(containerObj instanceof ViewGroup)) return;
            ViewGroup container = (ViewGroup) containerObj;
            View preview = previewF != null && previewF.get(cell) instanceof View ? (View) previewF.get(cell) : null;
            View existing = container.findViewWithTag(TILE_TAG);

            if (isCustomAppIcon(icon)) {
                if (preview != null) {
                    preview.setVisibility(View.INVISIBLE);
                }
                CustomIconTileView tile;
                if (existing instanceof CustomIconTileView) {
                    tile = (CustomIconTileView) existing;
                } else {
                    tile = new CustomIconTileView(cell.getContext());
                    tile.setTag(TILE_TAG);
                    container.addView(tile, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                }
                tile.setVisibility(View.VISIBLE);
                tile.bringToFront();
                tile.invalidate();
                if (titleF != null) {
                    Object tv = titleF.get(cell);
                    if (tv instanceof TextView) {
                        ((TextView) tv).setText(CUSTOM_ICON_TITLE);
                    }
                }
            } else {
                if (existing != null) {
                    existing.setVisibility(View.GONE);
                }
                if (preview != null && preview.getVisibility() != View.VISIBLE) {
                    preview.setVisibility(View.VISIBLE);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void refreshAttachedCells(ViewGroup listView) {
        if (listView == null) return;
        int n = listView.getChildCount();
        for (int i = 0; i < n; i++) {
            decorateCell(listView.getChildAt(i));
        }
    }

    private static void onPlusTileClicked(Object frag) {
        Activity la = getLaunchActivity();
        if (la == null || frag == null) return;
        Bitmap existing = getCustomBitmap(la);
        if (existing == null) {
            openGalleryPicker(frag);
            return;
        }
        try {
            CharSequence[] opts = new CharSequence[]{
                "Добавить ярлык на рабочий стол",
                "Выбрать другое фото",
                "Удалить фото"
            };
            Class<?> popupCls = Class.forName("com.exteragram.messenger.utils.ui.PopupUtils");
            Class<?> listenerCls = Class.forName("com.exteragram.messenger.utils.ui.PopupUtils$OnItemClickListener");
            Object listener = Proxy.newProxyInstance(
                listenerCls.getClassLoader(),
                new Class<?>[]{listenerCls},
                new CustomMenuHandler(la, frag)
            );
            Method showDialog = popupCls.getMethod(
                "showDialog",
                CharSequence[].class,
                String.class,
                int.class,
                Context.class,
                listenerCls
            );
            showDialog.invoke(null, opts, CUSTOM_ICON_TITLE, -1, la, listener);
        } catch (Throwable ignored) {
            openGalleryPicker(frag);
        }
    }

    private static void openGalleryPicker(Object frag) {
        try {
            Class<?> pickerCls = Class.forName("org.telegram.ui.PhotoAlbumPickerActivity");
            Class<?> chatCls = Class.forName("org.telegram.ui.ChatActivity");
            int selectType = 2; // SELECT_TYPE_AVATAR fallback
            try {
                selectType = pickerCls.getField("SELECT_TYPE_AVATAR").getInt(null);
            } catch (Throwable ignored) {}

            Constructor<?> ctor = pickerCls.getConstructor(int.class, boolean.class, boolean.class, chatCls);
            Object picker = ctor.newInstance(Integer.valueOf(selectType), Boolean.FALSE, Boolean.FALSE, null);
            try {
                pickerCls.getMethod("setMaxSelectedPhotos", int.class, boolean.class).invoke(picker, Integer.valueOf(1), Boolean.FALSE);
            } catch (Throwable ignored) {}

            Class<?> delCls = Class.forName("org.telegram.ui.PhotoAlbumPickerActivity$PhotoAlbumPickerActivityDelegate");
            Object del = Proxy.newProxyInstance(
                delCls.getClassLoader(),
                new Class<?>[]{delCls},
                new PhotoPickerDelegate(frag)
            );
            pickerCls.getMethod("setDelegate", delCls).invoke(picker, del);

            Class<?> baseFragCls = Class.forName("org.telegram.ui.ActionBar.BaseFragment");
            frag.getClass().getMethod("presentFragment", baseFragCls).invoke(frag, picker);
        } catch (Throwable t) {
            Activity la = getLaunchActivity();
            if (la != null) {
                Toast.makeText(la, "Не удалось открыть галерею: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private static void handlePickedPhotos(Object appIconsFrag, ArrayList<?> photos) {
        Activity la = getLaunchActivity();
        if (la == null || photos == null || photos.isEmpty()) return;
        Object info = photos.get(0);
        if (info == null) return;
        try {
            String path = readStringField(info, "path");
            if (TextUtils.isEmpty(path)) path = readStringField(info, "imagePath");
            if (TextUtils.isEmpty(path)) path = readStringField(info, "thumbPath");
            Uri uri = null;
            Field uriF = findField(info.getClass(), "uri");
            if (uriF != null) {
                Object u = uriF.get(info);
                if (u instanceof Uri) uri = (Uri) u;
            }
            Bitmap cropped = loadAndCropSquare(la, path, uri);
            if (cropped == null) {
                Toast.makeText(la, "Не удалось загрузить фото", Toast.LENGTH_SHORT).show();
                return;
            }
            saveCustomBitmap(la, cropped);
            refreshFragmentCells(appIconsFrag);
            pinShortcut(la, cropped);
        } catch (Throwable t) {
            Toast.makeText(la, "Ошибка: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static String readStringField(Object obj, String name) {
        try {
            Field f = findField(obj.getClass(), name);
            if (f != null) {
                Object v = f.get(obj);
                if (v instanceof String) return (String) v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Bitmap loadAndCropSquare(Context ctx, String path, Uri uri) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        decodeStreamOrFile(ctx, path, uri, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        int minDim = Math.min(bounds.outWidth, bounds.outHeight);
        while (minDim / (sample * 2) >= ICON_SIZE_PX) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap raw = decodeStreamOrFile(ctx, path, uri, opts);
        if (raw == null) return null;

        int rotateDeg = readExifRotation(ctx, path, uri);
        if (rotateDeg != 0) {
            Matrix m = new Matrix();
            m.postRotate(rotateDeg);
            Bitmap rotated = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
            if (rotated != raw) {
                raw.recycle();
                raw = rotated;
            }
        }

        int w = raw.getWidth();
        int h = raw.getHeight();
        int side = Math.min(w, h);
        int x = (w - side) / 2;
        int y = (h - side) / 2;
        Bitmap square = Bitmap.createBitmap(raw, x, y, side, side);
        if (square != raw) {
            raw.recycle();
        }
        Bitmap scaled = Bitmap.createScaledBitmap(square, ICON_SIZE_PX, ICON_SIZE_PX, true);
        if (scaled != square) {
            square.recycle();
        }
        return scaled;
    }

    private static Bitmap decodeStreamOrFile(Context ctx, String path, Uri uri, BitmapFactory.Options opts) {
        InputStream is = null;
        try {
            if (!TextUtils.isEmpty(path)) {
                File f = new File(path);
                if (f.exists()) {
                    is = new FileInputStream(f);
                    return BitmapFactory.decodeStream(is, null, opts);
                }
            }
            if (uri != null) {
                is = ctx.getContentResolver().openInputStream(uri);
                if (is != null) {
                    return BitmapFactory.decodeStream(is, null, opts);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (is != null) {
                try { is.close(); } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static int readExifRotation(Context ctx, String path, Uri uri) {
        InputStream is = null;
        try {
            ExifInterface exif = null;
            if (!TextUtils.isEmpty(path) && new File(path).exists()) {
                exif = new ExifInterface(path);
            } else if (uri != null) {
                is = ctx.getContentResolver().openInputStream(uri);
                if (is != null) {
                    exif = new ExifInterface(is);
                }
            }
            if (exif != null) {
                int o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
                if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
                if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
            }
        } catch (Throwable ignored) {
        } finally {
            if (is != null) {
                try { is.close(); } catch (Throwable ignored) {}
            }
        }
        return 0;
    }

    private static void saveCustomBitmap(Context ctx, Bitmap bmp) {
        FileOutputStream fos = null;
        try {
            File f = getIconFile(ctx);
            fos = new FileOutputStream(f);
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            cachedBitmap = bmp;
            bitmapLoaded = true;
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void deleteCustomBitmap(Context ctx) {
        try {
            File f = getIconFile(ctx);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {}
        cachedBitmap = null;
        bitmapLoaded = true;
    }

    private static void refreshFragmentCells(Object frag) {
        if (frag == null) return;
        try {
            Field lvField = findField(frag.getClass(), "listView");
            if (lvField != null) {
                Object lv = lvField.get(frag);
                if (lv instanceof ViewGroup) {
                    refreshAttachedCells((ViewGroup) lv);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void pinShortcut(Activity la, Bitmap bmp) {
        if (la == null || bmp == null) return;
        try {
            PackageManager pm = la.getPackageManager();
            Intent launchIntent = pm.getLaunchIntentForPackage(la.getPackageName());
            if (launchIntent == null) {
                launchIntent = new Intent(Intent.ACTION_MAIN);
                launchIntent.setClassName(la.getPackageName(), "org.telegram.ui.LaunchActivity");
            }
            launchIntent.setAction(Intent.ACTION_MAIN);
            launchIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            String label = getAppName();
            if (Build.VERSION.SDK_INT >= 26) {
                ShortcutManager sm = (ShortcutManager) la.getSystemService(Context.SHORTCUT_SERVICE);
                if (sm == null || !sm.isRequestPinShortcutSupported()) {
                    Toast.makeText(la, "Лаунчер не поддерживает добавление ярлыков", Toast.LENGTH_LONG).show();
                    return;
                }
                Icon icon = Icon.createWithAdaptiveBitmap(bmp);
                String scId = "nfgram_custom_" + System.currentTimeMillis();
                ShortcutInfo info = new ShortcutInfo.Builder(la, scId)
                    .setShortLabel(label)
                    .setLongLabel(label)
                    .setIcon(icon)
                    .setIntent(launchIntent)
                    .build();
                Intent callbackIntent = sm.createShortcutResultIntent(info);
                int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_IMMUTABLE : 0;
                PendingIntent pi = PendingIntent.getBroadcast(la, 0, callbackIntent, flags);
                boolean ok = sm.requestPinShortcut(info, pi.getIntentSender());
                if (ok) {
                    Toast.makeText(la, "Подтвердите добавление ярлыка на рабочий стол", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(la, "Не удалось запросить создание ярлыка", Toast.LENGTH_SHORT).show();
                }
            } else {
                Bitmap small = Bitmap.createScaledBitmap(bmp, 192, 192, true);
                Intent add = new Intent("com.android.launcher.action.INSTALL_SHORTCUT");
                add.putExtra("duplicate", false);
                add.putExtra(Intent.EXTRA_SHORTCUT_NAME, label);
                add.putExtra(Intent.EXTRA_SHORTCUT_ICON, small);
                add.putExtra(Intent.EXTRA_SHORTCUT_INTENT, launchIntent);
                la.sendBroadcast(add);
                Toast.makeText(la, "Ярлык добавлен на рабочий стол", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Toast.makeText(la, "Ошибка создания ярлыка: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // -------------------------------------------------------------------------
    // Named helper classes (no anonymous classes / lambdas for D8 8.2.2-dev)
    // -------------------------------------------------------------------------
    private static final class AttachTask implements Runnable {
        private final int attempt;

        AttachTask(int attempt) {
            this.attempt = attempt;
        }

        @Override
        public void run() {
            Activity la = getLaunchActivity();
            Object frag = getTopFragment(la);
            if (!attachToFragment(frag) && attempt < 4) {
                uiHandler.postDelayed(new AttachTask(attempt + 1), attempt == 0 ? 40L : 100L);
            }
        }
    }

    private static final class RefreshCellsTask implements Runnable {
        private final WeakReference<ViewGroup> listRef;

        RefreshCellsTask(ViewGroup lv) {
            this.listRef = new WeakReference<ViewGroup>(lv);
        }

        @Override
        public void run() {
            ViewGroup lv = listRef.get();
            if (lv != null) {
                refreshAttachedCells(lv);
            }
        }
    }

    private static final class FillItemsProxy implements InvocationHandler {
        private final Object orig;
        private final WeakReference<ViewGroup> listRef;

        FillItemsProxy(Object orig, ViewGroup lv) {
            this.orig = orig;
            this.listRef = new WeakReference<ViewGroup>(lv);
        }

        @Override
        @SuppressWarnings("unchecked")
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("run".equals(method.getName()) && args != null && args.length >= 2) {
                Object res = method.invoke(orig, args);
                try {
                    if (args[0] instanceof ArrayList) {
                        ArrayList<Object> items = (ArrayList<Object>) args[0];
                        Object sentinel = getSentinelIcon();
                        if (sentinel != null) {
                            boolean exists = false;
                            if (!items.isEmpty()) {
                                Object first = items.get(0);
                                if (first != null) {
                                    Field objF = findField(first.getClass(), "object");
                                    if (objF != null && isCustomAppIcon(objF.get(first))) {
                                        exists = true;
                                    }
                                }
                            }
                            if (!exists) {
                                Class<?> factoryCls = Class.forName("com.exteragram.messenger.appicons.ui.components.AppIconCell$Factory");
                                Class<?> appIconCls = Class.forName("com.exteragram.messenger.appicons.AppIcon");
                                Object uItem = factoryCls.getMethod("asAppIcon", appIconCls, boolean.class).invoke(null, sentinel, Boolean.FALSE);
                                if (uItem != null) {
                                    items.add(0, uItem);
                                }
                            }
                        }
                    }
                    ViewGroup lv = listRef.get();
                    if (lv != null) {
                        lv.post(new RefreshCellsTask(lv));
                    }
                } catch (Throwable ignored) {}
                return res;
            }
            return method.invoke(orig, args);
        }
    }

    private static final class ItemClickProxy implements InvocationHandler {
        private final Object orig;
        private final WeakReference<Object> fragRef;

        ItemClickProxy(Object orig, Object frag) {
            this.orig = orig;
            this.fragRef = new WeakReference<Object>(frag);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("onItemClick".equals(method.getName()) && args != null && args.length >= 2) {
                Object viewObj = args[0];
                if (viewObj instanceof View) {
                    View v = (View) viewObj;
                    if ("com.exteragram.messenger.appicons.ui.components.AppIconCell".equals(v.getClass().getName())) {
                        try {
                            Field iconF = findField(v.getClass(), "icon");
                            if (iconF != null && isCustomAppIcon(iconF.get(v))) {
                                Object frag = fragRef.get();
                                if (frag != null) {
                                    onPlusTileClicked(frag);
                                }
                                return null;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
            return method.invoke(orig, args);
        }
    }

    private static final class ChildAttachProxy implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("onChildViewAttachedToWindow".equals(method.getName()) && args != null && args.length >= 1) {
                if (args[0] instanceof View) {
                    decorateCell((View) args[0]);
                }
            }
            return null;
        }
    }

    private static final class CustomMenuHandler implements InvocationHandler {
        private final Activity la;
        private final WeakReference<Object> fragRef;

        CustomMenuHandler(Activity la, Object frag) {
            this.la = la;
            this.fragRef = new WeakReference<Object>(frag);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("onClick".equals(method.getName()) && args != null && args.length >= 1 && args[0] instanceof Integer) {
                int which = ((Integer) args[0]).intValue();
                Object frag = fragRef.get();
                if (which == 0) {
                    Bitmap bmp = getCustomBitmap(la);
                    if (bmp != null) pinShortcut(la, bmp);
                } else if (which == 1) {
                    if (frag != null) openGalleryPicker(frag);
                } else if (which == 2) {
                    deleteCustomBitmap(la);
                    refreshFragmentCells(frag);
                    Toast.makeText(la, "Своё фото удалено", Toast.LENGTH_SHORT).show();
                }
            }
            return null;
        }
    }

    private static final class PhotoPickerDelegate implements InvocationHandler {
        private final WeakReference<Object> fragRef;

        PhotoPickerDelegate(Object frag) {
            this.fragRef = new WeakReference<Object>(frag);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("didSelectPhotos".equals(name) && args != null && args.length >= 1 && args[0] instanceof ArrayList) {
                handlePickedPhotos(fragRef.get(), (ArrayList<?>) args[0]);
            } else if ("startPhotoSelectActivity".equals(name)) {
                Activity la = getLaunchActivity();
                if (la != null) {
                    Toast.makeText(la, "Выберите фото прямо из списка альбомов выше", Toast.LENGTH_SHORT).show();
                }
            }
            return null;
        }
    }

    private static final class CustomIconTileView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint plusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private final Matrix shaderMatrix = new Matrix();

        private Bitmap lastBmp = null;
        private BitmapShader shader = null;

        CustomIconTileView(Context context) {
            super(context);
            strokePaint.setStyle(Paint.Style.STROKE);
            plusPaint.setStyle(Paint.Style.STROKE);
            plusPaint.setStrokeCap(Paint.Cap.ROUND);
            badgeBgPaint.setStyle(Paint.Style.FILL);
            badgeBgPaint.setColor(0xFF2ECC71);
            badgeRimPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float d = getResources().getDisplayMetrics().density;
            float size = Math.min(w, h);
            float pad = 0f;
            rect.set(pad, pad, w - pad, h - pad);
            float radius = size * 0.24f;

            Bitmap bmp = getCustomBitmap(getContext());
            if (bmp != null && !bmp.isRecycled()) {
                if (bmp != lastBmp || shader == null) {
                    lastBmp = bmp;
                    shader = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                shaderMatrix.reset();
                float sx = (float) w / bmp.getWidth();
                float sy = (float) h / bmp.getHeight();
                float sc = Math.max(sx, sy);
                float dx = (w - bmp.getWidth() * sc) * 0.5f;
                float dy = (h - bmp.getHeight() * sc) * 0.5f;
                shaderMatrix.setScale(sc, sc);
                shaderMatrix.postTranslate(dx, dy);
                shader.setLocalMatrix(shaderMatrix);
                bmpPaint.setShader(shader);
                canvas.drawRoundRect(rect, radius, radius, bmpPaint);

                // Small "+" badge in bottom-right corner
                float br = Math.max(8f * d, size * 0.145f);
                float bx = w - br - 2f * d;
                float by = h - br - 2f * d;
                badgeRimPaint.setStrokeWidth(2f * d);
                badgeRimPaint.setColor(getThemeColor("key_windowBackgroundWhite", 0xFF1C242D));
                canvas.drawCircle(bx, by, br, badgeBgPaint);
                canvas.drawCircle(bx, by, br, badgeRimPaint);

                plusPaint.setColor(Color.WHITE);
                plusPaint.setStrokeWidth(Math.max(1.8f * d, br * 0.22f));
                float arm = br * 0.44f;
                canvas.drawLine(bx - arm, by, bx + arm, by, plusPaint);
                canvas.drawLine(bx, by - arm, bx, by + arm, plusPaint);
            } else {
                int bg = getThemeColor("key_windowBackgroundGray", 0xFF232B34);
                int fg = getThemeColor("key_windowBackgroundWhiteBlackText", 0xFFFFFFFF);
                bgPaint.setColor(bg);
                canvas.drawRoundRect(rect, radius, radius, bgPaint);

                float sw = 1.4f * d;
                strokePaint.setStrokeWidth(sw);
                strokePaint.setColor(Color.argb(46, Color.red(fg), Color.green(fg), Color.blue(fg)));
                float halfSw = sw * 0.5f;
                rect.inset(halfSw, halfSw);
                canvas.drawRoundRect(rect, Math.max(0f, radius - halfSw), Math.max(0f, radius - halfSw), strokePaint);

                plusPaint.setColor(Color.argb(195, Color.red(fg), Color.green(fg), Color.blue(fg)));
                plusPaint.setStrokeWidth(Math.max(2.6f * d, size * 0.055f));
                float cx = w * 0.5f;
                float cy = h * 0.5f;
                float arm = size * 0.18f;
                canvas.drawLine(cx - arm, cy, cx + arm, cy, plusPaint);
                canvas.drawLine(cx, cy - arm, cx, cy + arm, plusPaint);
            }
        }
    }
}
