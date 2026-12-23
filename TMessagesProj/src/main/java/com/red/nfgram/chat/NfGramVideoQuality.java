/*
 * Copyright (C) 2026 NothingFlare
 *
 * Licensed under GNU GPLv3.
 */

package com.red.nfgram.chat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;

public class NfGramVideoQuality {
    private static final String BADGE_TAG = "nfgram_video_quality_badge";
    private static final Handler uiHandler = new Handler(Looper.getMainLooper());
    private static final Runnable attachTask = new AttachTask(0);

    private static Class<?> photoViewerCls = null;
    private static Method getInstanceMethod = null;
    private static Method isVisibleMethod = null;
    private static Field actionBarField = null;
    private static Field windowViewField = null;
    private static Field isCurrentVideoField = null;
    private static Field videoPlayerField = null;
    private static Field videoWidthField = null;
    private static Field videoHeightField = null;
    private static Field currentMessageObjectField = null;
    private static Field centerImageField = null;
    private static Field menuField = null;
    private static boolean fieldsLookedUp = false;

    private static QualityPreDrawListener preDrawListener = null;
    private static WeakReference<View> observedViewRef = null;

    public static void scheduleAttach() {
        uiHandler.removeCallbacks(attachTask);
        uiHandler.post(attachTask);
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

    private static boolean ensureLookedUp() {
        if (fieldsLookedUp) {
            return getInstanceMethod != null;
        }
        fieldsLookedUp = true;
        try {
            photoViewerCls = Class.forName("org.telegram.ui.PhotoViewer");
            getInstanceMethod = photoViewerCls.getMethod("getInstance");
            try { isVisibleMethod = photoViewerCls.getMethod("isVisible"); } catch (Throwable ignored) {}
            actionBarField = findField(photoViewerCls, "actionBar");
            windowViewField = findField(photoViewerCls, "windowView");
            isCurrentVideoField = findField(photoViewerCls, "isCurrentVideo");
            videoPlayerField = findField(photoViewerCls, "videoPlayer");
            videoWidthField = findField(photoViewerCls, "videoWidth");
            videoHeightField = findField(photoViewerCls, "videoHeight");
            currentMessageObjectField = findField(photoViewerCls, "currentMessageObject");
            centerImageField = findField(photoViewerCls, "centerImage");
        } catch (Throwable ignored) {
            getInstanceMethod = null;
        }
        return getInstanceMethod != null;
    }

    private static Object getPhotoViewerInstance() {
        if (!ensureLookedUp()) return null;
        try {
            return getInstanceMethod.invoke(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isPhotoViewerVisible(Object pv) {
        if (pv == null) return false;
        try {
            if (isVisibleMethod != null) {
                return Boolean.TRUE.equals(isVisibleMethod.invoke(pv));
            }
            Field visF = findField(pv.getClass(), "isVisible");
            return visF != null && visF.getBoolean(pv);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void detachPreDraw() {
        if (preDrawListener != null && observedViewRef != null) {
            View old = observedViewRef.get();
            if (old != null) {
                ViewTreeObserver vto = old.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDrawListener);
                }
            }
        }
        preDrawListener = null;
        observedViewRef = null;
    }

    private static boolean attachIfOpen() {
        Object pv = getPhotoViewerInstance();
        if (pv == null || !isPhotoViewerVisible(pv)) {
            return false;
        }
        try {
            // Restore windowView.setClipChildren(false) replaced by our 6-byte hook in PhotoViewer.openPhoto
            if (windowViewField != null) {
                Object wvObj = windowViewField.get(pv);
                if (wvObj instanceof ViewGroup) {
                    ((ViewGroup) wvObj).setClipChildren(false);
                }
            }
            if (actionBarField == null) return false;
            Object abObj = actionBarField.get(pv);
            if (!(abObj instanceof ViewGroup)) return false;
            ViewGroup actionBar = (ViewGroup) abObj;

            if (menuField == null) {
                menuField = findField(actionBar.getClass(), "menu");
            }

            View existing = actionBar.findViewWithTag(BADGE_TAG);
            VideoQualityBadgeView badge;
            if (existing instanceof VideoQualityBadgeView) {
                badge = (VideoQualityBadgeView) existing;
            } else {
                badge = new VideoQualityBadgeView(actionBar.getContext());
                badge.setTag(BADGE_TAG);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT
                );
                actionBar.addView(badge, lp);
            }

            View oldObs = observedViewRef != null ? observedViewRef.get() : null;
            if (oldObs != actionBar || preDrawListener == null) {
                detachPreDraw();
                ViewTreeObserver vto = actionBar.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    preDrawListener = new QualityPreDrawListener(pv, actionBar, badge);
                    vto.addOnPreDrawListener(preDrawListener);
                    observedViewRef = new WeakReference<View>(actionBar);
                }
            }
            badge.updateFromPhotoViewer(pv, actionBar);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String classifyQuality(int w, int h) {
        int shortSide = Math.min(w, h);
        int longSide = Math.max(w, h);
        if (shortSide >= 4200 || longSide >= 7500) return "8K";
        if (shortSide >= 2100 || longSide >= 3760) return "4K";
        if (shortSide >= 1400 || longSide >= 2500) return "2K";
        if (shortSide >= 1040 || longSide >= 1860) return "Full HD";
        if (shortSide >= 700 || longSide >= 1240) return "HD";
        if (shortSide >= 460 || longSide >= 820) return "SD";
        if (shortSide >= 340 || longSide >= 600) return "360p";
        if (shortSide >= 220 || longSide >= 400) return "240p";
        return shortSide + "p";
    }

    private static final class AttachTask implements Runnable {
        private final int attempt;

        AttachTask(int attempt) {
            this.attempt = attempt;
        }

        @Override
        public void run() {
            if (!attachIfOpen() && attempt < 3) {
                uiHandler.postDelayed(new AttachTask(attempt + 1), 60L);
            }
        }
    }

    private static final class QualityPreDrawListener implements ViewTreeObserver.OnPreDrawListener {
        private final WeakReference<Object> pvRef;
        private final WeakReference<ViewGroup> abRef;
        private final WeakReference<VideoQualityBadgeView> badgeRef;

        QualityPreDrawListener(Object pv, ViewGroup ab, VideoQualityBadgeView badge) {
            this.pvRef = new WeakReference<Object>(pv);
            this.abRef = new WeakReference<ViewGroup>(ab);
            this.badgeRef = new WeakReference<VideoQualityBadgeView>(badge);
        }

        @Override
        public boolean onPreDraw() {
            Object pv = pvRef.get();
            ViewGroup ab = abRef.get();
            VideoQualityBadgeView badge = badgeRef.get();
            if (pv == null || ab == null || badge == null || !isPhotoViewerVisible(pv)) {
                if (badge != null) {
                    badge.setVisibility(View.GONE);
                }
                detachPreDraw();
                return true;
            }
            badge.updateFromPhotoViewer(pv, ab);
            return true;
        }
    }

    private static final class VideoQualityBadgeView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dimsPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bgRect = new RectF();
        private final int[] dimsOut = new int[2];

        private String label = "";
        private String dims = "";
        private int lastW = -1;
        private int lastH = -1;
        private float lastTx = Float.NaN;
        private float lastTy = Float.NaN;
        private int padH;
        private int padV;
        private int lineGap;
        private float cornerR;

        private Method getCurrentQualityMethod = null;
        private Method getOriginalQualityMethod = null;
        private Field qualityWidthField = null;
        private Field qualityHeightField = null;
        private Method getDocumentMethod = null;
        private Field docAttributesField = null;
        private boolean qualityLookedUp = false;
        private boolean docLookedUp = false;

        VideoQualityBadgeView(Context context) {
            super(context);
            float d = context.getResources().getDisplayMetrics().density;
            padH = Math.round(6f * d);
            padV = Math.round(3f * d);
            lineGap = Math.round(1f * d);
            cornerR = 7f * d;

            bgPaint.setColor(Color.TRANSPARENT);
            bgPaint.setStyle(Paint.Style.FILL);

            labelPaint.setColor(Color.WHITE);
            labelPaint.setTextSize(11.5f * d);
            labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setShadowLayer(2.2f * d, 0f, 0.8f * d, 0x99000000);

            dimsPaint.setColor(0xD9FFFFFF);
            dimsPaint.setTextSize(9.5f * d);
            dimsPaint.setTypeface(Typeface.DEFAULT);
            dimsPaint.setTextAlign(Paint.Align.CENTER);
            dimsPaint.setShadowLayer(2.2f * d, 0f, 0.8f * d, 0x99000000);

            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setVisibility(GONE);
        }

        private void readDimensions(Object pv, int[] out) {
            out[0] = 0;
            out[1] = 0;
            try {
                boolean isVideo = false;
                if (isCurrentVideoField != null) {
                    isVideo = isCurrentVideoField.getBoolean(pv);
                }
                Object vp = videoPlayerField != null ? videoPlayerField.get(pv) : null;
                if (!isVideo && vp == null) {
                    readPhotoDimensions(pv, out);
                    return;
                }

                // 1. Live active stream quality (reflects gear menu quality switch immediately)
                if (vp != null) {
                    if (!qualityLookedUp) {
                        qualityLookedUp = true;
                        try { getCurrentQualityMethod = vp.getClass().getMethod("getCurrentQuality"); } catch (Throwable ignored) {}
                        try { getOriginalQualityMethod = vp.getClass().getMethod("getOriginalQuality"); } catch (Throwable ignored) {}
                    }
                    Object q = getCurrentQualityMethod != null ? getCurrentQualityMethod.invoke(vp) : null;
                    if (q == null && getOriginalQualityMethod != null) {
                        q = getOriginalQualityMethod.invoke(vp);
                    }
                    if (q != null) {
                        if (qualityWidthField == null) {
                            qualityWidthField = findField(q.getClass(), "width");
                            qualityHeightField = findField(q.getClass(), "height");
                        }
                        if (qualityWidthField != null && qualityHeightField != null) {
                            int qw = qualityWidthField.getInt(q);
                            int qh = qualityHeightField.getInt(q);
                            if (qw > 0 && qh > 0) {
                                out[0] = qw;
                                out[1] = qh;
                                return;
                            }
                        }
                    }
                }

                // 2. Decoded player videoWidth / videoHeight from PhotoViewer
                if (videoWidthField != null && videoHeightField != null) {
                    int vw = videoWidthField.getInt(pv);
                    int vh = videoHeightField.getInt(pv);
                    if (vw > 0 && vh > 0) {
                        out[0] = vw;
                        out[1] = vh;
                        return;
                    }
                }

                // 3. Fallback: TLRPC.Document's TL_documentAttributeVideo (instant before buffering)
                if (currentMessageObjectField != null) {
                    Object msg = currentMessageObjectField.get(pv);
                    if (msg != null) {
                        if (!docLookedUp) {
                            docLookedUp = true;
                            try { getDocumentMethod = msg.getClass().getMethod("getDocument"); } catch (Throwable ignored) {}
                        }
                        Object doc = getDocumentMethod != null ? getDocumentMethod.invoke(msg) : null;
                        if (doc != null) {
                            if (docAttributesField == null) {
                                docAttributesField = findField(doc.getClass(), "attributes");
                            }
                            Object attrsObj = docAttributesField != null ? docAttributesField.get(doc) : null;
                            if (attrsObj instanceof ArrayList) {
                                ArrayList<?> attrs = (ArrayList<?>) attrsObj;
                                for (int i = 0; i < attrs.size(); i++) {
                                    Object attr = attrs.get(i);
                                    if (attr == null) continue;
                                    String cn = attr.getClass().getName();
                                    if (cn.contains("documentAttributeVideo")) {
                                        Field wf = findField(attr.getClass(), "w");
                                        Field hf = findField(attr.getClass(), "h");
                                        if (wf != null && hf != null) {
                                            int aw = wf.getInt(attr);
                                            int ah = hf.getInt(attr);
                                            if (aw > 0 && ah > 0) {
                                                out[0] = aw;
                                                out[1] = ah;
                                                return;
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                readPhotoDimensions(pv, out);
            } catch (Throwable ignored) {}
        }

        private void readPhotoDimensions(Object pv, int[] out) {
            try {
                // 1. Exact full-res dimensions from TLRPC.Photo.sizes or documentAttributeImageSize
                if (currentMessageObjectField != null) {
                    Object msg = currentMessageObjectField.get(pv);
                    if (msg != null) {
                        Field ownerF = findField(msg.getClass(), "messageOwner");
                        Object owner = ownerF != null ? ownerF.get(msg) : null;
                        Field mediaF = owner != null ? findField(owner.getClass(), "media") : null;
                        Object media = mediaF != null ? mediaF.get(owner) : null;
                        if (media != null) {
                            Field photoF = findField(media.getClass(), "photo");
                            Object photo = photoF != null ? photoF.get(media) : null;
                            if (photo != null) {
                                Field sizesF = findField(photo.getClass(), "sizes");
                                Object sizesObj = sizesF != null ? sizesF.get(photo) : null;
                                if (sizesObj instanceof ArrayList) {
                                    ArrayList<?> sizes = (ArrayList<?>) sizesObj;
                                    long bestArea = 0L;
                                    int bestW = 0;
                                    int bestH = 0;
                                    for (int i = 0; i < sizes.size(); i++) {
                                        Object ps = sizes.get(i);
                                        if (ps == null) continue;
                                        Field wf = findField(ps.getClass(), "w");
                                        Field hf = findField(ps.getClass(), "h");
                                        if (wf == null || hf == null) continue;
                                        int pw = wf.getInt(ps);
                                        int ph = hf.getInt(ps);
                                        long area = (long) pw * (long) ph;
                                        if (pw > 0 && ph > 0 && area > bestArea) {
                                            bestArea = area;
                                            bestW = pw;
                                            bestH = ph;
                                        }
                                    }
                                    if (bestW > 0 && bestH > 0) {
                                        out[0] = bestW;
                                        out[1] = bestH;
                                        return;
                                    }
                                }
                            }
                            Field docF = findField(media.getClass(), "document");
                            Object doc = docF != null ? docF.get(media) : null;
                            if (doc != null) {
                                if (docAttributesField == null) {
                                    docAttributesField = findField(doc.getClass(), "attributes");
                                }
                                Object attrsObj = docAttributesField != null ? docAttributesField.get(doc) : null;
                                if (attrsObj instanceof ArrayList) {
                                    ArrayList<?> attrs = (ArrayList<?>) attrsObj;
                                    for (int i = 0; i < attrs.size(); i++) {
                                        Object attr = attrs.get(i);
                                        if (attr == null) continue;
                                        if (attr.getClass().getName().contains("documentAttributeImageSize")) {
                                            Field wf = findField(attr.getClass(), "w");
                                            Field hf = findField(attr.getClass(), "h");
                                            if (wf != null && hf != null) {
                                                int aw = wf.getInt(attr);
                                                int ah = hf.getInt(attr);
                                                if (aw > 0 && ah > 0) {
                                                    out[0] = aw;
                                                    out[1] = ah;
                                                    return;
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // 2. Fallback: PhotoViewer.centerImage bitmap dimensions (works for avatars / gallery photos)
                if (centerImageField != null) {
                    Object ir = centerImageField.get(pv);
                    if (ir != null) {
                        Method gw = ir.getClass().getMethod("getBitmapWidth");
                        Method gh = ir.getClass().getMethod("getBitmapHeight");
                        int bw = ((Integer) gw.invoke(ir)).intValue();
                        int bh = ((Integer) gh.invoke(ir)).intValue();
                        if (bw > 0 && bh > 0) {
                            out[0] = bw;
                            out[1] = bh;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        void updateFromPhotoViewer(Object pv, ViewGroup actionBar) {
            readDimensions(pv, dimsOut);
            int w = dimsOut[0];
            int h = dimsOut[1];
            if (w <= 0 || h <= 0) {
                if (getVisibility() != GONE) setVisibility(GONE);
                return;
            }
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                label = classifyQuality(w, h);
                dims = w + "×" + h;
                measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
                requestLayout();
                invalidate();
            }

            int abW = actionBar.getWidth();
            int abH = actionBar.getHeight();
            if (abW <= 0 || abH <= 0) return;

            float d = getResources().getDisplayMetrics().density;
            int bw = getMeasuredWidth();
            int bh = getMeasuredHeight();
            if (bw <= 0 || bh <= 0) {
                measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
                bw = getMeasuredWidth();
                bh = getMeasuredHeight();
            }

            // Find leftmost visible button on the right side of the ActionBar
            int rightEdge = abW - Math.round(100f * d);
            int rowTop = actionBar.getPaddingTop();
            int rowH = abH - rowTop;
            try {
                Object menuObj = menuField != null ? menuField.get(actionBar) : null;
                if (menuObj instanceof ViewGroup) {
                    ViewGroup menu = (ViewGroup) menuObj;
                    if (menu.getVisibility() == VISIBLE && menu.getWidth() > 0) {
                        rowTop = menu.getTop();
                        rowH = menu.getHeight();
                        int minLeft = menu.getWidth();
                        int cnt = menu.getChildCount();
                        for (int i = 0; i < cnt; i++) {
                            View ch = menu.getChildAt(i);
                            if (ch.getVisibility() == VISIBLE && ch.getWidth() > 0) {
                                int l = ch.getLeft();
                                if (l < minLeft) minLeft = l;
                            }
                        }
                        rightEdge = menu.getLeft() + minLeft;
                    }
                }
                int abCnt = actionBar.getChildCount();
                for (int i = 0; i < abCnt; i++) {
                    View ch = actionBar.getChildAt(i);
                    if (ch == this || ch == menuObj) continue;
                    if (ch.getVisibility() != VISIBLE || ch.getWidth() <= 0) continue;
                    if (ch.getLeft() > abW / 2 && ch.getLeft() < rightEdge) {
                        rightEdge = ch.getLeft();
                    }
                }
            } catch (Throwable ignored) {}

            float tx = rightEdge - bw + 6f * d;
            float minTx = 148f * d;
            if (tx < minTx) tx = minTx;
            float ty = rowTop + (rowH - bh) * 0.5f + 2f * d;

            if (Float.isNaN(lastTx) || Math.abs(tx - lastTx) >= 0.5f) {
                lastTx = tx;
                setTranslationX(tx);
            }
            if (Float.isNaN(lastTy) || Math.abs(ty - lastTy) >= 0.5f) {
                lastTy = ty;
                setTranslationY(ty);
            }
            if (getVisibility() != VISIBLE) {
                setVisibility(VISIBLE);
                bringToFront();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            float lw = labelPaint.measureText(label);
            float dw = dimsPaint.measureText(dims);
            int w = Math.round(Math.max(lw, dw)) + padH * 2;
            Paint.FontMetrics lfm = labelPaint.getFontMetrics();
            Paint.FontMetrics dfm = dimsPaint.getFontMetrics();
            int lh = Math.round(lfm.descent - lfm.ascent);
            int dh = Math.round(dfm.descent - dfm.ascent);
            int h = padV * 2 + lh + lineGap + dh;
            setMeasuredDimension(Math.max(1, w), Math.max(1, h));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || label.isEmpty()) return;

            float cx = w * 0.5f;
            Paint.FontMetrics lfm = labelPaint.getFontMetrics();
            float ly = padV - lfm.ascent;
            canvas.drawText(label, cx, ly, labelPaint);

            Paint.FontMetrics dfm = dimsPaint.getFontMetrics();
            float dy = padV + (lfm.descent - lfm.ascent) + lineGap - dfm.ascent;
            canvas.drawText(dims, cx, dy, dimsPaint);
        }
    }
}
