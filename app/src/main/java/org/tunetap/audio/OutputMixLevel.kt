package org.tunetap.audio

import android.media.audiofx.Visualizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

/**
 * How loud the phone's output is, a few times a second, and nothing else:
 * no audio is read or kept. Used to tell when music on this phone pauses
 * or resumes, so lyrics can pause with it.
 */
class OutputMixLevel @Inject constructor() {

    /** Output level in dBFS every [everyMs]; ends quietly if the visualizer is unavailable. */
    fun levels(everyMs: Long = 250): Flow<Float> = flow {
        val v = try {
            Visualizer(0).apply {
                enabled = false
                measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
                scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
                enabled = true
            }
        } catch (e: Exception) {
            return@flow
        }
        try {
            val m = Visualizer.MeasurementPeakRms()
            while (true) {
                if (v.getMeasurementPeakRms(m) != Visualizer.SUCCESS) return@flow
                emit(m.mRms / 100f) // millibels to dB
                delay(everyMs)
            }
        } finally {
            runCatching { v.enabled = false }
            v.release()
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        /** Below this the output is silent: nothing is playing. */
        const val SILENT_DB = -70f
    }
}
