package app.vitune.android.ui.screens.recap

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val SPECTRUM_BANDS = 12

private const val WINDOW = 2048
private const val HOP = 512
private const val HISTORY = 512
private const val LOWEST_HZ = 60f
private const val HIGHEST_HZ = 10_000f
private const val QUIET_DB = -54f
private const val PEAK_DECAY_DB = 0.008f
private const val AVERAGE_WEIGHT = 0.008f
private const val HEADROOM_DB = 3f
private const val MINIMUM_RANGE_DB = 12f
private const val CONTRAST = 1.3f

@OptIn(UnstableApi::class)
class RecapSpectrum : BaseAudioProcessor() {
    private class Moment(val timeUs: Long, val levels: FloatArray)

    private val history = ArrayDeque<Moment>(HISTORY)
    private val hann = FloatArray(WINDOW) { 0.5f - 0.5f * cos(2 * PI.toFloat() * it / WINDOW) }
    private val cosines = FloatArray(WINDOW / 2) { cos(2 * PI.toFloat() * it / WINDOW) }
    private val sines = FloatArray(WINDOW / 2) { -sin(2 * PI.toFloat() * it / WINDOW) }
    private val samples = FloatArray(WINDOW)
    private val real = FloatArray(WINDOW)
    private val imaginary = FloatArray(WINDOW)
    private val peaks = FloatArray(SPECTRUM_BANDS) { QUIET_DB }
    private val averages = FloatArray(SPECTRUM_BANDS) { QUIET_DB }

    private var filled = 0
    private var frames = 0L
    private var offsetUs = 0L

    fun levelsAt(positionMs: Long): FloatArray? = synchronized(history) {
        val timeUs = positionMs * 1000
        val index = history.indexOfLast { it.timeUs <= timeUs }
        val from = history.getOrNull(index) ?: return null
        val to = history.getOrNull(index + 1) ?: return from.levels
        val progress = (timeUs - from.timeUs).toFloat() / (to.timeUs - from.timeUs)

        FloatArray(SPECTRUM_BANDS) { from.levels[it] + (to.levels[it] - from.levels[it]) * progress }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        offsetUs = streamMetadata.positionOffsetUs
        frames = 0
        filled = 0
        synchronized(history) { history.clear() }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val channels = inputAudioFormat.channelCount
        val input = inputBuffer.asReadOnlyBuffer().order(inputBuffer.order()).asShortBuffer()

        while (input.remaining() >= channels) {
            var sum = 0f
            repeat(channels) { sum += input.get() }
            samples[filled++] = sum / channels / Short.MAX_VALUE
            frames++

            if (filled == WINDOW) {
                analyze()
                samples.copyInto(samples, destinationOffset = 0, startIndex = HOP)
                filled = WINDOW - HOP
            }
        }

        replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
    }

    private fun analyze() {
        for (i in 0 until WINDOW) {
            real[i] = samples[i] * hann[i]
            imaginary[i] = 0f
        }
        transform()

        val binHz = inputAudioFormat.sampleRate.toFloat() / WINDOW
        val levels = FloatArray(SPECTRUM_BANDS) { band ->
            val from = (edge(band) / binHz).toInt().coerceIn(1, WINDOW / 2 - 1)
            val to = (edge(band + 1) / binHz).toInt().coerceIn(from + 1, WINDOW / 2)
            var power = 0f
            for (bin in from until to) power += real[bin] * real[bin] + imaginary[bin] * imaginary[bin]

            val loudness = 20f * log10(sqrt(power) * 4 / WINDOW + 1e-6f)
            peaks[band] = maxOf(loudness, peaks[band] - PEAK_DECAY_DB, QUIET_DB)
            averages[band] += (loudness - averages[band]) * AVERAGE_WEIGHT

            val floor = minOf(averages[band] - HEADROOM_DB, peaks[band] - MINIMUM_RANGE_DB)
            ((loudness - floor) / (peaks[band] - floor)).coerceIn(0f, 1f).pow(CONTRAST)
        }
        val timeUs = offsetUs + (frames - WINDOW / 2) * C.MICROS_PER_SECOND / inputAudioFormat.sampleRate

        synchronized(history) {
            if (history.size == HISTORY) history.removeFirst()
            history.addLast(Moment(timeUs, levels))
        }
    }

    private fun edge(band: Int) = LOWEST_HZ * (HIGHEST_HZ / LOWEST_HZ).pow(band.toFloat() / SPECTRUM_BANDS)

    private fun transform() {
        var j = 0
        for (i in 1 until WINDOW) {
            var bit = WINDOW shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                real[i] = real[j].also { real[j] = real[i] }
            }
        }

        var length = 2
        while (length <= WINDOW) {
            val half = length / 2
            for (k in 0 until half) {
                val c = cosines[k * (WINDOW / length)]
                val s = sines[k * (WINDOW / length)]

                for (a in k until WINDOW step length) {
                    val b = a + half
                    val x = real[b] * c - imaginary[b] * s
                    val y = real[b] * s + imaginary[b] * c
                    real[b] = real[a] - x
                    imaginary[b] = imaginary[a] - y
                    real[a] += x
                    imaginary[a] += y
                }
            }
            length *= 2
        }
    }
}
