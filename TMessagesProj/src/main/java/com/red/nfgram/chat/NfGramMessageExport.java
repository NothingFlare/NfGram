/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Self-contained messageexport port for NfGram 13.1.1 (classes9.dex):
 collects visible messages from ChatActivity, lets the user toggle
 dates/names/watermark, tap messages to redact text or exclude,
 renders crisp PNG via NfGramPngWriter, and sends as Photo, File,
 512px Sticker PNG, or saves to Gallery.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class NfGramMessageExport {
    private static final String TAG = "NfGramMsgExport";
    private static final int MAX_MESSAGES = 60;

    private static final int STATE_SHOW = 0;
    private static final int STATE_HIDE_TEXT = 1;
    private static final int STATE_EXCLUDE = 2;

    private static final int THEME_DARK = 0;
    private static final int THEME_LIGHT = 1;

    private static final int MODE_PHOTO = 0;
    private static final int MODE_FILE = 1;
    private static final int MODE_STICKER = 2;
    private static final int MODE_SAVE = 3;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private static final int[] AVATAR_PALETTE = {
            0xFFE56555, 0xFFF28C48, 0xFF8E85EE, 0xFF54C076,
            0xFF4FB6CC, 0xFF5B99E8, 0xFFD66FA8
    };

    private NfGramMessageExport() {}

    public static void openForChat(Object chatActivity) {
        if (chatActivity == null) {
            return;
        }
        try {
            Method getParent = findMethod(chatActivity.getClass(), "getParentActivity");
            Activity act = getParent != null ? (Activity) getParent.invoke(chatActivity) : null;
            if (act == null) {
                return;
            }
            Method isNoFwd = findMethod(chatActivity.getClass(), "isPeerNoForwards");
            if (isNoFwd != null && Boolean.TRUE.equals(isNoFwd.invoke(chatActivity))) {
                Toast.makeText(act, "Экспорт запрещён в защищённом чате", Toast.LENGTH_SHORT).show();
                return;
            }
            Method getDlg = findMethod(chatActivity.getClass(), "getDialogId");
            long dialogId = getDlg != null ? ((Long) getDlg.invoke(chatActivity)).longValue() : 0L;
            if (isEncryptedDialog(dialogId)) {
                Toast.makeText(act, "Экспорт недоступен в секретном чате", Toast.LENGTH_SHORT).show();
                return;
            }
            Method getAcct = findMethod(chatActivity.getClass(), "getCurrentAccount");
            int account = getAcct != null ? ((Integer) getAcct.invoke(chatActivity)).intValue() : 0;

            ArrayList<ExportItem> items = collectVisibleMessages(chatActivity, account);
            if (items.isEmpty()) {
                Toast.makeText(act, "Нет сообщений для экспорта на экране", Toast.LENGTH_SHORT).show();
                return;
            }

            boolean dark = isThemeDark();
            EditorDialog editor = new EditorDialog(act, chatActivity, account, dialogId, items, dark ? THEME_DARK : THEME_LIGHT);
            editor.show();
        } catch (Throwable t) {
            Log.e(TAG, "openForChat failed", t);
        }
    }

    private static boolean isEncryptedDialog(long dialogId) {
        try {
            Class<?> doCls = Class.forName("org.telegram.messenger.DialogObject");
            Method m = doCls.getDeclaredMethod("isEncryptedDialog", long.class);
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(null, Long.valueOf(dialogId)));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isThemeDark() {
        try {
            Class<?> t = Class.forName("org.telegram.ui.ActionBar.Theme");
            Method m = t.getDeclaredMethod("isCurrentThemeDark");
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(null));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static ArrayList<ExportItem> collectVisibleMessages(Object chat, int account) {
        ArrayList<ExportItem> out = new ArrayList<ExportItem>();
        try {
            Method getList = findMethod(chat.getClass(), "getChatListView");
            ViewGroup list = getList != null ? (ViewGroup) getList.invoke(chat) : null;
            if (list == null) {
                return out;
            }
            Object mc = null;
            try {
                Class<?> mcCls = Class.forName("org.telegram.messenger.MessagesController");
                mc = mcCls.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
            } catch (Throwable ignored) {
            }
            SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
            SimpleDateFormat dateFmt = new SimpleDateFormat("d MMMM", Locale.getDefault());
            ArrayList<View> children = new ArrayList<View>();
            for (int i = 0; i < list.getChildCount(); i++) {
                children.add(list.getChildAt(i));
            }
            // Sort top to bottom
            for (int i = 0; i < children.size(); i++) {
                for (int j = i + 1; j < children.size(); j++) {
                    if (children.get(j).getTop() < children.get(i).getTop()) {
                        View tmp = children.get(i);
                        children.set(i, children.get(j));
                        children.set(j, tmp);
                    }
                }
            }
            ArrayList<Integer> seenIds = new ArrayList<Integer>();
            for (int i = 0; i < children.size() && out.size() < MAX_MESSAGES; i++) {
                View child = children.get(i);
                Method getMo = findMethod(child.getClass(), "getMessageObject");
                if (getMo == null) {
                    continue;
                }
                Object mo = getMo.invoke(child);
                if (mo == null) {
                    continue;
                }
                boolean isDate = getBoolField(mo, "isDateObject");
                if (isDate) {
                    continue;
                }
                int msgId = invokeInt(mo, "getId", 0);
                if (msgId <= 0 || seenIds.contains(Integer.valueOf(msgId))) {
                    continue;
                }
                seenIds.add(Integer.valueOf(msgId));
                Object owner = getObjField(mo, "messageOwner");
                if (owner == null) {
                    continue;
                }
                if (getBoolField(owner, "noforwards")) {
                    continue;
                }
                boolean isOut = invokeBool(mo, "isOutOwner", getBoolField(owner, "out"));
                int dateSec = getIntField(owner, "date");
                String msgText = "";
                Object mt = getObjField(mo, "messageText");
                if (mt instanceof CharSequence && ((CharSequence) mt).length() > 0) {
                    msgText = mt.toString();
                } else {
                    Object raw = getObjField(owner, "message");
                    if (raw instanceof String && !((String) raw).isEmpty()) {
                        msgText = (String) raw;
                    }
                }
                Object media = getObjField(owner, "media");
                String mediaLabel = describeMedia(media);
                if (msgText.isEmpty() && mediaLabel == null) {
                    continue;
                }
                long fromId = extractFromPeerId(owner);
                String senderName = resolveSenderName(mc, fromId, isOut);
                String timeStr = dateSec > 0 ? timeFmt.format(new Date(dateSec * 1000L)) : "";
                String dateStr = dateSec > 0 ? dateFmt.format(new Date(dateSec * 1000L)) : "";
                String replyPreview = resolveReplyPreview(mo);
                Bitmap thumb = resolveMediaThumb(account, media);
                ArrayList<String> reactions = extractReactions(owner);
                out.add(new ExportItem(msgId, isOut, fromId, senderName, msgText, mediaLabel, timeStr, dateStr, replyPreview, thumb, reactions));
            }
        } catch (Throwable t) {
            Log.e(TAG, "collectVisibleMessages failed", t);
        }
        return out;
    }

    private static String describeMedia(Object media) {
        if (media == null) {
            return null;
        }
        String cn = media.getClass().getSimpleName();
        if (cn.contains("Empty")) return null;
        if (cn.contains("Photo")) return "Фото";
        if (cn.contains("Geo")) return "Геопозиция";
        if (cn.contains("Contact")) return "Контакт";
        if (cn.contains("Poll")) return "Опрос";
        if (cn.contains("Document")) return "Медиа / Файл";
        if (cn.contains("WebPage")) return null;
        return "Вложение";
    }

    private static long extractFromPeerId(Object owner) {
        Object fromPeer = getObjField(owner, "from_id");
        if (fromPeer == null) {
            fromPeer = getObjField(owner, "peer_id");
        }
        if (fromPeer == null) {
            return 0L;
        }
        long u = getLongField(fromPeer, "user_id");
        if (u != 0L) return u;
        long c = getLongField(fromPeer, "channel_id");
        if (c != 0L) return -c;
        long g = getLongField(fromPeer, "chat_id");
        return -g;
    }

    private static String resolveSenderName(Object mc, long peerId, boolean isOut) {
        if (isOut) {
            return "Вы";
        }
        if (mc != null && peerId != 0L) {
            try {
                if (peerId > 0L) {
                    Method getUser = mc.getClass().getMethod("getUser", Long.class);
                    Object user = getUser.invoke(mc, Long.valueOf(peerId));
                    if (user != null) {
                        String fn = strVal(getObjField(user, "first_name"));
                        String ln = strVal(getObjField(user, "last_name"));
                        String full = (fn + " " + ln).trim();
                        if (!full.isEmpty()) return full;
                    }
                } else {
                    Method getChat = mc.getClass().getMethod("getChat", Long.class);
                    Object ch = getChat.invoke(mc, Long.valueOf(-peerId));
                    if (ch != null) {
                        String title = strVal(getObjField(ch, "title"));
                        if (!title.isEmpty()) return title;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return "Пользователь";
    }

    private static Bitmap resolveMediaThumb(int account, Object media) {
        if (media == null) return null;
        try {
            Class<?> flCls = Class.forName("org.telegram.messenger.FileLoader");
            Object fl = flCls.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
            Method getPathAttach = findMethod(flCls, "getPathToAttach", Class.forName("org.telegram.tgnet.TLObject"), boolean.class);
            Method getClosest = findMethod(flCls, "getClosestPhotoSizeWithSize", ArrayList.class, int.class);
            Object photo = getObjField(media, "photo");
            Object doc = getObjField(media, "document");
            File f = null;
            if (photo != null && getClosest != null && getPathAttach != null) {
                Object sizes = getObjField(photo, "sizes");
                if (sizes instanceof ArrayList) {
                    Object sz = getClosest.invoke(null, sizes, Integer.valueOf(480));
                    if (sz != null) {
                        Object pathObj = getPathAttach.invoke(fl, sz, Boolean.TRUE);
                        if (pathObj instanceof File) f = (File) pathObj;
                    }
                }
            } else if (doc != null && getPathAttach != null) {
                Object direct = getPathAttach.invoke(fl, doc, Boolean.TRUE);
                if (direct instanceof File && ((File) direct).exists()) {
                    String name = ((File) direct).getName().toLowerCase(Locale.US);
                    if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp")) {
                        f = (File) direct;
                    }
                }
                if (f == null && getClosest != null) {
                    Object thumbs = getObjField(doc, "thumbs");
                    if (thumbs instanceof ArrayList) {
                        Object sz = getClosest.invoke(null, thumbs, Integer.valueOf(320));
                        if (sz != null) {
                            Object pathObj = getPathAttach.invoke(fl, sz, Boolean.TRUE);
                            if (pathObj instanceof File) f = (File) pathObj;
                        }
                    }
                }
            }
            if (f != null && f.exists() && f.length() > 0L) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                int maxDim = Math.max(opts.outWidth, opts.outHeight);
                if (maxDim <= 0) return null;
                int sample = 1;
                while (maxDim / (sample * 2) >= 420) sample *= 2;
                opts.inJustDecodeBounds = false;
                opts.inSampleSize = sample;
                return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static ArrayList<String> extractReactions(Object owner) {
        ArrayList<String> out = new ArrayList<String>();
        try {
            Object rx = getObjField(owner, "reactions");
            Object list = rx != null ? getObjField(rx, "results") : null;
            if (!(list instanceof ArrayList)) return out;
            ArrayList<?> arr = (ArrayList<?>) list;
            for (int i = 0; i < arr.size() && out.size() < 6; i++) {
                Object rc = arr.get(i);
                if (rc == null) continue;
                int cnt = getIntField(rc, "count");
                if (cnt <= 0) continue;
                Object rObj = getObjField(rc, "reaction");
                String emoji = rObj != null ? strVal(getObjField(rObj, "emoticon")) : "";
                if (emoji.isEmpty()) emoji = "★";
                out.add(emoji + " " + cnt);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String getSaveFolderPref(Context ctx) {
        try {
            String v = ctx.getSharedPreferences("nfgram_newyear", Context.MODE_PRIVATE).getString("msg_export_folder", "Pictures");
            return "Download".equals(v) ? "Download" : "Pictures";
        } catch (Throwable ignored) {
            return "Pictures";
        }
    }

    private static void setSaveFolderPref(Context ctx, String folder) {
        try {
            ctx.getSharedPreferences("nfgram_newyear", Context.MODE_PRIVATE).edit().putString("msg_export_folder", folder).apply();
        } catch (Throwable ignored) {}
    }

    private static String resolveReplyPreview(Object mo) {
        try {
            Object rep = getObjField(mo, "replyMessageObject");
            if (rep == null) return null;
            Object mt = getObjField(rep, "messageText");
            if (mt instanceof CharSequence && ((CharSequence) mt).length() > 0) {
                String s = mt.toString().replace('\n', ' ').trim();
                return s.length() > 60 ? s.substring(0, 60) + "…" : s;
            }
            return "Ответ на сообщение";
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... pt) {
        Class<?> c = cls;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(name, pt);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Object getObjField(Object obj, String name) {
        if (obj == null) return null;
        Class<?> c = obj.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static boolean getBoolField(Object obj, String name) {
        Object v = getObjField(obj, name);
        return v instanceof Boolean && ((Boolean) v).booleanValue();
    }

    private static int getIntField(Object obj, String name) {
        Object v = getObjField(obj, name);
        return v instanceof Integer ? ((Integer) v).intValue() : 0;
    }

    private static long getLongField(Object obj, String name) {
        Object v = getObjField(obj, name);
        return v instanceof Long ? ((Long) v).longValue() : 0L;
    }

    private static int invokeInt(Object obj, String name, int def) {
        try {
            Method m = findMethod(obj.getClass(), name);
            Object v = m != null ? m.invoke(obj) : null;
            return v instanceof Integer ? ((Integer) v).intValue() : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean invokeBool(Object obj, String name, boolean def) {
        try {
            Method m = findMethod(obj.getClass(), name);
            Object v = m != null ? m.invoke(obj) : null;
            return v instanceof Boolean ? ((Boolean) v).booleanValue() : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static String strVal(Object o) {
        return o instanceof String ? ((String) o) : "";
    }

    private static String initialsOf(String name) {
        if (TextUtils.isEmpty(name)) return "?";
        String[] parts = name.trim().split("\\s+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + Character.toUpperCase(parts[0].charAt(0)) + Character.toUpperCase(parts[1].charAt(0)));
        }
        return name.trim().substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private static File renderToPng(Context ctx, ArrayList<ExportItem> items, boolean hideDates, boolean hideAuthors, boolean watermark, int themeMode, boolean transparentBg, int targetWidth) throws Exception {
        final boolean dark = themeMode == THEME_DARK;
        final int bgCol = transparentBg ? Color.TRANSPARENT : (dark ? 0xFF0E1621 : 0xFFE6ECF2);
        final int inBubble = dark ? 0xFF182533 : 0xFFFFFFFF;
        final int outBubble = dark ? 0xFF2B5278 : 0xFFEEFFDE;
        final int textCol = dark ? 0xFFF5F5F5 : 0xFF1A1A1A;
        final int metaCol = dark ? 0xFF8A9AA8 : 0xFF6A7D8E;
        final int spoilerCol = dark ? 0xFF475B70 : 0xFFBCC8D4;
        final int pillBg = dark ? 0xAA1F2D3B : 0xBB566573;

        final int pad = Math.round(targetWidth * 0.036f);
        final int avatarSz = Math.round(targetWidth * 0.088f);
        final int gap = Math.round(targetWidth * 0.022f);
        final int bubblePadH = Math.round(targetWidth * 0.032f);
        final int bubblePadV = Math.round(targetWidth * 0.02f);
        final int maxBubbleW = Math.round(targetWidth * 0.76f);
        final float textSize = Math.max(18f, targetWidth * 0.036f);
        final float nameSize = Math.max(16f, targetWidth * 0.03f);
        final float metaSize = Math.max(14f, targetWidth * 0.025f);
        final float radius = Math.round(targetWidth * 0.032f);

        TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        bodyPaint.setColor(textCol);
        bodyPaint.setTextSize(textSize);

        TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        namePaint.setTextSize(nameSize);
        namePaint.setTypeface(Typeface.DEFAULT_BOLD);

        TextPaint metaPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        metaPaint.setColor(metaCol);
        metaPaint.setTextSize(metaSize);

        Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        TextPaint avatarPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        avatarPaint.setColor(Color.WHITE);
        avatarPaint.setTextSize(avatarSz * 0.44f);
        avatarPaint.setTextAlign(Paint.Align.CENTER);
        avatarPaint.setTypeface(Typeface.DEFAULT_BOLD);

        // Pre-measure every visible block
        ArrayList<MeasureBlock> blocks = new ArrayList<MeasureBlock>();
        String lastDate = "";
        int totalH = pad;
        for (int i = 0; i < items.size(); i++) {
            ExportItem it = items.get(i);
            if (it.state == STATE_EXCLUDE) {
                continue;
            }
            if (!hideDates && !TextUtils.isEmpty(it.dateStr) && !it.dateStr.equals(lastDate)) {
                lastDate = it.dateStr;
                MeasureBlock db = new MeasureBlock(true, it, null, null, 0, 0, totalH, Math.round(metaSize * 2.1f), 0, 0);
                blocks.add(db);
                totalH += db.height + gap;
            }
            String displayText = it.text;
            if (it.thumb == null && TextUtils.isEmpty(displayText) && it.mediaLabel != null) {
                displayText = "[" + it.mediaLabel + "]";
            } else if (it.thumb == null && it.mediaLabel != null) {
                displayText = "[" + it.mediaLabel + "]\n" + displayText;
            }
            int availTextW = Math.max(80, maxBubbleW - bubblePadH * 2);
            int thumbW = 0;
            int thumbH = 0;
            if (it.thumb != null && !it.thumb.isRecycled()) {
                float tw = it.thumb.getWidth();
                float th = it.thumb.getHeight();
                float maxTh = targetWidth * 0.44f;
                float scale = Math.min(availTextW / Math.max(1f, tw), maxTh / Math.max(1f, th));
                if (scale > 1.8f) scale = 1.8f;
                thumbW = Math.max(60, Math.round(tw * scale));
                thumbH = Math.max(60, Math.round(th * scale));
            }
            StaticLayout bodyLayout = TextUtils.isEmpty(displayText) ? null : StaticLayout.Builder.obtain(displayText, 0, displayText.length(), bodyPaint, availTextW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .build();
            int maxLineW = 0;
            if (bodyLayout != null) {
                for (int l = 0; l < bodyLayout.getLineCount(); l++) {
                    maxLineW = Math.max(maxLineW, (int) Math.ceil(bodyLayout.getLineWidth(l)));
                }
            }
            int reactW = 0;
            int reactH = 0;
            if (it.reactions != null && !it.reactions.isEmpty()) {
                reactH = Math.round(metaSize * 1.9f);
                for (int ri = 0; ri < it.reactions.size(); ri++) {
                    reactW += Math.round(metaPaint.measureText(it.reactions.get(ri)) + bubblePadH * 0.9f);
                }
                reactW += Math.round(metaSize * 0.4f) * Math.max(0, it.reactions.size() - 1);
            }
            int nameH = (!it.isOut && !hideAuthors) ? Math.round(nameSize * 1.45f) : 0;
            int nameW = (!it.isOut && !hideAuthors) ? (int) Math.ceil(namePaint.measureText(it.senderName)) : 0;
            int timeW = !hideDates ? (int) Math.ceil(metaPaint.measureText(it.timeStr)) : 0;
            int replyH = it.replyPreview != null ? Math.round(metaSize * 1.7f) : 0;
            int bw = Math.max(Math.max(Math.max(maxLineW, thumbW), Math.max(nameW, reactW)), timeW + dp(ctx, 8f)) + bubblePadH * 2;
            if (it.replyPreview != null) {
                bw = Math.min(maxBubbleW, Math.max(bw, Math.round(targetWidth * 0.42f)));
            }
            bw = Math.min(maxBubbleW, Math.max(bw, Math.round(targetWidth * 0.22f)));
            int timeH = !hideDates ? Math.round(metaSize * 1.3f) : 0;
            int bodyH = bodyLayout != null ? bodyLayout.getHeight() : 0;
            int gapAfterThumb = (thumbH > 0 && bodyH > 0) ? Math.round(metaSize * 0.5f) : 0;
            int bh = bubblePadV * 2 + nameH + replyH + thumbH + gapAfterThumb + bodyH + (reactH > 0 ? reactH + Math.round(metaSize * 0.35f) : 0) + timeH;
            MeasureBlock mb = new MeasureBlock(false, it, bodyLayout, null, bw, bh, totalH, bh, thumbW, thumbH);
            blocks.add(mb);
            totalH += bh + gap;
        }
        if (watermark) {
            totalH += Math.round(metaSize * 1.8f);
        }
        totalH += pad;
        if (blocks.isEmpty()) {
            throw new IllegalStateException("Все сообщения скрыты");
        }

        float scaleDown = 1f;
        int outW = targetWidth;
        int outH = totalH;
        if (transparentBg) {
            // Sticker target: max side 512px
            int maxSide = Math.max(outW, outH);
            if (maxSide > 512) {
                scaleDown = 512f / maxSide;
                outW = Math.max(1, Math.round(outW * scaleDown));
                outH = Math.max(1, Math.round(outH * scaleDown));
            }
        } else if (outH > 8192) {
            outH = 8192;
        }

        File outFile = new File(ctx.getCacheDir(), "nfgram_export_" + System.currentTimeMillis() + ".png");
        NfGramPngWriter writer = new NfGramPngWriter(outFile, outW, outH, transparentBg);
        final int stripH = Math.min(512, outH);
        Bitmap strip = Bitmap.createBitmap(outW, stripH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(strip);
        int[] rowBuf = new int[outW];
        RectF r = new RectF();
        try {
            int yWritten = 0;
            while (yWritten < outH) {
                int chunk = Math.min(stripH, outH - yWritten);
                strip.eraseColor(bgCol);
                canvas.save();
                canvas.translate(0f, -yWritten);
                canvas.scale(scaleDown, scaleDown);

                float visTop = (yWritten / scaleDown) - 40f;
                float visBot = ((yWritten + chunk) / scaleDown) + 40f;

                for (int i = 0; i < blocks.size(); i++) {
                    MeasureBlock b = blocks.get(i);
                    if (b.top + b.height < visTop || b.top > visBot) {
                        continue;
                    }
                    if (b.isDatePill) {
                        float tw = metaPaint.measureText(b.item.dateStr);
                        float pw = tw + bubblePadH * 1.6f;
                        float px = (targetWidth - pw) / 2f;
                        r.set(px, b.top, px + pw, b.top + b.height);
                        fillPaint.setColor(pillBg);
                        canvas.drawRoundRect(r, b.height / 2f, b.height / 2f, fillPaint);
                        int oldCol = metaPaint.getColor();
                        metaPaint.setColor(Color.WHITE);
                        metaPaint.setTextAlign(Paint.Align.CENTER);
                        canvas.drawText(b.item.dateStr, targetWidth / 2f, b.top + b.height * 0.67f, metaPaint);
                        metaPaint.setTextAlign(Paint.Align.LEFT);
                        metaPaint.setColor(oldCol);
                        continue;
                    }
                    ExportItem it = b.item;
                    int x;
                    if (it.isOut) {
                        x = targetWidth - pad - b.bubbleW;
                    } else {
                        x = pad + (!hideAuthors ? (avatarSz + gap) : 0);
                        if (!hideAuthors) {
                            int ac = AVATAR_PALETTE[Math.abs((int) (it.fromId % AVATAR_PALETTE.length))];
                            fillPaint.setColor(ac);
                            float cx = pad + avatarSz / 2f;
                            float cy = b.top + b.bubbleH - avatarSz / 2f;
                            canvas.drawCircle(cx, cy, avatarSz / 2f, fillPaint);
                            Paint.FontMetrics fm = avatarPaint.getFontMetrics();
                            canvas.drawText(initialsOf(it.senderName), cx, cy - (fm.ascent + fm.descent) / 2f, avatarPaint);
                        }
                    }
                    r.set(x, b.top, x + b.bubbleW, b.top + b.bubbleH);
                    fillPaint.setColor(it.isOut ? outBubble : inBubble);
                    canvas.drawRoundRect(r, radius, radius, fillPaint);

                    float curY = b.top + bubblePadV;
                    if (!it.isOut && !hideAuthors) {
                        int nc = AVATAR_PALETTE[Math.abs((int) (it.fromId % AVATAR_PALETTE.length))];
                        namePaint.setColor(nc);
                        canvas.drawText(it.senderName, x + bubblePadH, curY + nameSize * 0.92f, namePaint);
                        curY += nameSize * 1.45f;
                    }
                    if (it.replyPreview != null) {
                        int rc = dark ? 0xFF64B5F6 : 0xFF1E88E5;
                        fillPaint.setColor(rc);
                        r.set(x + bubblePadH, curY, x + bubblePadH + Math.max(4f, targetWidth * 0.006f), curY + metaSize * 1.35f);
                        canvas.drawRoundRect(r, 3f, 3f, fillPaint);
                        String repTxt = it.state == STATE_HIDE_TEXT ? "••••••" : it.replyPreview;
                        canvas.drawText(TextUtils.ellipsize(repTxt, metaPaint, b.bubbleW - bubblePadH * 2.6f, TextUtils.TruncateAt.END).toString(),
                                x + bubblePadH + Math.max(10f, targetWidth * 0.018f), curY + metaSize * 1.05f, metaPaint);
                        curY += metaSize * 1.7f;
                    }
                    if (b.thumbH > 0 && it.thumb != null && !it.thumb.isRecycled()) {
                        RectF tr = new RectF(x + bubblePadH, curY, x + bubblePadH + b.thumbW, curY + b.thumbH);
                        float tRad = Math.max(8f, targetWidth * 0.018f);
                        if (it.state == STATE_HIDE_TEXT) {
                            fillPaint.setColor(spoilerCol);
                            canvas.drawRoundRect(tr, tRad, tRad, fillPaint);
                        } else {
                            Path clipPath = new Path();
                            clipPath.addRoundRect(tr, tRad, tRad, Path.Direction.CW);
                            canvas.save();
                            canvas.clipPath(clipPath);
                            canvas.drawBitmap(it.thumb, null, tr, fillPaint);
                            canvas.restore();
                        }
                        curY += b.thumbH + (b.bodyLayout != null ? Math.round(metaSize * 0.5f) : 0);
                    }
                    if (b.bodyLayout != null) {
                        if (it.state == STATE_HIDE_TEXT) {
                            // Draw solid spoiler bars matching exact line geometry
                            fillPaint.setColor(spoilerCol);
                            for (int l = 0; l < b.bodyLayout.getLineCount(); l++) {
                                float lw = Math.max(40f, b.bodyLayout.getLineWidth(l));
                                float lt = curY + b.bodyLayout.getLineTop(l) + textSize * 0.14f;
                                float lb = curY + b.bodyLayout.getLineBottom(l) - textSize * 0.12f;
                                r.set(x + bubblePadH, lt, x + bubblePadH + lw, lb);
                                canvas.drawRoundRect(r, textSize * 0.35f, textSize * 0.35f, fillPaint);
                            }
                        } else {
                            canvas.save();
                            canvas.translate(x + bubblePadH, curY);
                            b.bodyLayout.draw(canvas);
                            canvas.restore();
                        }
                        curY += b.bodyLayout.getHeight();
                    }
                    if (it.reactions != null && !it.reactions.isEmpty()) {
                        curY += Math.round(metaSize * 0.35f);
                        float rxX = x + bubblePadH;
                        float pillH = metaSize * 1.55f;
                        int pillFill = dark ? 0x33FFFFFF : 0x1A000000;
                        int oldMeta = metaPaint.getColor();
                        metaPaint.setColor(dark ? 0xFFE6EEF6 : 0xFF223344);
                        for (int ri = 0; ri < it.reactions.size(); ri++) {
                            String rt = it.reactions.get(ri);
                            float rw = metaPaint.measureText(rt) + bubblePadH * 0.85f;
                            if (rxX + rw > x + b.bubbleW - bubblePadH * 0.6f) break;
                            r.set(rxX, curY, rxX + rw, curY + pillH);
                            fillPaint.setColor(pillFill);
                            canvas.drawRoundRect(r, pillH / 2f, pillH / 2f, fillPaint);
                            canvas.drawText(rt, rxX + bubblePadH * 0.42f, curY + pillH * 0.72f, metaPaint);
                            rxX += rw + metaSize * 0.35f;
                        }
                        metaPaint.setColor(oldMeta);
                        curY += Math.round(metaSize * 1.9f);
                    }
                    if (!hideDates) {
                        metaPaint.setTextAlign(Paint.Align.RIGHT);
                        canvas.drawText(it.timeStr, x + b.bubbleW - bubblePadH, curY + metaSize * 1.02f, metaPaint);
                        metaPaint.setTextAlign(Paint.Align.LEFT);
                    }
                }
                if (watermark) {
                    metaPaint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText("NfGram", targetWidth / 2f, totalH - pad * 0.9f, metaPaint);
                    metaPaint.setTextAlign(Paint.Align.LEFT);
                }
                canvas.restore();

                for (int row = 0; row < chunk; row++) {
                    strip.getPixels(rowBuf, 0, outW, 0, row, outW, 1);
                    writer.writeRow(rowBuf);
                }
                yWritten += chunk;
            }
            writer.finish();
            return outFile;
        } catch (Throwable t) {
            writer.abort();
            outFile.delete();
            throw t instanceof Exception ? (Exception) t : new RuntimeException(t);
        } finally {
            strip.recycle();
        }
    }

    private static void saveToGallery(Context ctx, File pngFile) throws Exception {
        String fileName = "NfGram_" + System.currentTimeMillis() + ".png";
        String folderPref = getSaveFolderPref(ctx);
        String relDir = ("Download".equals(folderPref) ? Environment.DIRECTORY_DOWNLOADS : Environment.DIRECTORY_PICTURES) + "/NfGram";
        ContentResolver cr = ctx.getContentResolver();
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= 29) {
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, relDir);
            cv.put(MediaStore.Images.Media.IS_PENDING, Integer.valueOf(1));
        }
        Uri collection = ("Download".equals(folderPref) && Build.VERSION.SDK_INT >= 29)
                ? MediaStore.Downloads.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        Uri uri = cr.insert(collection, cv);
        if (uri == null) {
            throw new IllegalStateException("MediaStore insert failed");
        }
        FileInputStream fis = new FileInputStream(pngFile);
        OutputStream os = cr.openOutputStream(uri);
        if (os == null) {
            fis.close();
            throw new IllegalStateException("Cannot open gallery stream");
        }
        byte[] buf = new byte[16384];
        int n;
        while ((n = fis.read(buf)) > 0) {
            os.write(buf, 0, n);
        }
        os.flush();
        os.close();
        fis.close();
        if (Build.VERSION.SDK_INT >= 29) {
            cv.clear();
            cv.put(MediaStore.Images.Media.IS_PENDING, Integer.valueOf(0));
            cr.update(uri, cv, null, null);
        }
    }

    private static void sendFileOrPhoto(int account, long dialogId, File pngFile, boolean asPhoto) throws Exception {
        Class<?> aiCls = Class.forName("org.telegram.messenger.AccountInstance");
        Object acctInst = aiCls.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
        Class<?> shCls = Class.forName("org.telegram.messenger.SendMessagesHelper");
        Object sh = shCls.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
        Method[] ms = shCls.getDeclaredMethods();
        if (asPhoto) {
            for (int i = 0; i < ms.length; i++) {
                Method m = ms[i];
                Class<?>[] pt = m.getParameterTypes();
                if ("prepareSendingPhoto".equals(m.getName()) && pt.length == 17 && pt[1] == String.class && pt[3] == long.class) {
                    m.setAccessible(true);
                    m.invoke(sh, acctInst, pngFile.getAbsolutePath(), null, Long.valueOf(dialogId),
                            null, null, null, null, null, null, null, Integer.valueOf(0), null,
                            Boolean.TRUE, Integer.valueOf(0), Integer.valueOf(0), null);
                    return;
                }
            }
        } else {
            for (int i = 0; i < ms.length; i++) {
                Method m = ms[i];
                Class<?>[] pt = m.getParameterTypes();
                if ("prepareSendingDocument".equals(m.getName()) && pt.length == 17 && pt[0] == aiCls && pt[1] == String.class) {
                    m.setAccessible(true);
                    m.invoke(sh, acctInst, pngFile.getAbsolutePath(), pngFile.getAbsolutePath(), null,
                            null, "image/png", Long.valueOf(dialogId),
                            null, null, null, null, null,
                            Boolean.TRUE, Integer.valueOf(0), null, null, Boolean.FALSE);
                    return;
                }
            }
        }
        throw new NoSuchMethodException("SendMessagesHelper method not found");
    }

    private static final class ExportItem {
        final int id;
        final boolean isOut;
        final long fromId;
        final String senderName;
        final String text;
        final String mediaLabel;
        final String timeStr;
        final String dateStr;
        final String replyPreview;
        final Bitmap thumb;
        final ArrayList<String> reactions;
        int state = STATE_SHOW;

        ExportItem(int id, boolean isOut, long fromId, String senderName, String text, String mediaLabel, String timeStr, String dateStr, String replyPreview, Bitmap thumb, ArrayList<String> reactions) {
            this.id = id;
            this.isOut = isOut;
            this.fromId = fromId;
            this.senderName = senderName;
            this.text = text;
            this.mediaLabel = mediaLabel;
            this.timeStr = timeStr;
            this.dateStr = dateStr;
            this.replyPreview = replyPreview;
            this.thumb = thumb;
            this.reactions = reactions;
        }
    }

    private static final class MeasureBlock {
        final boolean isDatePill;
        final ExportItem item;
        final StaticLayout bodyLayout;
        final String dummy;
        final int bubbleW;
        final int bubbleH;
        final int top;
        final int height;
        final int thumbW;
        final int thumbH;

        MeasureBlock(boolean isDatePill, ExportItem item, StaticLayout bodyLayout, String dummy, int bubbleW, int bubbleH, int top, int height, int thumbW, int thumbH) {
            this.isDatePill = isDatePill;
            this.item = item;
            this.bodyLayout = bodyLayout;
            this.dummy = dummy;
            this.bubbleW = bubbleW;
            this.bubbleH = bubbleH;
            this.top = top;
            this.height = height;
            this.thumbW = thumbW;
            this.thumbH = thumbH;
        }
    }

    private static final class EditorDialog extends Dialog implements View.OnClickListener {
        private final Activity activity;
        private final Object chatActivity;
        private final int account;
        private final long dialogId;
        private final ArrayList<ExportItem> items;

        private boolean hideDates;
        private boolean hideAuthors;
        private boolean watermark = true;
        private int themeMode;

        private TextView toggleDates;
        private TextView toggleAuthors;
        private TextView toggleWatermark;
        private TextView toggleTheme;
        private TextView toggleFolder;
        private TextView btnPhoto;
        private TextView btnFile;
        private TextView btnSticker;
        private TextView btnSave;
        private TextView btnClose;
        private LinearLayout listContainer;

        EditorDialog(Activity activity, Object chatActivity, int account, long dialogId, ArrayList<ExportItem> items, int themeMode) {
            super(activity);
            this.activity = activity;
            this.chatActivity = chatActivity;
            this.account = account;
            this.dialogId = dialogId;
            this.items = items;
            this.themeMode = themeMode;
            buildUi();
        }

        private void buildUi() {
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            Context ctx = getContext();
            LinearLayout root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF151E29);
            bg.setCornerRadius(dp(ctx, 18f));
            root.setBackground(bg);
            int p = dp(ctx, 14f);
            root.setPadding(p, p, p, p);

            LinearLayout header = new LinearLayout(ctx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(ctx);
            title.setText("Экспорт сообщений в PNG");
            title.setTextColor(Color.WHITE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            btnClose = makeChip(ctx, "×", 0x22FFFFFF, Color.WHITE);
            btnClose.setOnClickListener(this);
            header.addView(btnClose);
            root.addView(header);

            TextView hint = new TextView(ctx);
            hint.setText("Нажми на сообщение: Показать → Скрыть текст → Исключить");
            hint.setTextColor(0xFF8C9CAC);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            hint.setPadding(0, dp(ctx, 4f), 0, dp(ctx, 8f));
            root.addView(hint);

            LinearLayout opts = new LinearLayout(ctx);
            opts.setOrientation(LinearLayout.HORIZONTAL);
            toggleDates = makeChip(ctx, "Даты", 0x3364B5F6, 0xFF64B5F6);
            toggleAuthors = makeChip(ctx, "Имена", 0x3364B5F6, 0xFF64B5F6);
            toggleWatermark = makeChip(ctx, "Метка", 0x3364B5F6, 0xFF64B5F6);
            toggleTheme = makeChip(ctx, themeMode == THEME_DARK ? "Тёмная" : "Светлая", 0x22FFFFFF, Color.WHITE);
            toggleFolder = makeChip(ctx, "Download".equals(getSaveFolderPref(ctx)) ? "Download" : "Pictures", 0x22FFFFFF, Color.WHITE);
            toggleDates.setOnClickListener(this);
            toggleAuthors.setOnClickListener(this);
            toggleWatermark.setOnClickListener(this);
            toggleTheme.setOnClickListener(this);
            toggleFolder.setOnClickListener(this);
            addSpaced(opts, toggleDates, dp(ctx, 5f));
            addSpaced(opts, toggleAuthors, dp(ctx, 5f));
            addSpaced(opts, toggleWatermark, dp(ctx, 5f));
            addSpaced(opts, toggleTheme, dp(ctx, 5f));
            opts.addView(toggleFolder);
            root.addView(opts);

            ScrollView scroll = new ScrollView(ctx);
            listContainer = new LinearLayout(ctx);
            listContainer.setOrientation(LinearLayout.VERTICAL);
            listContainer.setPadding(0, dp(ctx, 8f), 0, dp(ctx, 8f));
            scroll.addView(listContainer);
            int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.52f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH);
            slp.topMargin = dp(ctx, 6f);
            slp.bottomMargin = dp(ctx, 8f);
            root.addView(scroll, slp);

            LinearLayout actions = new LinearLayout(ctx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            btnPhoto = makeBtn(ctx, "Фото", 0xFF2B87D3);
            btnFile = makeBtn(ctx, "Файл", 0xFF3E6B89);
            btnSticker = makeBtn(ctx, "Стикер", 0xFF5D5AA6);
            btnSave = makeBtn(ctx, "Сохранить", 0xFF2ECC71);
            btnPhoto.setOnClickListener(this);
            btnFile.setOnClickListener(this);
            btnSticker.setOnClickListener(this);
            btnSave.setOnClickListener(this);
            addWeight(actions, btnPhoto, dp(ctx, 5f));
            addWeight(actions, btnFile, dp(ctx, 5f));
            addWeight(actions, btnSticker, dp(ctx, 5f));
            addWeight(actions, btnSave, 0);
            root.addView(actions);

            setContentView(root);
            Window w = getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                int sw = ctx.getResources().getDisplayMetrics().widthPixels;
                w.setLayout(sw - dp(ctx, 20f), ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            refreshList();
        }

        private void addSpaced(LinearLayout row, View v, int rightMargin) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = rightMargin;
            row.addView(v, lp);
        }

        private void addWeight(LinearLayout row, View v, int rightMargin) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = rightMargin;
            row.addView(v, lp);
        }

        private TextView makeChip(Context ctx, String txt, int bgCol, int fgCol) {
            TextView tv = new TextView(ctx);
            tv.setText(txt);
            tv.setTextColor(fgCol);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            tv.setPadding(dp(ctx, 10f), dp(ctx, 6f), dp(ctx, 10f), dp(ctx, 6f));
            GradientDrawable d = new GradientDrawable();
            d.setColor(bgCol);
            d.setCornerRadius(dp(ctx, 12f));
            tv.setBackground(d);
            return tv;
        }

        private TextView makeBtn(Context ctx, String txt, int bgCol) {
            TextView tv = new TextView(ctx);
            tv.setText(txt);
            tv.setTextColor(Color.WHITE);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setPadding(dp(ctx, 6f), dp(ctx, 10f), dp(ctx, 6f), dp(ctx, 10f));
            GradientDrawable d = new GradientDrawable();
            d.setColor(bgCol);
            d.setCornerRadius(dp(ctx, 12f));
            tv.setBackground(d);
            return tv;
        }

        private void styleToggle(TextView tv, boolean on) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(on ? 0x3364B5F6 : 0x1AFFFFFF);
            d.setCornerRadius(dp(getContext(), 12f));
            tv.setBackground(d);
            tv.setTextColor(on ? 0xFF64B5F6 : 0xFF9AA7B4);
        }

        private void refreshList() {
            styleToggle(toggleDates, !hideDates);
            styleToggle(toggleAuthors, !hideAuthors);
            styleToggle(toggleWatermark, watermark);
            toggleTheme.setText(themeMode == THEME_DARK ? "Тёмная" : "Светлая");

            Context ctx = getContext();
            listContainer.removeAllViews();
            for (int i = 0; i < items.size(); i++) {
                ExportItem it = items.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable bg = new GradientDrawable();
                if (it.state == STATE_EXCLUDE) {
                    bg.setColor(0x16FF5252);
                } else if (it.state == STATE_HIDE_TEXT) {
                    bg.setColor(0x28FFB74D);
                } else {
                    bg.setColor(it.isOut ? 0xFF23415E : 0xFF1E2D3D);
                }
                bg.setCornerRadius(dp(ctx, 10f));
                row.setBackground(bg);
                row.setPadding(dp(ctx, 10f), dp(ctx, 7f), dp(ctx, 10f), dp(ctx, 7f));

                String badge = it.state == STATE_EXCLUDE ? " [СКРЫТО]" : (it.state == STATE_HIDE_TEXT ? " [ТЕКСТ ЗАМАЗАН]" : "");
                TextView hdr = new TextView(ctx);
                hdr.setText((hideAuthors ? "Участник" : it.senderName) + (hideDates ? "" : " · " + it.timeStr) + badge);
                hdr.setTextColor(it.state == STATE_EXCLUDE ? 0xFFFF8A80 : (it.state == STATE_HIDE_TEXT ? 0xFFFFCC80 : 0xFF8FB8DE));
                hdr.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
                row.addView(hdr);

                TextView body = new TextView(ctx);
                String preview = !TextUtils.isEmpty(it.text) ? it.text : (it.mediaLabel != null ? "[" + it.mediaLabel + "]" : "");
                if (it.state == STATE_HIDE_TEXT) {
                    preview = "████████████████";
                }
                body.setText(preview);
                body.setMaxLines(2);
                body.setEllipsize(TextUtils.TruncateAt.END);
                body.setTextColor(it.state == STATE_EXCLUDE ? 0x77FFFFFF : Color.WHITE);
                body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
                row.addView(body);

                row.setOnClickListener(new ItemCycleClick(this, it));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(ctx, 6f);
                listContainer.addView(row, lp);
            }
        }

        private void doExport(int mode) {
            setButtonsEnabled(false);
            Toast.makeText(activity, "Рендер PNG…", Toast.LENGTH_SHORT).show();
            ArrayList<ExportItem> snapshot = new ArrayList<ExportItem>(items);
            IO.execute(new ExportTask(activity, account, dialogId, snapshot, hideDates, hideAuthors, watermark, themeMode, mode, this));
        }

        private void setButtonsEnabled(boolean on) {
            btnPhoto.setEnabled(on);
            btnFile.setEnabled(on);
            btnSticker.setEnabled(on);
            btnSave.setEnabled(on);
            float a = on ? 1f : 0.5f;
            btnPhoto.setAlpha(a);
            btnFile.setAlpha(a);
            btnSticker.setAlpha(a);
            btnSave.setAlpha(a);
        }

        @Override
        public void onClick(View v) {
            if (v == btnClose) {
                dismiss();
            } else if (v == toggleDates) {
                hideDates = !hideDates;
                refreshList();
            } else if (v == toggleAuthors) {
                hideAuthors = !hideAuthors;
                refreshList();
            } else if (v == toggleWatermark) {
                watermark = !watermark;
                refreshList();
            } else if (v == toggleTheme) {
                themeMode = themeMode == THEME_DARK ? THEME_LIGHT : THEME_DARK;
                refreshList();
            } else if (v == toggleFolder) {
                String next = "Download".equals(getSaveFolderPref(activity)) ? "Pictures" : "Download";
                setSaveFolderPref(activity, next);
                toggleFolder.setText(next);
            } else if (v == btnPhoto) {
                doExport(MODE_PHOTO);
            } else if (v == btnFile) {
                doExport(MODE_FILE);
            } else if (v == btnSticker) {
                doExport(MODE_STICKER);
            } else if (v == btnSave) {
                doExport(MODE_SAVE);
            }
        }
    }

    private static final class ItemCycleClick implements View.OnClickListener {
        private final EditorDialog dialog;
        private final ExportItem item;

        ItemCycleClick(EditorDialog dialog, ExportItem item) {
            this.dialog = dialog;
            this.item = item;
        }

        @Override
        public void onClick(View v) {
            item.state = (item.state + 1) % 3;
            dialog.refreshList();
        }
    }

    private static final class ExportTask implements Runnable {
        private final Activity activity;
        private final int account;
        private final long dialogId;
        private final ArrayList<ExportItem> items;
        private final boolean hideDates;
        private final boolean hideAuthors;
        private final boolean watermark;
        private final int themeMode;
        private final int mode;
        private final EditorDialog dialog;

        ExportTask(Activity activity, int account, long dialogId, ArrayList<ExportItem> items, boolean hideDates, boolean hideAuthors, boolean watermark, int themeMode, int mode, EditorDialog dialog) {
            this.activity = activity;
            this.account = account;
            this.dialogId = dialogId;
            this.items = items;
            this.hideDates = hideDates;
            this.hideAuthors = hideAuthors;
            this.watermark = watermark;
            this.themeMode = themeMode;
            this.mode = mode;
            this.dialog = dialog;
        }

        @Override
        public void run() {
            try {
                boolean sticker = mode == MODE_STICKER;
                int width = sticker ? 512 : 1080;
                File png = renderToPng(activity.getApplicationContext(), items, hideDates, hideAuthors, watermark && !sticker, themeMode, sticker, width);
                if (mode == MODE_SAVE) {
                    saveToGallery(activity.getApplicationContext(), png);
                    png.delete();
                }
                MAIN.post(new ExportDoneTask(activity, account, dialogId, png, mode, null, dialog));
            } catch (Throwable t) {
                Log.e(TAG, "export failed", t);
                MAIN.post(new ExportDoneTask(activity, account, dialogId, null, mode, t.getMessage(), dialog));
            }
        }
    }

    private static final class ExportDoneTask implements Runnable {
        private final Activity activity;
        private final int account;
        private final long dialogId;
        private final File png;
        private final int mode;
        private final String error;
        private final EditorDialog dialog;

        ExportDoneTask(Activity activity, int account, long dialogId, File png, int mode, String error, EditorDialog dialog) {
            this.activity = activity;
            this.account = account;
            this.dialogId = dialogId;
            this.png = png;
            this.mode = mode;
            this.error = error;
            this.dialog = dialog;
        }

        @Override
        public void run() {
            if (dialog != null) {
                dialog.setButtonsEnabled(true);
            }
            if (error != null) {
                Toast.makeText(activity, "Ошибка экспорта: " + error, Toast.LENGTH_LONG).show();
                return;
            }
            try {
                if (mode == MODE_SAVE) {
                    String fp = getSaveFolderPref(activity);
                    Toast.makeText(activity, "Сохранено в " + fp + "/NfGram", Toast.LENGTH_SHORT).show();
                } else if (mode == MODE_PHOTO) {
                    sendFileOrPhoto(account, dialogId, png, true);
                    Toast.makeText(activity, "Отправлено как фото", Toast.LENGTH_SHORT).show();
                } else {
                    sendFileOrPhoto(account, dialogId, png, false);
                    Toast.makeText(activity, mode == MODE_STICKER ? "Стикер-PNG отправлен" : "Файл PNG отправлен", Toast.LENGTH_SHORT).show();
                }
                if (dialog != null && dialog.isShowing()) {
                    dialog.dismiss();
                }
            } catch (Throwable t) {
                Log.e(TAG, "delivery failed", t);
                Toast.makeText(activity, "Ошибка отправки: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }
}
