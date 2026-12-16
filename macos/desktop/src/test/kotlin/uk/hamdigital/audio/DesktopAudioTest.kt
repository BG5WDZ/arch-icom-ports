// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.audio

import org.junit.Assert.assertTrue
import org.junit.Test

/** Sanity checks for the JavaSound device discovery used by the microphone selector / PTT. */
class DesktopAudioTest {
    @Test fun inputDevicesAreListedWithoutBlankNames() {
        val names = DesktopAudio.inputDeviceNames()
        println("JavaSound input devices: $names")
        assertTrue(names.none { it.isBlank() })
    }

    /** A capture line that never produces data: read() returns 0 immediately (stalled device / HFP switch). */
    private class ZeroLine : javax.sound.sampled.TargetDataLine {
        private val fmt = javax.sound.sampled.AudioFormat(16000f, 16, 1, true, false)
        override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        override fun open(format: javax.sound.sampled.AudioFormat?, bufferSize: Int) {}
        override fun open(format: javax.sound.sampled.AudioFormat?) {}
        override fun open() {}
        override fun close() {}
        override fun drain() {}
        override fun flush() {}
        override fun start() {}
        override fun stop() {}
        override fun isRunning(): Boolean = false
        override fun isActive(): Boolean = false
        override fun getFormat(): javax.sound.sampled.AudioFormat = fmt
        override fun getBufferSize(): Int = 4096
        override fun available(): Int = 0
        override fun getFramePosition(): Int = 0
        override fun getLongFramePosition(): Long = 0
        override fun getMicrosecondPosition(): Long = 0
        override fun getLevel(): Float = 0f
        override fun isOpen(): Boolean = true
        override fun getLineInfo(): javax.sound.sampled.Line.Info = javax.sound.sampled.DataLine.Info(javax.sound.sampled.TargetDataLine::class.java, fmt)
        override fun addLineListener(listener: javax.sound.sampled.LineListener?) {}
        override fun removeLineListener(listener: javax.sound.sampled.LineListener?) {}
        override fun getControls(): Array<javax.sound.sampled.Control> = emptyArray()
        override fun isControlSupported(control: javax.sound.sampled.Control.Type?): Boolean = false
        override fun getControl(control: javax.sound.sampled.Control.Type?): javax.sound.sampled.Control = throw IllegalArgumentException()
    }

    @Test fun stalledInputLineReturnsPromptlyInsteadOfBusySpinning() {
        val started = System.nanoTime()
        val n = DesktopAudio.readShorts(ZeroLine(), ShortArray(320))
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("readShorts returned $n", n == 0)
        assertTrue("readShorts took ${elapsedMs}ms (must not busy-spin)", elapsedMs < 1000)
    }

    @Test fun defaultInputCanBeOpenedAndRead() {
        val opened = DesktopAudio.openInput(16000, null)
        try {
            assertTrue(opened.rate > 0)
            val buf = ShortArray(320)
            val n = DesktopAudio.readShorts(opened.line, buf, buf.size)
            println("default input @${opened.rate}Hz read $n samples")
            // Some headless/virtual environments could return -1; on a normal Mac input it returns data.
            if (n >= 0) assertTrue(n > 0)
        } finally {
            runCatching { opened.line.stop() }
            runCatching { opened.line.close() }
        }
    }
}
