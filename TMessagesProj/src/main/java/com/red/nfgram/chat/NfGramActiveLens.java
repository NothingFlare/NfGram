/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 CameraActiveLens ported from exteraGram 13.2.2 for NfGram 13.1.1 (classes9.dex).

*/

package com.red.nfgram.chat;

import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class NfGramActiveLens {
    private static final int RESULT_INTERVAL = 4;

    private static final Map<String, String> ACTIVE_PHYSICAL_CAMERA_IDS = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Runnable NOTIFY_LISTENERS = new NotifyListenersRunnable();

    public static final CameraCaptureSession.CaptureCallback CAPTURE_CALLBACK = new ActiveLensCaptureCallback();

    private NfGramActiveLens() {}

    public static void onCaptureResult(String logicalCameraId, TotalCaptureResult result) {
        if (Build.VERSION.SDK_INT < 29 || logicalCameraId == null || result == null
                || result.getFrameNumber() % RESULT_INTERVAL != 0) {
            return;
        }
        String physicalCameraId = result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID);
        if (physicalCameraId == null) {
            return;
        }
        String previous = ACTIVE_PHYSICAL_CAMERA_IDS.put(logicalCameraId, physicalCameraId);
        if (!physicalCameraId.equals(previous) && !LISTENERS.isEmpty()) {
            MAIN_HANDLER.post(NOTIFY_LISTENERS);
        }
    }

    public static String get(String logicalCameraId) {
        return logicalCameraId == null ? null : ACTIVE_PHYSICAL_CAMERA_IDS.get(logicalCameraId);
    }

    public static void addListener(Runnable listener) {
        if (listener != null) {
            LISTENERS.addIfAbsent(listener);
        }
    }

    public static void removeListener(Runnable listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    private static final class NotifyListenersRunnable implements Runnable {
        @Override
        public void run() {
            for (Runnable listener : LISTENERS) {
                listener.run();
            }
        }
    }

    private static final class ActiveLensCaptureCallback extends CameraCaptureSession.CaptureCallback {
        @Override
        public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request,
                                       TotalCaptureResult result) {
            if (session != null && session.getDevice() != null) {
                onCaptureResult(session.getDevice().getId(), result);
            }
        }
    }
}
