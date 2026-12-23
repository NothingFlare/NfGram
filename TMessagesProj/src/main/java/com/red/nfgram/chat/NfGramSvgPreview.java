/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Ported as a standalone reflection-backed helper for NfGram 13.1.1 (classes9.dex).

*/

package com.red.nfgram.chat;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

public final class NfGramSvgPreview {
    private static final String TAG = "NfGramSvg";
    public static final String THUMB_FILTER = "svg_document_thumb";
    public static final int IMAGE_TYPE_SVG_DOCUMENT = 6;
    public static final int MAX_FILE_SIZE = 16 * 1024 * 1024;

    private static final int VIEWER_SIZE = 2048;
    private static final int MAX_ELEMENTS = 20_000;
    private static final int MAX_DEPTH = 64;
    private static final int MAX_TEXT_LENGTH = 2 * 1024 * 1024;
    private static final int MAX_ATTRIBUTE_LENGTH = 256 * 1024;
    private static final int MAX_EMBEDDED_IMAGE_LENGTH = 2 * 1024 * 1024;
    private static final int MAX_EMBEDDED_IMAGE_PIXELS = 1_048_576;
    private static final int MAX_EMBEDDED_PIXELS = 2 * MAX_EMBEDDED_IMAGE_PIXELS;
    private static final int MAX_DRAWN_IMAGE_PIXELS = 16 * MAX_EMBEDDED_IMAGE_PIXELS;
    private static final int MAX_LAYER_PIXELS = 16 * MAX_EMBEDDED_IMAGE_PIXELS;
    private static final int MAX_RENDER_OPERATIONS = 200_000;
    private static final long MAX_RENDER_MILLIS = 1_500;
    private static final int CONTRAST_SAMPLE_SIZE = 64;
    private static final float MIN_TRANSPARENT_FRACTION = 0.05f;
    private static final float LIGHT_CONTENT_LUMINANCE = 0.7f;
    private static final float DARK_CONTENT_LUMINANCE = 0.3f;
    private static final int DARK_BACKDROP = 0xFF2B2B2B;
    private static final int LIGHT_BACKDROP = 0xFFF2F2F2;

    private static final Map<Object, Object> pendingThumbnails = new WeakHashMap<>();

    private static volatile boolean sInitDone;
    private static volatile boolean sInitOk;

    private static Class<?> sSvgCls;
    private static Method sSvgGetFromInputStream;
    private static Method sSvgGetDocWidth;
    private static Method sSvgGetDocHeight;
    private static Method sSvgGetDocViewBox;
    private static Method sSvgRenderToCanvas;
    private static java.lang.reflect.Constructor<?> sRenderOptionsCtor;
    private static Method sRenderOptionsViewPort;

    private static Class<?> sFileLoaderCls;
    private static Method sFileLoaderGetInstance;
    private static Method sFileLoaderGetDocumentFileName;
    private static Method sFileLoaderGetPathToMessage;
    private static Method sFileLoaderGetClosestPhotoSize;
    private static Method sFileLoaderGetFileDatabase;
    private static Method sFilePathDbGetQueue;
    private static Method sDispatchQueuePostRunnable;

    private static Class<?> sImageLocationCls;
    private static Method sImageLocationGetForPath;
    private static Method sImageLocationGetForDoc;
    private static Method sImageLocationGetForDocSize;
    private static Field sImageLocationImageType;
    private static Field sImageLocationPath;

    private static Class<?> sImageReceiverCls;
    private static Method sImageReceiverSetImage;
    private static Method sImageReceiverGetImageFilter;

    private static Class<?> sMessageObjectCls;
    private static Method sMsgGetDocument;
    private static Method sMsgNeedDrawBluredPreview;
    private static Method sMsgHasMediaSpoilers;
    private static Method sMsgCanPreviewDocument;
    private static Field sMsgIsMediaSpoilersRevealed;
    private static Field sMsgMediaExists;
    private static Field sMsgAttachPathExists;
    private static Field sMsgCurrentAccount;
    private static Field sMsgOwner;

    private static Field sDocMimeType;
    private static Field sDocSize;
    private static Field sDocThumbs;
    private static Field sMsgAttachPath;
    private static Class<?> sPhotoSizeEmptyCls;

    private static Method sAndroidDp;
    private static Method sAndroidRunOnUIThread;
    private static Field sAppContext;

    private NfGramSvgPreview() {}

    private static boolean ensureInit() {
        if (sInitDone) {
            return sInitOk;
        }
        synchronized (NfGramSvgPreview.class) {
            if (sInitDone) {
                return sInitOk;
            }
            try {
                sSvgCls = Class.forName("com.caverock.androidsvg.SVG");
                sSvgGetFromInputStream = sSvgCls.getMethod("getFromInputStream", InputStream.class);
                sSvgGetDocWidth = sSvgCls.getMethod("getDocumentWidth");
                sSvgGetDocHeight = sSvgCls.getMethod("getDocumentHeight");
                sSvgGetDocViewBox = sSvgCls.getMethod("getDocumentViewBox");
                Class<?> renderOptsCls = Class.forName("com.caverock.androidsvg.RenderOptions");
                sRenderOptionsCtor = renderOptsCls.getConstructor();
                sRenderOptionsViewPort = renderOptsCls.getMethod("viewPort", float.class, float.class, float.class, float.class);
                sSvgRenderToCanvas = sSvgCls.getMethod("renderToCanvas", Canvas.class, renderOptsCls);

                Class<?> docCls = Class.forName("org.telegram.tgnet.TLRPC$Document");
                Class<?> msgCls = Class.forName("org.telegram.tgnet.TLRPC$Message");
                Class<?> photoSizeCls = Class.forName("org.telegram.tgnet.TLRPC$PhotoSize");
                sPhotoSizeEmptyCls = Class.forName("org.telegram.tgnet.TLRPC$TL_photoSizeEmpty");

                sDocMimeType = docCls.getField("mime_type");
                sDocSize = docCls.getField("size");
                sDocThumbs = docCls.getField("thumbs");
                sMsgAttachPath = msgCls.getField("attachPath");

                sFileLoaderCls = Class.forName("org.telegram.messenger.FileLoader");
                sFileLoaderGetInstance = sFileLoaderCls.getMethod("getInstance", int.class);
                sFileLoaderGetDocumentFileName = sFileLoaderCls.getMethod("getDocumentFileName", docCls);
                sFileLoaderGetPathToMessage = sFileLoaderCls.getMethod("getPathToMessage", msgCls);
                sFileLoaderGetClosestPhotoSize = sFileLoaderCls.getMethod("getClosestPhotoSizeWithSize", ArrayList.class, int.class);
                sFileLoaderGetFileDatabase = sFileLoaderCls.getMethod("getFileDatabase");

                Class<?> fileDbCls = Class.forName("org.telegram.messenger.FilePathDatabase");
                sFilePathDbGetQueue = fileDbCls.getMethod("getQueue");
                Class<?> queueCls = Class.forName("org.telegram.messenger.DispatchQueue");
                sDispatchQueuePostRunnable = queueCls.getMethod("postRunnable", Runnable.class);

                sImageLocationCls = Class.forName("org.telegram.messenger.ImageLocation");
                sImageLocationGetForPath = sImageLocationCls.getMethod("getForPath", String.class);
                sImageLocationGetForDoc = sImageLocationCls.getMethod("getForDocument", docCls);
                sImageLocationGetForDocSize = sImageLocationCls.getMethod("getForDocument", photoSizeCls, docCls);
                sImageLocationImageType = sImageLocationCls.getField("imageType");
                sImageLocationPath = sImageLocationCls.getField("path");

                sImageReceiverCls = Class.forName("org.telegram.messenger.ImageReceiver");
                sImageReceiverSetImage = sImageReceiverCls.getMethod(
                        "setImage",
                        sImageLocationCls,
                        String.class,
                        sImageLocationCls,
                        String.class,
                        Drawable.class,
                        long.class,
                        String.class,
                        Object.class,
                        int.class
                );
                sImageReceiverGetImageFilter = sImageReceiverCls.getMethod("getImageFilter");

                sMessageObjectCls = Class.forName("org.telegram.messenger.MessageObject");
                sMsgGetDocument = sMessageObjectCls.getMethod("getDocument");
                sMsgNeedDrawBluredPreview = sMessageObjectCls.getMethod("needDrawBluredPreview");
                sMsgHasMediaSpoilers = sMessageObjectCls.getMethod("hasMediaSpoilers");
                sMsgCanPreviewDocument = sMessageObjectCls.getMethod("canPreviewDocument");
                sMsgIsMediaSpoilersRevealed = sMessageObjectCls.getField("isMediaSpoilersRevealed");
                sMsgMediaExists = sMessageObjectCls.getField("mediaExists");
                sMsgAttachPathExists = sMessageObjectCls.getField("attachPathExists");
                sMsgCurrentAccount = sMessageObjectCls.getField("currentAccount");
                sMsgOwner = sMessageObjectCls.getField("messageOwner");

                Class<?> androidUtils = Class.forName("org.telegram.messenger.AndroidUtilities");
                sAndroidDp = androidUtils.getMethod("dp", float.class);
                sAndroidRunOnUIThread = androidUtils.getMethod("runOnUIThread", Runnable.class);

                Class<?> appLoader = Class.forName("org.telegram.messenger.ApplicationLoader");
                sAppContext = appLoader.getField("applicationContext");

                sInitOk = true;
                Log.i(TAG, "init OK");
            } catch (Throwable t) {
                Log.e(TAG, "init failed", t);
                sInitOk = false;
            }
            sInitDone = true;
            return sInitOk;
        }
    }

    public static boolean isSvg(Object document) {
        if (document == null || !ensureInit()) {
            return false;
        }
        try {
            String mime = (String) sDocMimeType.get(document);
            if ("image/svg+xml".equalsIgnoreCase(mime)) {
                return true;
            }
            String fileName = (String) sFileLoaderGetDocumentFileName.invoke(null, document);
            if (fileName == null || fileName.length() < 4) {
                return false;
            }
            return fileName.regionMatches(true, fileName.length() - 4, ".svg", 0, 4);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Returns 1 if SVG within MAX_FILE_SIZE, 0 if SVG too large, -1 if not SVG. */
    public static int canPreviewSvgResult(Object document) {
        if (!isSvg(document)) {
            return -1;
        }
        try {
            long size = sDocSize.getLong(document);
            return size <= MAX_FILE_SIZE ? 1 : 0;
        } catch (Throwable t) {
            return -1;
        }
    }

    public static boolean isHidden(Object message) {
        if (message == null || !ensureInit()) {
            return false;
        }
        try {
            Object doc = sMsgGetDocument.invoke(message);
            if (!isSvg(doc)) {
                return false;
            }
            boolean blurred = Boolean.TRUE.equals(sMsgNeedDrawBluredPreview.invoke(message));
            if (blurred) {
                return true;
            }
            boolean spoilers = Boolean.TRUE.equals(sMsgHasMediaSpoilers.invoke(message));
            boolean revealed = sMsgIsMediaSpoilersRevealed.getBoolean(message);
            return spoilers && !revealed;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isThumbImage(Object receiver) {
        if (receiver == null || !ensureInit()) {
            return false;
        }
        try {
            Object filter = sImageReceiverGetImageFilter.invoke(receiver);
            return THUMB_FILTER.equals(filter);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isPhotoViewerSvgEligible(Object message) {
        if (message == null || !ensureInit()) {
            return false;
        }
        try {
            Object doc = sMsgGetDocument.invoke(message);
            return isSvg(doc);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean canPreviewInPhotoViewer(Object message) {
        if (message == null || !ensureInit()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(sMsgCanPreviewDocument.invoke(message)) && !isHidden(message);
        } catch (Throwable t) {
            return false;
        }
    }

    public static Object getImageLocation(Object message, Object allowDownloadObj) {
        boolean allowDownload = Boolean.TRUE.equals(allowDownloadObj);
        if (message == null || !ensureInit()) {
            return null;
        }
        try {
            Object doc = sMsgGetDocument.invoke(message);
            if (!isSvg(doc) || sDocSize.getLong(doc) > MAX_FILE_SIZE || isHidden(message)) {
                return null;
            }
            int account = sMsgCurrentAccount.getInt(message);
            Object owner = sMsgOwner.get(message);
            boolean mediaExists = sMsgMediaExists.getBoolean(message);
            boolean attachExists = sMsgAttachPathExists.getBoolean(message);

            File cached = null;
            if (mediaExists) {
                Object fl = sFileLoaderGetInstance.invoke(null, account);
                cached = (File) sFileLoaderGetPathToMessage.invoke(fl, owner);
            }

            Object location;
            if (attachExists) {
                String attachPath = (String) sMsgAttachPath.get(message);
                location = sImageLocationGetForPath.invoke(null, attachPath);
            } else if (cached != null && (!allowDownload || cached.exists())) {
                location = sImageLocationGetForPath.invoke(null, cached.getAbsolutePath());
            } else if (allowDownload) {
                location = sImageLocationGetForDoc.invoke(null, doc);
            } else {
                return null;
            }
            if (location != null) {
                sImageLocationImageType.setInt(location, IMAGE_TYPE_SVG_DOCUMENT);
            }
            return location;
        } catch (Throwable t) {
            Log.e(TAG, "getImageLocation failed", t);
            return null;
        }
    }

    public static boolean setThumbnail(Object receiver, Object message, Object thumbLocation, Object thumbFilter, Object thumb) {
        return setThumbnailInternal(receiver, message, thumbLocation, thumbFilter, thumb, false);
    }

    private static boolean setThumbnailInternal(Object receiver, Object message, Object thumbLocation, Object thumbFilter, Object thumb, boolean retried) {
        if (receiver == null || message == null || !ensureInit()) {
            return false;
        }
        synchronized (pendingThumbnails) {
            pendingThumbnails.remove(receiver);
        }
        Object location = getImageLocation(message, Boolean.FALSE);
        if (location == null) {
            return false;
        }
        try {
            String path = (String) sImageLocationPath.get(location);
            if (path != null && !new File(path).exists()) {
                if (!retried) {
                    synchronized (pendingThumbnails) {
                        pendingThumbnails.put(receiver, message);
                    }
                    int account = sMsgCurrentAccount.getInt(message);
                    Object fl = sFileLoaderGetInstance.invoke(null, account);
                    Object db = sFileLoaderGetFileDatabase.invoke(fl);
                    Object queue = sFilePathDbGetQueue.invoke(db);
                    RetryThumbnailTask task = new RetryThumbnailTask(receiver, message, thumbLocation, thumbFilter, thumb);
                    sDispatchQueuePostRunnable.invoke(queue, task);
                }
                return !retried;
            }
            Object useThumbLoc = thumbLocation;
            String useThumbFilter = (thumbFilter instanceof String) ? (String) thumbFilter : null;
            if (useThumbLoc == null) {
                Object doc = sMsgGetDocument.invoke(message);
                Object thumbs = sDocThumbs.get(doc);
                Object size = sFileLoaderGetClosestPhotoSize.invoke(null, thumbs, 320);
                if (size != null && !sPhotoSizeEmptyCls.isInstance(size)) {
                    useThumbLoc = sImageLocationGetForDocSize.invoke(null, size, doc);
                    useThumbFilter = "40_40";
                }
            }
            Drawable thumbDrawable = (thumb instanceof Drawable) ? (Drawable) thumb : null;
            sImageReceiverSetImage.invoke(receiver, location, THUMB_FILTER, useThumbLoc, useThumbFilter, thumbDrawable, 0L, null, message, 1);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "setThumbnail failed", t);
            return false;
        }
    }

    public static BitmapDrawable decode(Object fileObj, Object filterOrBool) {
        if (!(fileObj instanceof File) || !ensureInit()) {
            return null;
        }
        File file = (File) fileObj;
        if (!file.isFile() || file.length() > MAX_FILE_SIZE) {
            return null;
        }
        boolean thumbnail = false;
        if (filterOrBool instanceof Boolean) {
            thumbnail = ((Boolean) filterOrBool).booleanValue();
        } else if (filterOrBool instanceof String) {
            thumbnail = THUMB_FILTER.equals(filterOrBool);
        }

        Bitmap bitmap = null;
        try {
            Object svg = load(file);
            if (svg == null) {
                return null;
            }
            float sourceWidth = ((Float) sSvgGetDocWidth.invoke(svg)).floatValue();
            float sourceHeight = ((Float) sSvgGetDocHeight.invoke(svg)).floatValue();
            if (!(sourceWidth > 0 && sourceHeight > 0 && Float.isFinite(sourceWidth) && Float.isFinite(sourceHeight))) {
                RectF viewBox = (RectF) sSvgGetDocViewBox.invoke(svg);
                sourceWidth = viewBox != null ? viewBox.width() : 300f;
                sourceHeight = viewBox != null ? viewBox.height() : 150f;
            }
            if (!(sourceWidth > 0 && sourceHeight > 0 && Float.isFinite(sourceWidth) && Float.isFinite(sourceHeight))) {
                throw new PreviewLimitException("invalid viewport");
            }

            int size = thumbnail ? ((Integer) sAndroidDp.invoke(null, 68f)).intValue() : VIEWER_SIZE;
            float maxSide = Math.max(sourceWidth, sourceHeight);
            int width = Math.max(1, Math.round(size * (sourceWidth / maxSide)));
            int height = Math.max(1, Math.round(size * (sourceHeight / maxSide)));
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new PreviewCanvas(bitmap);
            canvas.scale(width / sourceWidth, height / sourceHeight);
            Object renderOpts = sRenderOptionsCtor.newInstance();
            sRenderOptionsViewPort.invoke(renderOpts, 0f, 0f, sourceWidth, sourceHeight);
            sSvgRenderToCanvas.invoke(svg, canvas, renderOpts);
            applyContrastBackdrop(bitmap);
            android.content.Context ctx = (android.content.Context) sAppContext.get(null);
            return new BitmapDrawable(ctx.getResources(), bitmap);
        } catch (Throwable e) {
            if (bitmap != null) {
                bitmap.recycle();
            }
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (!(cause instanceof PreviewLimitException) && !(e instanceof PreviewLimitException)) {
                Log.e(TAG, "decode failed: " + file.getName(), e);
            }
            return null;
        }
    }

    private static Object load(File file) throws Exception {
        FileInputStream input = new FileInputStream(file);
        try {
            validate(new BufferedInputStream(input));
            input.getChannel().position(0);
            return sSvgGetFromInputStream.invoke(null, input);
        } finally {
            try {
                input.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void applyContrastBackdrop(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        float scale = Math.min(1f, (float) CONTRAST_SAMPLE_SIZE / Math.max(width, height));
        int sampleWidth = Math.max(1, Math.round(width * scale));
        int sampleHeight = Math.max(1, Math.round(height * scale));
        Bitmap sample = scale < 1f ? Bitmap.createScaledBitmap(bitmap, sampleWidth, sampleHeight, true) : bitmap;
        int[] pixels = new int[sampleWidth * sampleHeight];
        sample.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight);
        if (sample != bitmap) {
            sample.recycle();
        }
        int transparent = 0;
        double weight = 0;
        double luminance = 0;
        for (int pixel : pixels) {
            int alpha = pixel >>> 24;
            if (alpha < 128) {
                transparent++;
            }
            if (alpha == 0) {
                continue;
            }
            float a = alpha / 255f;
            float r = ((pixel >> 16) & 0xFF) / 255f;
            float g = ((pixel >> 8) & 0xFF) / 255f;
            float b = (pixel & 0xFF) / 255f;
            luminance += (0.2126f * r + 0.7152f * g + 0.0722f * b) * a;
            weight += a;
        }
        float transparentFraction = (float) transparent / pixels.length;
        float contentLuminance = weight > 0 ? (float) (luminance / weight) : 0.5f;
        int backdrop = 0;
        if (transparentFraction >= MIN_TRANSPARENT_FRACTION) {
            if (contentLuminance >= LIGHT_CONTENT_LUMINANCE) {
                backdrop = DARK_BACKDROP;
            } else if (contentLuminance <= DARK_CONTENT_LUMINANCE) {
                backdrop = LIGHT_BACKDROP;
            }
        }
        if (backdrop != 0) {
            new Canvas(bitmap).drawColor(backdrop, PorterDuff.Mode.DST_OVER);
        }
    }

    private static void validate(BufferedInputStream input) throws Exception {
        input.mark(2);
        if (input.read() == 0x1f && input.read() == 0x8b) {
            throw new PreviewLimitException("compressed SVG");
        }
        input.reset();
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(input, null);
        int elements = 0;
        long textLength = 0;
        long embeddedPixels = 0;
        for (int event = parser.nextToken(); event != XmlPullParser.END_DOCUMENT; event = parser.nextToken()) {
            if (event == XmlPullParser.DOCDECL) {
                String declaration = parser.getText();
                if (declaration == null || declaration.indexOf('[') >= 0) {
                    throw new PreviewLimitException("internal document declaration");
                }
            } else if (event == XmlPullParser.START_TAG) {
                if (++elements > MAX_ELEMENTS || parser.getDepth() > MAX_DEPTH) {
                    throw new PreviewLimitException("XML complexity");
                }
                String name = parser.getName();
                if ("pattern".equals(name)) {
                    throw new PreviewLimitException("pattern rendering");
                }
                for (int i = 0; i < parser.getAttributeCount(); i++) {
                    String value = parser.getAttributeValue(i);
                    if ("image".equals(name) && "href".equals(parser.getAttributeName(i))) {
                        embeddedPixels += getEmbeddedImagePixels(value.trim());
                        if (embeddedPixels > MAX_EMBEDDED_PIXELS) {
                            throw new PreviewLimitException("combined embedded image pixels");
                        }
                    } else {
                        if (value.length() > MAX_ATTRIBUTE_LENGTH) {
                            throw new PreviewLimitException("attribute size");
                        }
                        textLength += value.length();
                    }
                }
            } else if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) {
                textLength += parser.getText().length();
            }
            if (textLength > MAX_TEXT_LENGTH) {
                throw new PreviewLimitException("XML text size");
            }
        }
    }

    private static long getEmbeddedImagePixels(String href) {
        int comma = href.indexOf(',');
        if (!href.startsWith("data:image/") || comma < 12 || !href.regionMatches(comma - 7, ";base64", 0, 7)
                || href.length() - comma - 1 > MAX_EMBEDDED_IMAGE_LENGTH) {
            throw new PreviewLimitException("embedded image source or encoded size");
        }
        byte[] data = Base64.decode(href.substring(comma + 1), Base64.DEFAULT);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        long pixels = (long) options.outWidth * options.outHeight;
        if (options.outWidth <= 0 || options.outHeight <= 0 || pixels > MAX_EMBEDDED_IMAGE_PIXELS) {
            throw new PreviewLimitException("embedded image dimensions");
        }
        return pixels;
    }

    private static final class RetryThumbnailTask implements Runnable {
        private final Object receiver;
        private final Object message;
        private final Object thumbLocation;
        private final Object thumbFilter;
        private final Object thumb;

        RetryThumbnailTask(Object receiver, Object message, Object thumbLocation, Object thumbFilter, Object thumb) {
            this.receiver = receiver;
            this.message = message;
            this.thumbLocation = thumbLocation;
            this.thumbFilter = thumbFilter;
            this.thumb = thumb;
        }

        @Override
        public void run() {
            try {
                if (sAndroidRunOnUIThread != null) {
                    sAndroidRunOnUIThread.invoke(null, new ApplyThumbnailTask(receiver, message, thumbLocation, thumbFilter, thumb));
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class ApplyThumbnailTask implements Runnable {
        private final Object receiver;
        private final Object message;
        private final Object thumbLocation;
        private final Object thumbFilter;
        private final Object thumb;

        ApplyThumbnailTask(Object receiver, Object message, Object thumbLocation, Object thumbFilter, Object thumb) {
            this.receiver = receiver;
            this.message = message;
            this.thumbLocation = thumbLocation;
            this.thumbFilter = thumbFilter;
            this.thumb = thumb;
        }

        @Override
        public void run() {
            Object pending;
            synchronized (pendingThumbnails) {
                pending = pendingThumbnails.get(receiver);
            }
            if (pending == message) {
                setThumbnailInternal(receiver, message, thumbLocation, thumbFilter, thumb, true);
            }
        }
    }

    private static final class PreviewCanvas extends Canvas {
        private final long deadline = SystemClock.uptimeMillis() + MAX_RENDER_MILLIS;
        private final long bitmapPixels;
        private final ArrayDeque<Integer> layers = new ArrayDeque<>();
        private int operations;
        private long drawnImagePixels;

        PreviewCanvas(Bitmap bitmap) {
            super(bitmap);
            bitmapPixels = (long) bitmap.getWidth() * bitmap.getHeight();
        }

        private void checkRenderBudget() {
            if (++operations > MAX_RENDER_OPERATIONS || getSaveCount() > MAX_DEPTH * 2 || SystemClock.uptimeMillis() > deadline) {
                throw new PreviewLimitException("render budget");
            }
        }

        private void checkLayerBudget() {
            checkRenderBudget();
            int count = getSaveCount();
            while (!layers.isEmpty() && layers.peek() >= count) {
                layers.pop();
            }
            if (bitmapPixels * (layers.size() + 1) > MAX_LAYER_PIXELS) {
                throw new PreviewLimitException("compositing layers");
            }
            layers.push(count);
        }

        @Override
        public int save() {
            checkRenderBudget();
            return super.save();
        }

        @SuppressWarnings("unused")
        public int save(int saveFlags) {
            checkRenderBudget();
            return super.save();
        }

        @Override
        public void drawPath(Path path, Paint paint) {
            checkRenderBudget();
            super.drawPath(path, paint);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int saveLayer(RectF bounds, Paint paint, int saveFlags) {
            checkLayerBudget();
            return super.saveLayer(bounds, paint, saveFlags);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int saveLayerAlpha(RectF bounds, int alpha, int saveFlags) {
            checkLayerBudget();
            return super.saveLayerAlpha(bounds, alpha, saveFlags);
        }

        @Override
        public void drawBitmap(Bitmap bitmap, float left, float top, Paint paint) {
            checkRenderBudget();
            drawnImagePixels += (long) bitmap.getWidth() * bitmap.getHeight();
            if (drawnImagePixels > MAX_DRAWN_IMAGE_PIXELS) {
                throw new PreviewLimitException("repeated embedded images");
            }
            super.drawBitmap(bitmap, left, top, paint);
        }
    }

    private static final class PreviewLimitException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        PreviewLimitException(String message) {
            super(message);
        }
    }
}
