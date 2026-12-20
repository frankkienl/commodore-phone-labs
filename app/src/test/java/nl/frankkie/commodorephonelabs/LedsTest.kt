package nl.frankkie.commodorephonelabs

import nl.frankkie.commodorephonelabs.leds.HardwareStatus
import nl.frankkie.commodorephonelabs.leds.LedAnimation
import nl.frankkie.commodorephonelabs.leds.LedAnimationEngine
import nl.frankkie.commodorephonelabs.leds.LedChannel
import nl.frankkie.commodorephonelabs.leds.LedWriteResult
import nl.frankkie.commodorephonelabs.leds.SysfsAw91xxxLedBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

class LedsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun formatsRegisterCommandsAndClampsBrightness() {
        assertEquals("0x20 0x50", LedChannel.formatRegisterCommand(LedChannel.RED, 0x50))
        assertEquals("0x21 0x00", LedChannel.formatRegisterCommand(LedChannel.ORANGE, -25))
        assertEquals("0x22 0xff", LedChannel.formatRegisterCommand(LedChannel.YELLOW, 999))
        assertEquals("0x23 0x0f", LedChannel.formatRegisterCommand(LedChannel.GREEN, 15))
        assertEquals("0x24 0x80", LedChannel.formatRegisterCommand(LedChannel.BLUE, 128))
    }

    @Test
    fun reportsMissingSysfsGracefullyWithoutCrashing() {
        val missingRoot = File(tempFolder.root, "does-not-exist")
        val missingDriver = File(missingRoot, "aw91xxx_led")
        val backend = SysfsAw91xxxLedBackend(
            sysLedsRoot = missingRoot,
            driverDir = missingDriver
        )

        val diagnostics = backend.inspect()
        assertEquals(HardwareStatus.SYSFS_UNAVAILABLE, diagnostics.status)
        assertFalse(diagnostics.sysLedsExists)
        assertFalse(diagnostics.driverDirExists)
        assertFalse(diagnostics.regFileExists)

        val writeResult = backend.setChannelBrightness(LedChannel.RED, 128)
        assertTrue(writeResult is LedWriteResult.Failure)
    }

    @Test
    fun reportsDriverNotFoundWhenSysLedsExistsWithoutAw91xxx() {
        val sysRoot = tempFolder.newFolder("leds")
        File(sysRoot, "lcd-backlight").mkdir()
        File(sysRoot, "vibrator").mkdir()

        val backend = SysfsAw91xxxLedBackend(
            sysLedsRoot = sysRoot,
            driverDir = File(sysRoot, "aw91xxx_led")
        )

        val diagnostics = backend.inspect()
        assertEquals(HardwareStatus.DRIVER_NOT_FOUND, diagnostics.status)
        assertTrue(diagnostics.sysLedsExists)
        assertEquals(listOf("lcd-backlight", "vibrator"), diagnostics.availableSysLeds)
        assertFalse(diagnostics.driverDirExists)
    }

    @Test
    fun writesRegisterPayloadsAndEnablesHwenWhenReady() {
        val sysRoot = tempFolder.newFolder("leds")
        val driverDir = File(sysRoot, "aw91xxx_led").apply { mkdir() }
        val regFile = File(driverDir, "reg").apply { writeText("") }
        val hwenFile = File(driverDir, "hwen").apply { writeText("0\n") }

        val backend = SysfsAw91xxxLedBackend(
            sysLedsRoot = sysRoot,
            driverDir = driverDir
        )

        val initial = backend.inspect()
        assertEquals(HardwareStatus.READY, initial.status)
        assertTrue(initial.regWritable)
        assertEquals("0", initial.hwenValue)

        assertEquals(LedWriteResult.Success, backend.ensureEnabled())
        assertEquals("1", hwenFile.readText().trim())

        assertEquals(LedWriteResult.Success, backend.setChannelBrightness(LedChannel.BLUE, 0x7f))
        assertEquals("0x24 0x7f\n", regFile.readText())
    }

    @Test
    fun animationsProduceValidBrightnessValuesForAllChannels() {
        val rng = Random(42)
        for (animation in LedAnimation.entries) {
            for (frameIndex in 0 until 60) {
                val frame = LedAnimationEngine.frameFor(animation, frameIndex, random = rng)
                assertEquals(LedChannel.entries.size, frame.size)
                for (channel in LedChannel.entries) {
                    val value = frame[channel] ?: error("Missing channel $channel")
                    assertTrue(
                        "Out-of-range brightness $value for $animation frame $frameIndex",
                        value in LedChannel.MIN_BRIGHTNESS..LedChannel.MAX_BRIGHTNESS
                    )
                }
            }
            val slowDelay = LedAnimationEngine.frameDelayMs(animation, 0.5f)
            val fastDelay = LedAnimationEngine.frameDelayMs(animation, 2.0f)
            assertTrue(slowDelay > fastDelay)
        }
    }

    @Test
    fun kittAnimationBouncesAcrossRainbowOrder() {
        val expectedHeads = listOf(
            LedChannel.RED,
            LedChannel.ORANGE,
            LedChannel.YELLOW,
            LedChannel.GREEN,
            LedChannel.BLUE,
            LedChannel.GREEN,
            LedChannel.YELLOW,
            LedChannel.ORANGE
        )
        expectedHeads.forEachIndexed { frameIndex, expectedChannel ->
            val frame = LedAnimationEngine.frameFor(LedAnimation.KITT, frameIndex)
            val brightestChannel = frame.maxBy { it.value }.key
            assertEquals(expectedChannel, brightestChannel)
        }
    }
}
