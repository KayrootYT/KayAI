package com.kayai.assistant.voice

import com.getmaya.android.voice.barge.Aec3Native
import java.io.Closeable

/**
 * Small lifecycle-safe owner for a Maya AEC3 native stream.
 *
 * Audio capture/playback must feed matching PCM frames at the same sample rate.
 * This class deliberately does not claim to perform resampling or VAD.
 */
class MayaAec3Processor private constructor(
    private var nativeHandle: Long,
    val sampleRate: Int
) : Closeable {

    companion object {
        fun create(sampleRate: Int): MayaAec3Processor {
            require(sampleRate > 0) { "Sample rate must be positive." }
            Aec3Native.load()?.let { throw IllegalStateException("Maya AEC3 unavailable: $it") }
            val handle = Aec3Native.nativeCreate(sampleRate)
            check(handle != 0L) { "Maya AEC3 could not create a processor at $sampleRate Hz." }
            return MayaAec3Processor(handle, sampleRate)
        }
    }

    @Synchronized
    fun setStreamDelayMs(milliseconds: Int) {
        require(milliseconds in 0..500) { "Stream delay must be between 0 and 500 ms." }
        val result = Aec3Native.nativeSetStreamDelayMs(requireHandle(), milliseconds)
        check(result >= 0) { "Maya AEC3 rejected the stream delay (code $result)." }
    }

    /** Supplies the speaker/render reference before the matching microphone frame. */
    @Synchronized
    fun processRender(pcm: ShortArray) {
        require(pcm.isNotEmpty()) { "Render PCM frame is empty." }
        val result = Aec3Native.nativeProcessRender(requireHandle(), pcm)
        check(result >= 0) { "Maya AEC3 render processing failed (code $result)." }
    }

    /** Returns the echo-cancelled microphone PCM frame. */
    @Synchronized
    fun processCapture(pcm: ShortArray): ShortArray {
        require(pcm.isNotEmpty()) { "Capture PCM frame is empty." }
        val output = ShortArray(pcm.size)
        val result = Aec3Native.nativeProcessCapture(requireHandle(), pcm, output)
        check(result >= 0) { "Maya AEC3 capture processing failed (code $result)." }
        return output
    }

    @Synchronized
    override fun close() {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeHandle = 0L
            Aec3Native.nativeDestroy(handle)
        }
    }

    private fun requireHandle(): Long =
        nativeHandle.takeIf { it != 0L }
            ?: throw IllegalStateException("Maya AEC3 processor is closed.")
}
