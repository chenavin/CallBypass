package com.chenavin.callrecorder

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Checks the part that makes the faint other side audible. */
class GainProcessorTest {
    private val rate = 48_000

    private fun tone(amplitude: Int, seconds: Int = 1) =
        ShortArray(rate * seconds) { (amplitude * sin(2 * PI * 440 * it / rate)).toInt().toShort() }

    private fun peakAfter(input: ShortArray): Int {
        GainProcessor(rate, 30f).process(input, input.size)
        return input.drop(input.size / 2).maxOf { abs(it.toInt()) }
    }

    @Test fun `faint voice is raised a lot`() = assertTrue(peakAfter(tone(300)) > 3000)

    @Test fun `loud voice is left about as it was`() = assertTrue(peakAfter(tone(20_000)) in 18_000..22_000)

    @Test fun `silence stays silent`() = assertTrue(peakAfter(ShortArray(rate)) == 0)
}
