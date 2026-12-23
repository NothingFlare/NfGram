/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 NotificationAvatars.kt ported from exteraGram 13.2.2 for NfGram 13.1.1 (classes9.dex).

*/

package com.red.nfgram.chat;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class NfGramNotifAvatars {
    private static final String TAG = "NfGramNotifAvatars";
    private static final long USER_OBJECT_OAUTH = 488041L;

    private static volatile boolean sInitOk;
    private static Field sCurrentAccountField;
    private static Field sWaitingForPasscodeField;
    private static Field sChatIdField;
    private static Field sUserIdField;
    private static Class<?> sChatCls;
    private static Class<?> sUserCls;
    private static Method sLoadRoundAvatar;
    private static Method sDp;
    private static Constructor<?> sAvatarDrawableCtor;
    private static Method sAvatarSetInfo;
    private static Method sAvatarSetBounds;
    private static Method sAvatarDraw;
    private static Method sIconCreateWithBitmap;
    private static Method sPersonSetIcon;

    private NfGramNotifAvatars() {}

    private static void ensureInit() throws Exception {
        if (sInitOk) {
            return;
        }
        Class<?> baseCtrlCls = Class.forName("org.telegram.messenger.BaseController");
        Field ca = baseCtrlCls.getDeclaredField("currentAccount");
        ca.setAccessible(true);

        Class<?> sharedCfgCls = Class.forName("org.telegram.messenger.SharedConfig");
        Field wfp = sharedCfgCls.getField("isWaitingForPasscodeEnter");

        Class<?> chatCls = Class.forName("org.telegram.tgnet.TLRPC$Chat");
        Field chatId = chatCls.getField("id");

        Class<?> userCls = Class.forName("org.telegram.tgnet.TLRPC$User");
        Field userId = userCls.getField("id");

        Class<?> personBuilderCls = Class.forName("androidx.core.app.Person$Builder");
        Class<?> iconCompatCls = Class.forName("androidx.core.graphics.drawable.IconCompat");
        Class<?> ncCls = Class.forName("org.telegram.messenger.NotificationsController");
        Method loadRound = ncCls.getMethod("loadRoundAvatar", long.class, File.class, personBuilderCls);

        Class<?> auCls = Class.forName("org.telegram.messenger.AndroidUtilities");
        Method dp = auCls.getMethod("dp", float.class);

        Class<?> tlObjCls = Class.forName("org.telegram.tgnet.TLObject");
        Class<?> avCls = Class.forName("org.telegram.ui.Components.AvatarDrawable");
        Constructor<?> avCtor = avCls.getConstructor();
        Method avSetInfo = avCls.getMethod("setInfo", int.class, tlObjCls);
        Method avSetBounds = avCls.getMethod("setBounds", int.class, int.class, int.class, int.class);
        Method avDraw = avCls.getMethod("draw", Canvas.class);

        Method iconCreate = iconCompatCls.getMethod("createWithBitmap", Bitmap.class);
        Method personSetIcon = personBuilderCls.getMethod("setIcon", iconCompatCls);

        sCurrentAccountField = ca;
        sWaitingForPasscodeField = wfp;
        sChatIdField = chatId;
        sUserIdField = userId;
        sChatCls = chatCls;
        sUserCls = userCls;
        sLoadRoundAvatar = loadRound;
        sDp = dp;
        sAvatarDrawableCtor = avCtor;
        sAvatarSetInfo = avSetInfo;
        sAvatarSetBounds = avSetBounds;
        sAvatarDraw = avDraw;
        sIconCreateWithBitmap = iconCreate;
        sPersonSetIcon = personSetIcon;
        sInitOk = true;
    }

    public static void loadAvatar(Object nc, Object peer, Object avatarObj, Object personBuilder) {
        if (Build.VERSION.SDK_INT < 28 || nc == null || personBuilder == null) {
            return;
        }
        try {
            ensureInit();
            if (sWaitingForPasscodeField.getBoolean(null)) {
                return;
            }
            long dialogId = 0L;
            if (peer != null) {
                if (sChatCls.isInstance(peer)) {
                    dialogId = -sChatIdField.getLong(peer);
                } else if (sUserCls.isInstance(peer)) {
                    dialogId = sUserIdField.getLong(peer);
                }
            }
            File avatar = (avatarObj instanceof File) ? (File) avatarObj : null;
            if (dialogId == USER_OBJECT_OAUTH || (avatar != null && avatar.exists())) {
                sLoadRoundAvatar.invoke(null, Long.valueOf(dialogId), avatar, personBuilder);
                return;
            }
            if (peer == null) {
                return;
            }
            int currentAccount = sCurrentAccountField.getInt(nc);
            int size = ((Integer) sDp.invoke(null, Float.valueOf(64f))).intValue();
            if (size <= 0) {
                return;
            }
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Object drawable = sAvatarDrawableCtor.newInstance();
            sAvatarSetInfo.invoke(drawable, Integer.valueOf(currentAccount), peer);
            sAvatarSetBounds.invoke(drawable, Integer.valueOf(0), Integer.valueOf(0), Integer.valueOf(size), Integer.valueOf(size));
            sAvatarDraw.invoke(drawable, new Canvas(bitmap));
            Object icon = sIconCreateWithBitmap.invoke(null, bitmap);
            sPersonSetIcon.invoke(personBuilder, icon);
        } catch (Throwable t) {
            Log.e(TAG, "loadAvatar failed", t);
        }
    }
}
