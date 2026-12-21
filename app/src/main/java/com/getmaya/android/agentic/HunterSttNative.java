package com.getmaya.android.agentic;

import androidx.annotation.Keep;

/**
 * Clean-room JNI declaration bridge for the user-supplied Maya Hunter STT
 * ARM64 library. The class and native method names intentionally match the
 * exported JNI symbols in libhunterstt_jni.so.
 *
 * The Hunter model package is a separate download; this bridge does not invent
 * or bundle model weights.
 */
@Keep
public final class HunterSttNative {
    private static final Object LOAD_LOCK = new Object();
    private static volatile boolean loaded;
    private static volatile String loadError;

    private HunterSttNative() {}

    /** Loads ONNX Runtime before the JNI library that links against it. */
    public static String load() {
        if (loaded) return null;
        synchronized (LOAD_LOCK) {
            if (loaded) return null;
            if (loadError != null) return loadError;
            try {
                System.loadLibrary("onnxruntime");
                System.loadLibrary("hunterstt_jni");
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

    public static native long nativeOpen(String path, int threads);
    public static native int[] nativeRun(long handle, float[] audio, int blank);
    public static native float nativeLastConfidence(long handle);
    public static native boolean nativeHasLogprobs(long handle);
    public static native float[] nativeRunLogprobs(long handle, float[] audio);
    public static native void nativeClose(long handle);
}
