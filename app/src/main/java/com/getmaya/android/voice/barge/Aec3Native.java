package com.getmaya.android.voice.barge;

import androidx.annotation.Keep;

/**
 * Clean-room JNI declaration bridge for the user-supplied Maya AEC3 ARM64
 * library. Keep this package/class/method naming aligned with its JNI exports.
 */
@Keep
public final class Aec3Native {
    private static final Object LOAD_LOCK = new Object();
    private static volatile boolean loaded;
    private static volatile String loadError;

    private Aec3Native() {}

    public static String load() {
        if (loaded) return null;
        synchronized (LOAD_LOCK) {
            if (loaded) return null;
            if (loadError != null) return loadError;
            try {
                System.loadLibrary("maya_aec3");
                loaded = true;
                return null;
            } catch (Throwable failure) {
                loadError = failure.getClass().getSimpleName() + ": "
                    + (failure.getMessage() == null ? "native load failed" : failure.getMessage());
                return loadError;
            }
        }
    }

    public static boolean isAvailable() {
        return load() == null;
    }

    public static String unavailableReason() {
        load();
        return loadError;
    }

    public static native long nativeCreate(int sampleRate);
    public static native int nativeSetStreamDelayMs(long handle, int milliseconds);
    public static native int nativeProcessRender(long handle, short[] pcm);
    public static native int nativeProcessCapture(long handle, short[] pcm, short[] output);
    public static native int nativeMetrics(long handle, float[] output);
    public static native void nativeDestroy(long handle);
}
