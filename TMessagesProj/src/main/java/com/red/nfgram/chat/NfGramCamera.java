/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Widest back camera selection (CameraXSession.widestBackCameraSelector) and
 device-marketed lens ratio snapping (CameraLensStops.snapToNiceRatio) ported
 from exteraGram 13.2.2 for NfGram 13.1.1 (classes9.dex).

*/

package com.red.nfgram.chat;

import android.hardware.camera2.CameraCharacteristics;
import android.os.Build;
import android.util.Log;
import android.util.Range;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

public final class NfGramCamera {
    private static final String TAG = "NfGramCamera";

    private static final float[] NO_RATIOS = new float[0];
    private static final float[] SNAP_RATIOS = {
            1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f, 7.0f, 8.0f, 10.0f, 12.0f, 15.0f, 20.0f
    };
    private static final float[] MARKETED_RATIOS = {2.0f, 3.0f, 5.0f, 10.0f};
    private static final float[] GOOGLE_MARKETED_RATIOS = {5.0f};
    private static final float SNAP_TOLERANCE_BELOW = 0.03f;
    private static final float SNAP_TOLERANCE_ABOVE = 0.10f;
    private static final float MARKETED_TOLERANCE = 0.12f;
    private static final float DEVICE_MARKETED_TOLERANCE = 0.20f;
    private static final float WIDER_CAMERA_MARGIN = 0.05f;
    private static final int LENS_FACING_BACK = 1;

    private static volatile boolean sInitOk;
    private static volatile Object sWidestBackCache;
    private static Class<?> sSessionCls;
    private static Field sIsFrontface;
    private static Field sProvider;
    private static Field sLifecycle;
    private static Field sPreviewUseCase;
    private static Field sPreviewUseCaseBack;
    private static Field sSurfacePrimary;
    private static Field sSurfaceSecondary;
    private static Field sFps60Range;
    private static Field sCamera;
    private static Field sCameraControl;
    private static Method sBuildPreview;
    private static Method sGetActiveCameraId;
    private static Method sGetMinZoomRatio;
    private static Method sGetZoomRatio;
    private static Method sGetCameraMirrorMode;
    private static Method sPreviewSetMirrorMode;
    private static Method sPreviewBuild;
    private static Method sPreviewGetMutableConfig;
    private static Method sConfigInsertOption;
    private static Object sSessionCaptureCallbackOption;
    private static Method sPreviewSetSurfaceProvider;
    private static java.lang.reflect.Constructor<?> sUseCaseGroupBuilderCtor;
    private static Method sUseCaseGroupAdd;
    private static Method sUseCaseGroupBuild;
    private static java.lang.reflect.Constructor<?> sSingleConfigCtor;
    private static Method sGetAvailConcurrentInfos;
    private static Method sBindConcurrent;
    private static Method sUnbindAll;
    private static Method sCtrlSetZoomRatio;
    private static Object sDefaultFront;
    private static Object sDefaultBack;
    private static Method sGetCameraInfo;
    private static Method sGetAvailableCameraInfos;
    private static Method sGetLensFacing;
    private static java.lang.reflect.Constructor<?> sCamSelBuilderCtor;
    private static Method sBuilderAddFilter;
    private static Method sBuilderRequireFacing;
    private static Method sBuilderBuild;
    private static Class<?> sCameraFilterCls;
    private static Object sFilterDefaultId;
    private static Method sCam2From;
    private static Method sCam2GetCameraId;
    private static Method sGetCharacteristic;
    private static CameraCharacteristics.Key<?> sZoomRangeKey;

    private NfGramCamera() {}

    public static float snapToNiceRatio(float ratio) {
        if (!Float.isFinite(ratio) || ratio <= 0.0f) {
            return 0.0f;
        }
        float[] deviceRatios = "Google".equalsIgnoreCase(Build.MANUFACTURER)
                ? GOOGLE_MARKETED_RATIOS : NO_RATIOS;
        float best = 0.0f;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < deviceRatios.length; i++) {
            float candidate = deviceRatios[i];
            float distance = Math.abs(candidate - ratio) / ratio;
            if (distance <= DEVICE_MARKETED_TOLERANCE && distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        if (best > 0.0f) {
            return best;
        }
        for (int i = 0; i < MARKETED_RATIOS.length; i++) {
            float candidate = MARKETED_RATIOS[i];
            float distance = Math.abs(candidate - ratio) / ratio;
            if (distance <= MARKETED_TOLERANCE && distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        if (best > 0.0f) {
            return best;
        }
        for (int i = 0; i < SNAP_RATIOS.length; i++) {
            float candidate = SNAP_RATIOS[i];
            float offset = (candidate - ratio) / ratio;
            if (offset < -SNAP_TOLERANCE_BELOW || offset > SNAP_TOLERANCE_ABOVE) {
                continue;
            }
            float distance = Math.abs(offset);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best > 0.0f ? best : Math.round(ratio * 10.0f) / 10.0f;
    }

    private static void ensureInit() throws Exception {
        if (sInitOk) {
            return;
        }
        Class<?> sessionCls = Class.forName("com.exteragram.messenger.camera.CameraXSession");
        Field isFront = sessionCls.getDeclaredField("isFrontface");
        isFront.setAccessible(true);
        Field provider = sessionCls.getDeclaredField("provider");
        provider.setAccessible(true);
        Field lifecycle = sessionCls.getDeclaredField("lifecycle");
        lifecycle.setAccessible(true);
        Field preview = sessionCls.getDeclaredField("previewUseCase");
        preview.setAccessible(true);
        Field previewBack = sessionCls.getDeclaredField("previewUseCaseBack");
        previewBack.setAccessible(true);
        Field surfPrimary = sessionCls.getDeclaredField("surfaceProviderPrimary");
        surfPrimary.setAccessible(true);
        Field surfSecondary = sessionCls.getDeclaredField("surfaceProviderSecondary");
        surfSecondary.setAccessible(true);
        Field fps60 = sessionCls.getDeclaredField("FPS_60_RANGE");
        fps60.setAccessible(true);
        Field cameraF = sessionCls.getDeclaredField("camera");
        cameraF.setAccessible(true);
        Field cameraCtrlF = sessionCls.getDeclaredField("cameraControl");
        cameraCtrlF.setAccessible(true);

        Class<?> selCls = Class.forName("androidx.camera.core.CameraSelector");
        Object defFront = selCls.getField("DEFAULT_FRONT_CAMERA").get(null);
        Object defBack = selCls.getField("DEFAULT_BACK_CAMERA").get(null);

        Method buildPrev = sessionCls.getDeclaredMethod("buildPreview", selCls, boolean.class, Range.class, boolean.class);
        buildPrev.setAccessible(true);
        Method getActiveCamId = sessionCls.getMethod("getActiveCameraId");
        Method getMinZoom = sessionCls.getMethod("getMinZoomRatio");
        Method getCurZoom = sessionCls.getMethod("getZoomRatio");

        Class<?> exCfgCls = Class.forName("com.exteragram.messenger.ExteraConfig");
        Method getMirror = exCfgCls.getMethod("getCameraMirrorMode");

        Class<?> previewCls = Class.forName("androidx.camera.core.Preview");
        Class<?> surfProvCls = Class.forName("androidx.camera.core.Preview$SurfaceProvider");
        Method setSurfProv = previewCls.getMethod("setSurfaceProvider", surfProvCls);
        Class<?> previewBuilderCls = Class.forName("androidx.camera.core.Preview$Builder");
        Method setMirror = previewBuilderCls.getMethod("setMirrorMode", int.class);
        Method pBuild = previewBuilderCls.getMethod("build");
        Method pGetMutCfg = null;
        Method cfgInsert = null;
        Object sessCbOpt = null;
        try {
            pGetMutCfg = previewBuilderCls.getMethod("getMutableConfig");
            Class<?> cam2CfgCls = Class.forName("androidx.camera.camera2.impl.Camera2ImplConfig");
            sessCbOpt = cam2CfgCls.getField("SESSION_CAPTURE_CALLBACK_OPTION").get(null);
            Class<?> optCls = Class.forName("androidx.camera.core.impl.Config$Option");
            Class<?> mutCls = Class.forName("androidx.camera.core.impl.MutableOptionsBundle");
            cfgInsert = mutCls.getMethod("insertOption", optCls, Object.class);
        } catch (Throwable t) {
            Log.w(TAG, "capture callback hook unavailable", t);
        }

        Class<?> pcpCls = Class.forName("androidx.camera.lifecycle.ProcessCameraProvider");
        Method getCamInfo = pcpCls.getMethod("getCameraInfo", selCls);
        Method getAvailInfos = pcpCls.getMethod("getAvailableCameraInfos");
        Method getAvailConc = pcpCls.getMethod("getAvailableConcurrentCameraInfos");
        Method bindConc = pcpCls.getMethod("bindToLifecycle", List.class);
        Method unbindAll = pcpCls.getMethod("unbindAll");

        Class<?> useCaseCls = Class.forName("androidx.camera.core.UseCase");
        Class<?> ucgCls = Class.forName("androidx.camera.core.UseCaseGroup");
        Class<?> ucgBuilderCls = Class.forName("androidx.camera.core.UseCaseGroup$Builder");
        java.lang.reflect.Constructor<?> ucgBuilderCtor = ucgBuilderCls.getConstructor();
        Method ucgAdd = ucgBuilderCls.getMethod("addUseCase", useCaseCls);
        Method ucgBuild = ucgBuilderCls.getMethod("build");
        Class<?> lcOwnerCls = Class.forName("androidx.lifecycle.LifecycleOwner");
        Class<?> scCls = Class.forName("androidx.camera.core.ConcurrentCamera$SingleCameraConfig");
        java.lang.reflect.Constructor<?> scCtor = scCls.getConstructor(selCls, ucgCls, lcOwnerCls);

        Class<?> ctrlCls = Class.forName("androidx.camera.core.CameraControl");
        Method ctrlSetZoom = ctrlCls.getMethod("setZoomRatio", float.class);

        Class<?> infoCls = Class.forName("androidx.camera.core.CameraInfo");
        Method getLensFacing = infoCls.getMethod("getLensFacing");

        Class<?> selBuilderCls = Class.forName("androidx.camera.core.CameraSelector$Builder");
        Class<?> filterCls = Class.forName("androidx.camera.core.CameraFilter");
        java.lang.reflect.Constructor<?> selBuilderCtor = selBuilderCls.getConstructor();
        Method builderAddFilter = selBuilderCls.getMethod("addCameraFilter", filterCls);
        Method builderRequireFacing = selBuilderCls.getMethod("requireLensFacing", int.class);
        Method builderBuild = selBuilderCls.getMethod("build");
        Object defaultFilterId = filterCls.getField("DEFAULT_ID").get(null);

        Method cam2From = null;
        Method cam2GetId = null;
        Method getChar = null;
        CameraCharacteristics.Key<?> zoomKey = null;
        try {
            Class<?> cam2Cls = Class.forName("androidx.camera.camera2.interop.Camera2CameraInfo");
            cam2From = cam2Cls.getMethod("from", infoCls);
            cam2GetId = cam2Cls.getMethod("getCameraId");
            if (Build.VERSION.SDK_INT >= 30) {
                getChar = cam2Cls.getMethod("getCameraCharacteristic", CameraCharacteristics.Key.class);
                zoomKey = CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Camera2CameraInfo unavailable", t);
        }

        sSessionCls = sessionCls;
        sIsFrontface = isFront;
        sProvider = provider;
        sLifecycle = lifecycle;
        sPreviewUseCase = preview;
        sPreviewUseCaseBack = previewBack;
        sSurfacePrimary = surfPrimary;
        sSurfaceSecondary = surfSecondary;
        sFps60Range = fps60;
        sCamera = cameraF;
        sCameraControl = cameraCtrlF;
        sBuildPreview = buildPrev;
        sGetActiveCameraId = getActiveCamId;
        sGetMinZoomRatio = getMinZoom;
        sGetZoomRatio = getCurZoom;
        sGetCameraMirrorMode = getMirror;
        sPreviewSetMirrorMode = setMirror;
        sPreviewBuild = pBuild;
        sPreviewGetMutableConfig = pGetMutCfg;
        sConfigInsertOption = cfgInsert;
        sSessionCaptureCallbackOption = sessCbOpt;
        sPreviewSetSurfaceProvider = setSurfProv;
        sUseCaseGroupBuilderCtor = ucgBuilderCtor;
        sUseCaseGroupAdd = ucgAdd;
        sUseCaseGroupBuild = ucgBuild;
        sSingleConfigCtor = scCtor;
        sGetAvailConcurrentInfos = getAvailConc;
        sBindConcurrent = bindConc;
        sUnbindAll = unbindAll;
        sCtrlSetZoomRatio = ctrlSetZoom;
        sDefaultFront = defFront;
        sDefaultBack = defBack;
        sGetCameraInfo = getCamInfo;
        sGetAvailableCameraInfos = getAvailInfos;
        sGetLensFacing = getLensFacing;
        sCamSelBuilderCtor = selBuilderCtor;
        sBuilderAddFilter = builderAddFilter;
        sBuilderRequireFacing = builderRequireFacing;
        sBuilderBuild = builderBuild;
        sCameraFilterCls = filterCls;
        sFilterDefaultId = defaultFilterId;
        sCam2From = cam2From;
        sCam2GetCameraId = cam2GetId;
        sGetCharacteristic = getChar;
        sZoomRangeKey = zoomKey;
        sInitOk = true;
        Log.i(TAG, "init OK (captureCb=" + (sessCbOpt != null) + ")");
    }

    private static String cameraIdOf(Object cameraInfo) {
        if (cameraInfo == null || sCam2From == null || sCam2GetCameraId == null) {
            return null;
        }
        try {
            Object cam2Info = sCam2From.invoke(null, cameraInfo);
            return cam2Info != null ? (String) sCam2GetCameraId.invoke(cam2Info) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object selectorForCameraInfo(Object cameraInfo, int facing) {
        String targetId = cameraIdOf(cameraInfo);
        if (targetId == null || sCameraFilterCls == null) {
            return null;
        }
        try {
            Object filterProxy = java.lang.reflect.Proxy.newProxyInstance(
                    sCameraFilterCls.getClassLoader(),
                    new Class<?>[]{sCameraFilterCls},
                    new CameraIdFilterHandler(targetId)
            );
            Object builder = sCamSelBuilderCtor.newInstance();
            sBuilderRequireFacing.invoke(builder, Integer.valueOf(facing));
            sBuilderAddFilter.invoke(builder, filterProxy);
            return sBuilderBuild.invoke(builder);
        } catch (Throwable t) {
            Log.w(TAG, "selectorForCameraInfo failed for " + targetId, t);
            return null;
        }
    }

    private static final class CameraIdFilterHandler implements java.lang.reflect.InvocationHandler {
        private final String targetId;
        CameraIdFilterHandler(String targetId) { this.targetId = targetId; }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("getIdentifier".equals(name)) {
                return sFilterDefaultId;
            }
            if ("filter".equals(name) && args != null && args.length == 1 && args[0] instanceof List) {
                List<?> input = (List<?>) args[0];
                java.util.ArrayList<Object> out = new java.util.ArrayList<>(1);
                for (int i = 0; i < input.size(); i++) {
                    Object ci = input.get(i);
                    if (targetId.equals(cameraIdOf(ci))) {
                        out.add(ci);
                        break;
                    }
                }
                return out;
            }
            if ("hashCode".equals(name)) {
                return Integer.valueOf(targetId.hashCode());
            }
            if ("equals".equals(name)) {
                return Boolean.valueOf(proxy == (args != null && args.length == 1 ? args[0] : null));
            }
            if ("toString".equals(name)) {
                return "NfGramCameraFilter(" + targetId + ")";
            }
            return null;
        }
    }

    private static float minZoomRatio(Object cameraInfo) {
        if (Build.VERSION.SDK_INT < 30 || cameraInfo == null || sCam2From == null || sGetCharacteristic == null || sZoomRangeKey == null) {
            return 1.0f;
        }
        try {
            Object cam2Info = sCam2From.invoke(null, cameraInfo);
            if (cam2Info == null) {
                return 1.0f;
            }
            Object rangeObj = sGetCharacteristic.invoke(cam2Info, sZoomRangeKey);
            if (rangeObj instanceof Range) {
                Object lower = ((Range<?>) rangeObj).getLower();
                if (lower instanceof Float) {
                    float v = ((Float) lower).floatValue();
                    if (v > 0.0f && Float.isFinite(v)) {
                        return v;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 1.0f;
    }

    public static Object selectSingleCamera(Object session) {
        if (session == null) {
            return null;
        }
        try {
            ensureInit();
            if (!sSessionCls.isInstance(session)) {
                return null;
            }
            if (sIsFrontface.getBoolean(session)) {
                return sDefaultFront;
            }
            Object cached = sWidestBackCache;
            if (cached != null) {
                return cached;
            }
            Object widest = sDefaultBack;
            Object provider = sProvider.get(session);
            boolean canCache = false;
            if (provider != null && Build.VERSION.SDK_INT >= 30) {
                try {
                    Object baseInfo = sGetCameraInfo.invoke(provider, widest);
                    float widestZoom = minZoomRatio(baseInfo) - WIDER_CAMERA_MARGIN;
                    Object infosObj = sGetAvailableCameraInfos.invoke(provider);
                    if (infosObj instanceof List) {
                        List<?> infos = (List<?>) infosObj;
                        for (int i = 0; i < infos.size(); i++) {
                            Object info = infos.get(i);
                            if (info == null) {
                                continue;
                            }
                            Object facing = sGetLensFacing.invoke(info);
                            if (!(facing instanceof Integer) || ((Integer) facing).intValue() != LENS_FACING_BACK) {
                                continue;
                            }
                            float zoom = minZoomRatio(info);
                            if (zoom < widestZoom) {
                                Object sel = selectorForCameraInfo(info, LENS_FACING_BACK);
                                if (sel != null) {
                                    widestZoom = zoom;
                                    widest = sel;
                                }
                            }
                        }
                        canCache = true;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "widestBack scan failed, using default back", t);
                }
            } else if (provider != null) {
                canCache = true;
            }
            if (canCache) {
                sWidestBackCache = widest;
            }
            return widest;
        } catch (Throwable t) {
            Log.e(TAG, "selectSingleCamera failed", t);
            return sDefaultBack;
        }
    }

    /** CameraXSession.buildPreview tail: mirror mode + Camera2 SESSION_CAPTURE_CALLBACK_OPTION + build(). */
    public static Object finishPreviewBuild(Object builder) {
        if (builder == null) {
            return null;
        }
        try {
            ensureInit();
            Object mirror = sGetCameraMirrorMode.invoke(null);
            if (!(mirror instanceof Boolean) || !((Boolean) mirror).booleanValue()) {
                sPreviewSetMirrorMode.invoke(builder, Integer.valueOf(0));
            }
            if (Build.VERSION.SDK_INT >= 29 && sPreviewGetMutableConfig != null
                    && sConfigInsertOption != null && sSessionCaptureCallbackOption != null) {
                try {
                    Object mutCfg = sPreviewGetMutableConfig.invoke(builder);
                    if (mutCfg != null) {
                        sConfigInsertOption.invoke(mutCfg, sSessionCaptureCallbackOption, NfGramActiveLens.CAPTURE_CALLBACK);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "insertOption capture callback failed", t);
                }
            }
            return sPreviewBuild.invoke(builder);
        } catch (Throwable t) {
            Log.e(TAG, "finishPreviewBuild failed", t);
            return null;
        }
    }

    /** CameraXSession.tryBindConcurrentCameras: widest concurrent front+back pair (exteraGram 13.2.2). */
    public static Object tryBindConcurrentCameras(Object session, Object targetFrameRateRange) {
        if (session == null) {
            return null;
        }
        Object provider = null;
        try {
            ensureInit();
            provider = sProvider.get(session);
            if (provider == null) {
                return null;
            }
            Object fps60 = sFps60Range.get(null);
            boolean preferSixty = fps60 != null && fps60.equals(targetFrameRateRange);

            Object frontSel = sDefaultFront;
            Object backSel = sDefaultBack;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    float widestZoom = minZoomRatio(sGetCameraInfo.invoke(provider, backSel)) - WIDER_CAMERA_MARGIN;
                    Object pairsObj = sGetAvailConcurrentInfos.invoke(provider);
                    if (pairsObj instanceof List) {
                        List<?> pairs = (List<?>) pairsObj;
                        for (int i = 0; i < pairs.size(); i++) {
                            Object pairObj = pairs.get(i);
                            if (!(pairObj instanceof List)) {
                                continue;
                            }
                            List<?> pair = (List<?>) pairObj;
                            Object frontInfo = null;
                            Object backInfo = null;
                            for (int j = 0; j < pair.size(); j++) {
                                Object info = pair.get(j);
                                if (info == null) {
                                    continue;
                                }
                                Object facingObj = sGetLensFacing.invoke(info);
                                if (!(facingObj instanceof Integer)) {
                                    continue;
                                }
                                int facing = ((Integer) facingObj).intValue();
                                if (facing == 0) {
                                    frontInfo = info;
                                } else if (facing == LENS_FACING_BACK) {
                                    backInfo = info;
                                }
                            }
                            if (frontInfo == null || backInfo == null) {
                                continue;
                            }
                            float zoom = minZoomRatio(backInfo);
                            if (zoom < widestZoom) {
                                Object fSel = selectorForCameraInfo(frontInfo, 0);
                                Object bSel = selectorForCameraInfo(backInfo, LENS_FACING_BACK);
                                if (fSel != null && bSel != null) {
                                    widestZoom = zoom;
                                    frontSel = fSel;
                                    backSel = bSel;
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "selectWidestConcurrentPair failed, using defaults", t);
                    frontSel = sDefaultFront;
                    backSel = sDefaultBack;
                }
            }

            Object pFront = sBuildPreview.invoke(session, frontSel, Boolean.FALSE, targetFrameRateRange, Boolean.valueOf(preferSixty));
            sPreviewUseCase.set(session, pFront);
            sPreviewSetSurfaceProvider.invoke(pFront, sSurfacePrimary.get(session));

            Object pBack = sBuildPreview.invoke(session, backSel, Boolean.FALSE, targetFrameRateRange, Boolean.valueOf(preferSixty));
            sPreviewUseCaseBack.set(session, pBack);
            Object secSurf = sSurfaceSecondary.get(session);
            if (secSurf != null) {
                sPreviewSetSurfaceProvider.invoke(pBack, secSurf);
            }

            Object frontGroupB = sUseCaseGroupBuilderCtor.newInstance();
            sUseCaseGroupAdd.invoke(frontGroupB, pFront);
            Object frontGroup = sUseCaseGroupBuild.invoke(frontGroupB);

            Object backGroupB = sUseCaseGroupBuilderCtor.newInstance();
            sUseCaseGroupAdd.invoke(backGroupB, pBack);
            Object backGroup = sUseCaseGroupBuild.invoke(backGroupB);

            Object lifecycle = sLifecycle.get(session);
            Object frontCfg = sSingleConfigCtor.newInstance(frontSel, frontGroup, lifecycle);
            Object backCfg = sSingleConfigCtor.newInstance(backSel, backGroup, lifecycle);

            java.util.ArrayList<Object> configs = new java.util.ArrayList<>(2);
            configs.add(frontCfg);
            configs.add(backCfg);
            return sBindConcurrent.invoke(provider, configs);
        } catch (Throwable t) {
            Log.e(TAG, "tryBindConcurrentCameras failed", t);
            if (provider != null && sUnbindAll != null) {
                try {
                    sUnbindAll.invoke(provider);
                } catch (Throwable ignored) {
                }
            }
            return null;
        }
    }

    /** CameraXSession.setZoomRatio routed through NfGramLensSwitcher. */
    public static void setZoomRatio(Object session, float zoom) {
        if (session == null) {
            return;
        }
        try {
            ensureInit();
            Object camCtrl = sCameraControl.get(session);
            if (camCtrl == null) {
                return;
            }
            Object camObj = sCamera.get(session);
            String activeCamId = (String) sGetActiveCameraId.invoke(session);
            float minZoom = ((Float) sGetMinZoomRatio.invoke(session)).floatValue();
            float curZoom = ((Float) sGetZoomRatio.invoke(session)).floatValue();
            NfGramLensSwitcher.dispatchZoom(session, camObj, activeCamId, minZoom, curZoom, zoom);
        } catch (Throwable t) {
            Log.e(TAG, "setZoomRatio failed", t);
            sendZoomRatioDirect(session, zoom);
        }
    }

    static void sendZoomRatioDirect(Object session, float zoom) {
        try {
            ensureInit();
            Object camCtrl = sCameraControl.get(session);
            if (camCtrl != null) {
                sCtrlSetZoomRatio.invoke(camCtrl, Float.valueOf(zoom));
            }
        } catch (Throwable ignored) {
        }
    }
}
