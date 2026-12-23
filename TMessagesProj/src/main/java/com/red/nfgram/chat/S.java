/*

 NfGram 13.1.1 -> classes9.dex compact static bridge for surgical patches
 (SVG document preview & inline superscript powers from exteraGram 13.2.2).

 Copyright @exteraGram, 2022-2026 (GNU GPL v. 3 or later).

*/

package com.red.nfgram.chat;

import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class S {
    private static final String TAG = "NfGramS";

    private static volatile boolean sInitDone;
    private static Field sCiFinalFilePath;
    private static Field sCiFilter;
    private static Field sCiImageType;
    private static Field sCiImageLocation;
    private static Field sIlDocument;
    private static Class<?> sThemeDocCls;
    private static java.lang.reflect.Constructor<?> sThemePreviewCtor;

    private static Field sSdProgressView;
    private static Field sSdDownloadedSize;
    private static Method sSdUpdateFileExistIcon;
    private static Method sSdUpdateDateView;
    private static Method sLpvSetProgress;

    private static Class<?> sMathParserCls;
    private static java.lang.reflect.Constructor<?> sMathParserCtor;
    private static Method sMathParserParse;
    private static Class<?> sSdCls;
    private static Field sSdThumbView;
    private static Field sSdExtView;
    private static Field sSdPlaceholderView;
    private static Field sSdMessage;
    private static Method sBivGetImageReceiver;
    private static Method sBivSetImageBitmap;
    private static Field sMoStrippedThumb;
    private static Class<?> sPhotoSizeEmptyCls;
    private static Method sFlGetClosestPhotoSize;
    private static Field sDocThumbs;

    private static Class<?> sCmCls;
    private static Field sCmPhotoImage;
    private static Field sCmCurPhoto;
    private static Field sCmCurPhotoThumb;
    private static Field sCmCurPhotoFilter;
    private static Field sCmCurPhotoStripped;
    private static Field sCmCurMsg;
    private static Method sImgLocGetForObject;
    private static Method sImgRecSetImage;
    private static Class<?> sImgLocCls;
    private static Class<?> sTlObjCls;
    private static Class<?> sPhotoSizeCls;
    private static Field sMoPhotoThumbsObject;
    private static Method sMoGetDocument;

    private S() {}

    private static void initCacheImage() throws Exception {
        if (sCiFinalFilePath != null) {
            return;
        }
        Class<?> ciCls = Class.forName("org.telegram.messenger.ImageLoader$CacheImage");
        sCiFinalFilePath = ciCls.getDeclaredField("finalFilePath");
        sCiFinalFilePath.setAccessible(true);
        sCiFilter = ciCls.getDeclaredField("filter");
        sCiFilter.setAccessible(true);
        sCiImageType = ciCls.getDeclaredField("imageType");
        sCiImageType.setAccessible(true);
        sCiImageLocation = ciCls.getDeclaredField("imageLocation");
        sCiImageLocation.setAccessible(true);
        Class<?> ilCls = Class.forName("org.telegram.messenger.ImageLocation");
        sIlDocument = ilCls.getField("document");
        sThemeDocCls = Class.forName("org.telegram.messenger.DocumentObject$ThemeDocument");
        Class<?> tpdCls = Class.forName("org.telegram.ui.Components.ThemePreviewDrawable");
        sThemePreviewCtor = tpdCls.getConstructor(File.class, sThemeDocCls);
    }

    private static void initSharedDoc() throws Exception {
        if (sSdThumbView != null) {
            return;
        }
        sSdCls = Class.forName("org.telegram.ui.Cells.SharedDocumentCell");
        sSdThumbView = sSdCls.getDeclaredField("thumbImageView");
        sSdThumbView.setAccessible(true);
        sSdExtView = sSdCls.getDeclaredField("extTextView");
        sSdExtView.setAccessible(true);
        sSdPlaceholderView = sSdCls.getDeclaredField("placeholderImageView");
        sSdPlaceholderView.setAccessible(true);
        sSdMessage = sSdCls.getDeclaredField("message");
        sSdMessage.setAccessible(true);
        sSdProgressView = sSdCls.getDeclaredField("progressView");
        sSdProgressView.setAccessible(true);
        sSdDownloadedSize = sSdCls.getDeclaredField("downloadedSize");
        sSdDownloadedSize.setAccessible(true);
        sSdUpdateFileExistIcon = sSdCls.getMethod("updateFileExistIcon", boolean.class);
        sSdUpdateDateView = sSdCls.getDeclaredMethod("updateDateView");
        sSdUpdateDateView.setAccessible(true);
        Class<?> lpvCls = Class.forName("org.telegram.ui.Components.LineProgressView");
        sLpvSetProgress = lpvCls.getMethod("setProgress", float.class, boolean.class);
        Class<?> bivCls = Class.forName("org.telegram.ui.Components.BackupImageView");
        sBivGetImageReceiver = bivCls.getMethod("getImageReceiver");
        sBivSetImageBitmap = bivCls.getMethod("setImageBitmap", android.graphics.Bitmap.class);
        Class<?> moCls = Class.forName("org.telegram.messenger.MessageObject");
        sMoStrippedThumb = moCls.getField("strippedThumb");
        if (sMoGetDocument == null) {
            sMoGetDocument = moCls.getMethod("getDocument");
        }
        sPhotoSizeEmptyCls = Class.forName("org.telegram.tgnet.TLRPC$TL_photoSizeEmpty");
        Class<?> docCls = Class.forName("org.telegram.tgnet.TLRPC$Document");
        sDocThumbs = docCls.getField("thumbs");
        Class<?> flCls = Class.forName("org.telegram.messenger.FileLoader");
        sFlGetClosestPhotoSize = flCls.getMethod("getClosestPhotoSizeWithSize", java.util.ArrayList.class, int.class);
    }

    private static void initChatCell() throws Exception {
        if (sCmPhotoImage != null) {
            return;
        }
        sCmCls = Class.forName("org.telegram.ui.Cells.ChatMessageCell");
        sCmPhotoImage = sCmCls.getDeclaredField("photoImage");
        sCmPhotoImage.setAccessible(true);
        sCmCurPhoto = sCmCls.getDeclaredField("currentPhotoObject");
        sCmCurPhoto.setAccessible(true);
        sCmCurPhotoThumb = sCmCls.getDeclaredField("currentPhotoObjectThumb");
        sCmCurPhotoThumb.setAccessible(true);
        sCmCurPhotoFilter = sCmCls.getDeclaredField("currentPhotoFilter");
        sCmCurPhotoFilter.setAccessible(true);
        sCmCurPhotoStripped = sCmCls.getDeclaredField("currentPhotoObjectThumbStripped");
        sCmCurPhotoStripped.setAccessible(true);
        sCmCurMsg = sCmCls.getDeclaredField("currentMessageObject");
        sCmCurMsg.setAccessible(true);
        sImgLocCls = Class.forName("org.telegram.messenger.ImageLocation");
        sTlObjCls = Class.forName("org.telegram.tgnet.TLObject");
        sPhotoSizeCls = Class.forName("org.telegram.tgnet.TLRPC$PhotoSize");
        sImgLocGetForObject = sImgLocCls.getMethod("getForObject", sPhotoSizeCls, sTlObjCls);
        Class<?> irCls = Class.forName("org.telegram.messenger.ImageReceiver");
        sImgRecSetImage = irCls.getMethod(
                "setImage",
                sImgLocCls, String.class, sImgLocCls, String.class,
                Drawable.class, long.class, String.class, Object.class, int.class
        );
        Class<?> moCls = Class.forName("org.telegram.messenger.MessageObject");
        sMoPhotoThumbsObject = moCls.getField("photoThumbsObject");
        if (sMoGetDocument == null) {
            sMoGetDocument = moCls.getMethod("getDocument");
        }
    }

    /** MessageObject.canPreviewDocument SVG check: 1=ok, 0=too big, -1=not svg. */
    public static int c(Object doc) {
        return NfGramSvgPreview.canPreviewSvgResult(doc);
    }

    /** ImageLoader$CacheOutTask SVG (6) and ThemePreview (5) decode from CacheImage. */
    public static Object d(Object cacheImage) {
        if (cacheImage == null) {
            return null;
        }
        try {
            initCacheImage();
            int imageType = sCiImageType.getInt(cacheImage);
            File f = (File) sCiFinalFilePath.get(cacheImage);
            if (imageType == NfGramSvgPreview.IMAGE_TYPE_SVG_DOCUMENT) {
                String filter = (String) sCiFilter.get(cacheImage);
                return NfGramSvgPreview.decode(f, filter);
            }
            if (imageType == 5) {
                Object loc = sCiImageLocation.get(cacheImage);
                Object doc = loc != null ? sIlDocument.get(loc) : null;
                if (doc != null && sThemeDocCls.isInstance(doc)) {
                    return sThemePreviewCtor.newInstance(f, doc);
                }
            }
            return null;
        } catch (Throwable t) {
            Log.e(TAG, "d failed", t);
            return null;
        }
    }

    /** PhotoViewer dispatch: mode 0=isSvg(msg), 1=isHidden(msg), 2=getImageLocation(msg,true), 3=canPreviewInPV(msg). */
    public static Object p(Object msg, Object modeObj) {
        int mode = (modeObj instanceof Integer) ? ((Integer) modeObj).intValue() : 0;
        if (mode == 0) {
            return Boolean.valueOf(NfGramSvgPreview.isPhotoViewerSvgEligible(msg));
        } else if (mode == 1) {
            return Boolean.valueOf(NfGramSvgPreview.isHidden(msg));
        } else if (mode == 2) {
            return NfGramSvgPreview.getImageLocation(msg, Boolean.TRUE);
        } else if (mode == 3) {
            return Boolean.valueOf(NfGramSvgPreview.canPreviewInPhotoViewer(msg));
        }
        return null;
    }

    /** SharedDocumentCell.setDocument: returns true if SVG handled OR empty-thumb placeholder set; false to run normal thumb path. */
    public static boolean s(Object cell, Object msg, Object thumb) {
        try {
            initSharedDoc();
            View thumbView = (View) sSdThumbView.get(cell);
            Object receiver = sBivGetImageReceiver.invoke(thumbView);
            Object stripped = sMoStrippedThumb.get(msg);
            if (NfGramSvgPreview.setThumbnail(receiver, msg, null, null, stripped)) {
                thumbView.setVisibility(View.VISIBLE);
                return true;
            }
            if (thumb == null || sPhotoSizeEmptyCls.isInstance(thumb)) {
                thumbView.setVisibility(View.INVISIBLE);
                sBivSetImageBitmap.invoke(thumbView, (Object) null);
                TextView ext = (TextView) sSdExtView.get(cell);
                ImageView ph = (ImageView) sSdPlaceholderView.get(cell);
                ext.setAlpha(1.0f);
                ph.setAlpha(1.0f);
                return true;
            }
            return false;
        } catch (Throwable t) {
            Log.e(TAG, "s failed", t);
            return false;
        }
    }

    /** SharedDocumentCell.onSuccessDownload hook (full body). */
    public static void o(Object cell) {
        try {
            initSharedDoc();
            Object pv = sSdProgressView.get(cell);
            sLpvSetProgress.invoke(pv, 1.0f, Boolean.TRUE);
            Object msg = sSdMessage.get(cell);
            if (msg != null) {
                View thumbView = (View) sSdThumbView.get(cell);
                Object receiver = sBivGetImageReceiver.invoke(thumbView);
                Object stripped = sMoStrippedThumb.get(msg);
                if (NfGramSvgPreview.setThumbnail(receiver, msg, null, null, stripped)) {
                    thumbView.setVisibility(View.VISIBLE);
                }
            }
            sSdUpdateFileExistIcon.invoke(cell, Boolean.TRUE);
            sSdDownloadedSize.setLong(cell, 0L);
            sSdUpdateDateView.invoke(cell);
        } catch (Throwable t) {
            Log.e(TAG, "o failed", t);
        }
    }

    /** ChatMessageCell.createDocumentLayout hook (replaces photoImage.setImage block). */
    public static void t(Object cell, Object msg) {
        try {
            initChatCell();
            Object photoImage = sCmPhotoImage.get(cell);
            Object thumbsObj = sMoPhotoThumbsObject.get(msg);
            Object curThumb = sCmCurPhotoThumb.get(cell);
            Object thumbLoc = sImgLocGetForObject.invoke(null, curThumb, thumbsObj);
            String filter = (String) sCmCurPhotoFilter.get(cell);
            Drawable stripped = (Drawable) sCmCurPhotoStripped.get(cell);
            if (NfGramSvgPreview.setThumbnail(photoImage, msg, thumbLoc, filter, stripped)) {
                return;
            }
            Object curPhoto = sCmCurPhoto.get(cell);
            Object photoLoc = sImgLocGetForObject.invoke(null, curPhoto, thumbsObj);
            sImgRecSetImage.invoke(photoImage, photoLoc, "86_86", thumbLoc, filter, stripped, 0L, null, msg, 1);
        } catch (Throwable t) {
            Log.e(TAG, "t failed", t);
        }
    }

    /** ChatMessageCell.getIconForCurrentState: returns true if photoImage is showing an SVG thumbnail or curPhoto/curThumb != null. */
    public static boolean i(Object cell) {
        try {
            initChatCell();
            if (sCmCurPhoto.get(cell) != null || sCmCurPhotoThumb.get(cell) != null) {
                return true;
            }
            Object photoImage = sCmPhotoImage.get(cell);
            return NfGramSvgPreview.isThumbImage(photoImage);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Unified classes6/classes7 UI dispatcher (SharedDocumentCell, ChatMessageCell, QuickMenus, ReactionsEdit, ProfileColor). */
    public static boolean u(Object cell, Object msg) {
        if (cell == null) {
            return false;
        }
        try {
            if (cell == msg) {
                String cn = cell.getClass().getName();
                if ("org.telegram.ui.Components.ChatActivityEnterView".equals(cn)) {
                    NfGramQuickMenus.onSetDialogIdHook(cell);
                    return false;
                }
                if ("org.telegram.ui.ChatReactionsEditActivity".equals(cn)) {
                    NfGramReactionsEdit.onCreateViewTail(cell);
                    return false;
                }
                if ("org.telegram.ui.ProfileActivity".equals(cn)) {
                    NfGramProfileColor.onResumeTail(cell);
                    return false;
                }
            }
            if (msg instanceof android.graphics.Canvas && cell.getClass().getName().endsWith("$PagerIndicatorView")) {
                NfGramProfileEnhance.drawAnimatedCounter(cell, (android.graphics.Canvas) msg);
                return false;
            }
            if (sSdCls == null) {
                initSharedDoc();
            }
            if (sSdCls.isInstance(cell)) {
                if (msg == null || msg instanceof String) {
                    o(cell);
                    return false;
                }
                Object doc = sMoGetDocument.invoke(msg);
                Object thumbs = doc != null ? sDocThumbs.get(doc) : null;
                Object thumb = thumbs != null ? sFlGetClosestPhotoSize.invoke(null, thumbs, 40) : null;
                return s(cell, msg, thumb);
            }
            if (sCmCls == null) {
                initChatCell();
            }
            if (sCmCls.isInstance(cell)) {
                if (msg == null) {
                    return i(cell);
                }
                t(cell, msg);
                return false;
            }
            return false;
        } catch (Throwable t) {
            Log.e(TAG, "u failed", t);
            return false;
        }
    }

    /** NotificationsController avatar fallback with AvatarDrawable initials (exteraGram 13.2.2). */
    public static void a(Object nc, Object peer, Object avatar, Object personBuilder) {
        NfGramNotifAvatars.loadAvatar(nc, peer, avatar, personBuilder);
    }

    /** Unified classes4.dex dispatcher: math evaluate, widest back camera, lens ratio snap, concurrent pair, capture callback, lens switcher. */
    public static Object e(Object expr, Object options) {
        if (expr == null) {
            return null;
        }
        if (!(expr instanceof CharSequence)) {
            if (expr == options) {
                return Integer.valueOf(NfGramPlugins.getAnalysisMaxSeverity(expr));
            }
            if (expr instanceof Float && options instanceof Boolean) {
                return Float.valueOf(NfGramCamera.snapToNiceRatio(((Float) expr).floatValue()));
            }
            if (options == null) {
                return NfGramCamera.selectSingleCamera(expr);
            }
            if (options == Boolean.FALSE) {
                return NfGramCamera.finishPreviewBuild(expr);
            }
            if (options instanceof Float) {
                NfGramCamera.setZoomRatio(expr, ((Float) options).floatValue());
                return null;
            }
            return NfGramCamera.tryBindConcurrentCameras(expr, options == Boolean.TRUE ? null : options);
        }
        if (options == null) {
            return null;
        }
        try {
            if (sMathParserParse == null) {
                Class<?> parserCls = Class.forName("com.exteragram.messenger.inline.math.MathExpression$Parser");
                Class<?> optsCls = Class.forName("com.exteragram.messenger.inline.math.MathOptions");
                java.lang.reflect.Constructor<?> ctor = parserCls.getDeclaredConstructor(CharSequence.class, optsCls);
                ctor.setAccessible(true);
                Method parse = parserCls.getDeclaredMethod("parse");
                parse.setAccessible(true);
                sMathParserCls = parserCls;
                sMathParserCtor = ctor;
                sMathParserParse = parse;
            }
            Object norm = NfGramInlineMath.normalize(expr);
            Object parser = sMathParserCtor.newInstance(norm, options);
            return sMathParserParse.invoke(parser);
        } catch (java.lang.reflect.InvocationTargetException ite) {
            Throwable cause = ite.getCause();
            if (cause == null || !"com.exteragram.messenger.inline.math.MathExpression$MathParseError".equals(cause.getClass().getName())) {
                Log.e(TAG, "e parse failed", cause != null ? cause : ite);
            }
            return null;
        } catch (Throwable t) {
            Log.e(TAG, "e failed", t);
            return null;
        }
    }
}
