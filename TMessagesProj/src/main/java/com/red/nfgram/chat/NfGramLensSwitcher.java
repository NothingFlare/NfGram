/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 CameraLensSwitcher and CameraLensStops.LensSet ported from exteraGram 13.2.2
 for NfGram 13.1.1 (classes9.dex). Driven from CameraXSession.setZoomRatio
 without adding fields to InstantCameraZoomSlider.

*/

package com.red.nfgram.chat;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.Size;
import android.util.SizeF;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class NfGramLensSwitcher {
    private static final String TAG = "NfGramLensSwitcher";

    private static final float EPSILON = 0.0001f;
    private static final float SAME_LENS_FOCAL_TOLERANCE = 0.01f;
    private static final float MAIN_LENS_TOLERANCE = 0.12f;
    private static final float RESCALE_TRIGGER = 1.25f;

    private static final long SETTLE_MS = 200L;
    private static final long STEP_TIMEOUT_MS = 600L;
    private static final long STUCK_DELAY_MS = 600L;
    private static final long RAMP_MS = 120L;
    private static final long RAMP_STEP_MS = 33L;
    private static final int MAX_KICKS = 2;
    private static final float STUCK_MARGIN = 1.15f;

    private static final int STATE_DIRECT = 0;
    private static final int STATE_SETTLING = 1;
    private static final int STATE_STEPPING = 2;
    private static final int STATE_RAMPING = 3;

    private static final String GUARD_KEY_PREFIX = "camera_lens_guard_";
    private static final Set<String> FUTILE_KICKS = new HashSet<>();
    private static final Map<String, LensSet> LENS_CACHE = new HashMap<>();
    private static final WeakHashMap<Object, NfGramLensSwitcher> SWITCHERS = new WeakHashMap<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static volatile boolean sRefsInit;
    private static Method sGetAppContext;
    private static Method sGetGlobalMainSettings;

    private final WeakReference<Object> sessionRef;
    private final Runnable updateRunnable = new UpdateRunnable(this);
    private final Runnable stuckRunnable = new StuckRunnable(this);
    private final Runnable activeLensListener = new ActiveLensListener(this);

    private LensSet lensSet = LensSet.EMPTY;
    private String cameraId;
    private Object boundCamera;
    private String guardKey;
    private String activePhysicalCameraId;
    private float desiredZoom = Float.NaN;
    private float sentZoom = Float.NaN;
    private float rampFrom = Float.NaN;
    private long rampStartedAt;
    private long lensChangedAt;
    private long steppingSince;
    private boolean stepExpired;
    private boolean guarded;
    private int kicks;
    private int state = STATE_DIRECT;
    private boolean listening;

    private NfGramLensSwitcher(Object session) {
        this.sessionRef = new WeakReference<>(session);
    }

    public static void dispatchZoom(Object session, Object cameraObj, String activeCamId,
                                    float minZoom, float currentZoom, float targetZoom) {
        NfGramLensSwitcher switcher;
        synchronized (SWITCHERS) {
            switcher = SWITCHERS.get(session);
            if (switcher == null) {
                switcher = new NfGramLensSwitcher(session);
                SWITCHERS.put(session, switcher);
            }
        }
        switcher.apply(cameraObj, activeCamId, minZoom, currentZoom, targetZoom);
    }

    private void apply(Object cameraObj, String activeCamId, float minZoom, float currentZoom, float targetZoom) {
        if (activeCamId == null || Build.VERSION.SDK_INT < 29) {
            stop();
            sendDirect(targetZoom);
            return;
        }
        if (cameraObj != boundCamera || !activeCamId.equals(cameraId)) {
            LensSet set = loadLensSet(getAppContext(), activeCamId, minZoom);
            boundCamera = cameraObj;
            bind(set, activeCamId, "camerax_" + activeCamId, currentZoom);
        }
        if (lensSet.ratios.length < 2) {
            sendDirect(targetZoom);
            return;
        }
        if (!listening) {
            NfGramActiveLens.addListener(activeLensListener);
            listening = true;
        }
        desiredZoom = targetZoom;
        update(true);
    }

    private void bind(LensSet set, String camId, String gKey, float currentZoom) {
        stop();
        this.lensSet = set != null ? set : LensSet.EMPTY;
        this.cameraId = camId;
        this.guardKey = gKey == null ? null : GUARD_KEY_PREFIX + gKey;
        this.activePhysicalCameraId = NfGramActiveLens.get(camId);
        SharedPreferences prefs = getPrefs();
        this.guarded = prefs != null && this.guardKey != null
                && Build.FINGERPRINT.equals(prefs.getString(this.guardKey, null));
        this.sentZoom = currentZoom;
        this.lensChangedAt = 0L;
    }

    private void stop() {
        MAIN_HANDLER.removeCallbacks(updateRunnable);
        MAIN_HANDLER.removeCallbacks(stuckRunnable);
        if (listening) {
            NfGramActiveLens.removeListener(activeLensListener);
            listening = false;
        }
        desiredZoom = Float.NaN;
        rampFrom = Float.NaN;
        steppingSince = 0L;
        stepExpired = false;
        kicks = 0;
        state = STATE_DIRECT;
    }

    private void onActiveLensChanged() {
        String physicalId = NfGramActiveLens.get(cameraId);
        if (physicalId == null || physicalId.equals(activePhysicalCameraId)) {
            return;
        }
        activePhysicalCameraId = physicalId;
        lensChangedAt = SystemClock.uptimeMillis();
        steppingSince = 0L;
        stepExpired = false;
        update(false);
    }

    private void update(boolean resend) {
        MAIN_HANDLER.removeCallbacks(updateRunnable);
        MAIN_HANDLER.removeCallbacks(stuckRunnable);
        float desired = desiredZoom;
        if (Float.isNaN(desired)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        int active = lensSet.activeLensIndex(NfGramActiveLens.get(cameraId));
        int expected = lensSet.lensIndexAt(desired);
        float target = desired;
        long recheckDelay = 0L;
        int newState = STATE_DIRECT;
        if (active < 0 || active == expected) {
            kicks = 0;
            stepExpired = false;
        } else if (guarded && expected < active) {
            long settleLeft = lensChangedAt + (SETTLE_MS << Math.min(kicks, MAX_KICKS)) - now;
            if (settleLeft > 0L) {
                target = towardDesired(lensSet.limitZoom(desired, active, 0), desired);
                recheckDelay = settleLeft;
                newState = STATE_SETTLING;
            } else if (!stepExpired) {
                float limited = towardDesired(lensSet.limitZoom(desired, active, 1), desired);
                if (limited != desired) {
                    if (steppingSince == 0L) {
                        steppingSince = now;
                    }
                    long stepLeft = steppingSince + STEP_TIMEOUT_MS - now;
                    if (stepLeft > 0L) {
                        target = limited;
                        recheckDelay = stepLeft;
                        newState = STATE_STEPPING;
                    } else {
                        stepExpired = true;
                    }
                }
            }
        }
        if (newState != STATE_STEPPING) {
            steppingSince = 0L;
        }
        if (newState == STATE_DIRECT) {
            if (state == STATE_SETTLING || state == STATE_STEPPING) {
                rampFrom = sentZoom;
                rampStartedAt = now;
            }
            float progress = (now - rampStartedAt) / (float) RAMP_MS;
            if (rampFrom > 0.0f && rampFrom != desired && progress < 1.0f) {
                target = (float) (rampFrom * Math.pow(desired / rampFrom, progress));
                recheckDelay = RAMP_STEP_MS;
                newState = STATE_RAMPING;
            } else {
                rampFrom = Float.NaN;
            }
        } else {
            rampFrom = Float.NaN;
        }
        if (resend || target != sentZoom) {
            sentZoom = target;
            sendDirect(target);
        }
        state = newState;
        if (recheckDelay > 0L) {
            MAIN_HANDLER.postDelayed(updateRunnable, recheckDelay);
        } else if (active >= 0 && lensSet.lensIndexAt(desired * STUCK_MARGIN) < active && kicks <= MAX_KICKS
                && !FUTILE_KICKS.contains(kickKey(active, expected))) {
            MAIN_HANDLER.postDelayed(stuckRunnable, STUCK_DELAY_MS);
        }
    }

    private void onStuckCheck() {
        if (Float.isNaN(desiredZoom) || state != STATE_DIRECT) {
            return;
        }
        int active = lensSet.activeLensIndex(NfGramActiveLens.get(cameraId));
        int expected = lensSet.lensIndexAt(desiredZoom);
        if (active < 0 || guardKey == null || lensSet.lensIndexAt(desiredZoom * STUCK_MARGIN) >= active) {
            return;
        }
        SharedPreferences prefs = getPrefs();
        if (kicks >= MAX_KICKS) {
            kicks = MAX_KICKS + 1;
            FUTILE_KICKS.add(kickKey(active, expected));
            if (prefs != null) {
                prefs.edit().remove(guardKey).apply();
            }
            guarded = false;
            return;
        }
        kicks++;
        if (prefs != null) {
            prefs.edit().putString(guardKey, Build.FINGERPRINT).apply();
        }
        guarded = true;
        lensChangedAt = SystemClock.uptimeMillis();
        stepExpired = false;
        sentZoom = lensSet.limitZoom(desiredZoom, active, 0);
        sendDirect(sentZoom);
        update(false);
    }

    private void sendDirect(float zoom) {
        Object session = sessionRef.get();
        if (session != null) {
            NfGramCamera.sendZoomRatioDirect(session, zoom);
        } else {
            stop();
        }
    }

    private float towardDesired(float zoom, float desired) {
        if (Float.isNaN(sentZoom)) {
            return zoom;
        }
        return Math.max(Math.min(sentZoom, desired), Math.min(Math.max(sentZoom, desired), zoom));
    }

    private String kickKey(int active, int expected) {
        return guardKey + ":" + active + ">" + expected;
    }

    private static void ensureRefs() {
        if (sRefsInit) {
            return;
        }
        try {
            Class<?> alCls = Class.forName("org.telegram.messenger.ApplicationLoader");
            sGetAppContext = null;
            // ApplicationLoader.applicationContext is a public static field
            sGlobalContextField = alCls.getField("applicationContext");
            Class<?> mcCls = Class.forName("org.telegram.messenger.MessagesController");
            sGetGlobalMainSettings = mcCls.getMethod("getGlobalMainSettings");
        } catch (Throwable ignored) {
        }
        sRefsInit = true;
    }

    private static java.lang.reflect.Field sGlobalContextField;

    private static Context getAppContext() {
        ensureRefs();
        try {
            if (sGlobalContextField != null) {
                return (Context) sGlobalContextField.get(null);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static SharedPreferences getPrefs() {
        ensureRefs();
        try {
            if (sGetGlobalMainSettings != null) {
                return (SharedPreferences) sGetGlobalMainSettings.invoke(null);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static LensSet loadLensSet(Context context, String logicalCameraId, float minZoom) {
        if (context == null || logicalCameraId == null || Build.VERSION.SDK_INT < 28) {
            return LensSet.EMPTY;
        }
        LensSet cached;
        synchronized (LENS_CACHE) {
            cached = LENS_CACHE.get(logicalCameraId);
        }
        if (cached == null) {
            cached = readLensSet(context, logicalCameraId);
            synchronized (LENS_CACHE) {
                LENS_CACHE.put(logicalCameraId, cached);
            }
        }
        return normalizeLensSet(cached, minZoom);
    }

    private static LensSet normalizeLensSet(LensSet raw, float minZoom) {
        float[] rawRatios = raw.ratios;
        if (rawRatios.length < 2) {
            return LensSet.EMPTY;
        }
        float scale = 1.0f;
        if (minZoom > 0.0f && rawRatios[0] > minZoom * RESCALE_TRIGGER) {
            scale = minZoom / rawRatios[0];
        }
        float mainLens = 0.0f;
        double mainLensDistance = Double.MAX_VALUE;
        for (float rawRatio : rawRatios) {
            double distance = Math.abs(octaves(1.0f, rawRatio * scale));
            if (distance < mainLensDistance) {
                mainLensDistance = distance;
                mainLens = rawRatio * scale;
            }
        }
        if (Math.abs(mainLens - 1.0f) > MAIN_LENS_TOLERANCE) {
            return LensSet.EMPTY;
        }
        ArrayList<Float> ratios = new ArrayList<>(rawRatios.length);
        ArrayList<Float> lensRatios = new ArrayList<>(rawRatios.length);
        ArrayList<String[]> physicalIds = new ArrayList<>(rawRatios.length);
        for (int i = 0; i < rawRatios.length; i++) {
            float lensRatio = rawRatios[i] * scale / mainLens;
            addLens(ratios, lensRatios, physicalIds, NfGramCamera.snapToNiceRatio(lensRatio), lensRatio, raw.physicalCameraIds[i]);
        }
        return new LensSet(toArray(ratios), toArray(lensRatios), physicalIds.toArray(new String[0][]));
    }

    private static LensSet readLensSet(Context context, String logicalCameraId) {
        if (Build.VERSION.SDK_INT < 28) {
            return LensSet.EMPTY;
        }
        try {
            CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (manager == null) {
                return LensSet.EMPTY;
            }
            CameraCharacteristics logical = manager.getCameraCharacteristics(logicalCameraId);
            Set<String> physicalIds = logical.getPhysicalCameraIds();
            if (physicalIds == null || physicalIds.size() < 2) {
                return LensSet.EMPTY;
            }
            float reference = halfFieldOfViewTangent(logical);
            if (reference <= 0.0f) {
                return LensSet.EMPTY;
            }
            ArrayList<Float> lensFocalLengths = new ArrayList<>(physicalIds.size());
            ArrayList<Float> lensTangents = new ArrayList<>(physicalIds.size());
            ArrayList<String[]> lensCameraIds = new ArrayList<>(physicalIds.size());
            for (String physicalId : physicalIds) {
                try {
                    CameraCharacteristics physical = manager.getCameraCharacteristics(physicalId);
                    float tangent = halfFieldOfViewTangent(physical);
                    if (tangent <= 0.0f) {
                        continue;
                    }
                    float[] focals = physical.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                    if (focals == null || focals.length == 0) {
                        continue;
                    }
                    float focalLength = focals[0];
                    int sameLens = -1;
                    for (int i = 0; i < lensFocalLengths.size(); i++) {
                        if (Math.abs(lensFocalLengths.get(i) - focalLength) <= focalLength * SAME_LENS_FOCAL_TOLERANCE) {
                            sameLens = i;
                            break;
                        }
                    }
                    if (sameLens < 0) {
                        lensFocalLengths.add(focalLength);
                        lensTangents.add(tangent);
                        lensCameraIds.add(new String[]{physicalId});
                    } else {
                        lensTangents.set(sameLens, Math.max(tangent, lensTangents.get(sameLens)));
                        lensCameraIds.set(sameLens, join(lensCameraIds.get(sameLens), new String[]{physicalId}));
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "skip physical " + physicalId, t);
                }
            }
            ArrayList<Float> ratios = new ArrayList<>(lensTangents.size());
            ArrayList<Float> lensRatios = new ArrayList<>(lensTangents.size());
            ArrayList<String[]> outIds = new ArrayList<>(lensTangents.size());
            for (int i = 0; i < lensTangents.size(); i++) {
                float ratio = reference / lensTangents.get(i);
                addLens(ratios, lensRatios, outIds, ratio, ratio, lensCameraIds.get(i));
            }
            float[] rawRatios = toArray(ratios);
            return new LensSet(rawRatios, rawRatios, outIds.toArray(new String[0][]));
        } catch (Throwable t) {
            Log.w(TAG, "readLensSet failed", t);
            return LensSet.EMPTY;
        }
    }

    private static void addLens(ArrayList<Float> ratios, ArrayList<Float> lensRatios,
                                ArrayList<String[]> physicalIds, float ratio, float lensRatio, String[] ids) {
        if (ratio <= 0.0f || !Float.isFinite(ratio) || lensRatio <= 0.0f || !Float.isFinite(lensRatio)) {
            return;
        }
        int index = 0;
        while (index < ratios.size() && ratios.get(index) < ratio - EPSILON) {
            index++;
        }
        if (index < ratios.size() && Math.abs(ratios.get(index) - ratio) <= EPSILON) {
            physicalIds.set(index, join(physicalIds.get(index), ids));
        } else {
            ratios.add(index, ratio);
            lensRatios.add(index, lensRatio);
            physicalIds.add(index, ids);
        }
    }

    private static String[] join(String[] first, String[] second) {
        String[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }

    private static float halfFieldOfViewTangent(CameraCharacteristics characteristics) {
        float[] focalLengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        SizeF physicalSize = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        Rect activeArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        Size pixelArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        Integer sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
        if (focalLengths == null || focalLengths.length == 0 || physicalSize == null
                || activeArray == null || pixelArray == null || sensorOrientation == null) {
            return 0.0f;
        }
        float sensorLength;
        float activeLength;
        float pixelLength;
        if (sensorOrientation.intValue() % 180 == 90) {
            sensorLength = physicalSize.getHeight();
            activeLength = activeArray.height();
            pixelLength = pixelArray.getHeight();
        } else {
            sensorLength = physicalSize.getWidth();
            activeLength = activeArray.width();
            pixelLength = pixelArray.getWidth();
        }
        float focalLength = focalLengths[0];
        if (focalLength <= 0.0f || sensorLength <= 0.0f || activeLength <= 0.0f || pixelLength <= 0.0f) {
            return 0.0f;
        }
        return sensorLength * activeLength / pixelLength / (2.0f * focalLength);
    }

    private static double octaves(float from, float to) {
        if (from <= 0.0f || to <= 0.0f) {
            return 0.0;
        }
        return Math.log((double) to / from) / Math.log(2.0);
    }

    private static float[] toArray(ArrayList<Float> values) {
        float[] out = new float[values.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = values.get(i).floatValue();
        }
        return out;
    }

    private static final class LensSet {
        static final LensSet EMPTY = new LensSet(new float[0], new float[0], new String[0][]);
        final float[] ratios;
        final float[] lensRatios;
        final String[][] physicalCameraIds;

        LensSet(float[] ratios, float[] lensRatios, String[][] physicalCameraIds) {
            this.ratios = ratios;
            this.lensRatios = lensRatios;
            this.physicalCameraIds = physicalCameraIds;
        }

        float limitZoom(float zoom, int activeLens, int reach) {
            return lensIndexAt(zoom) < activeLens - reach ? lensRatios[activeLens - reach] : zoom;
        }

        int activeLensIndex(String physicalId) {
            if (physicalId == null || ratios.length < 2) {
                return -1;
            }
            for (int i = 0; i < physicalCameraIds.length; i++) {
                for (String id : physicalCameraIds[i]) {
                    if (id.equals(physicalId)) {
                        return i;
                    }
                }
            }
            return -1;
        }

        int lensIndexAt(float zoom) {
            int index = 0;
            for (int i = 1; i < lensRatios.length; i++) {
                if (lensRatios[i] <= zoom) {
                    index = i;
                }
            }
            return index;
        }
    }

    private static final class UpdateRunnable implements Runnable {
        private final NfGramLensSwitcher owner;
        UpdateRunnable(NfGramLensSwitcher owner) { this.owner = owner; }
        @Override public void run() { owner.update(false); }
    }

    private static final class StuckRunnable implements Runnable {
        private final NfGramLensSwitcher owner;
        StuckRunnable(NfGramLensSwitcher owner) { this.owner = owner; }
        @Override public void run() { owner.onStuckCheck(); }
    }

    private static final class ActiveLensListener implements Runnable {
        private final NfGramLensSwitcher owner;
        ActiveLensListener(NfGramLensSwitcher owner) { this.owner = owner; }
        @Override public void run() { owner.onActiveLensChanged(); }
    }
}
