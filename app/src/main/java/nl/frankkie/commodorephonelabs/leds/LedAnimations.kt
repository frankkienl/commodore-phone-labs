package nl.frankkie.commodorephonelabs.leds

import androidx.annotation.StringRes
import nl.frankkie.commodorephonelabs.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class LedAnimation(
    @get:StringRes val displayNameRes: Int,
    @get:StringRes val descriptionRes: Int,
    val baseFrameIntervalMs: Long
) {
    KITT(
        displayNameRes = R.string.led_anim_kitt_name,
        descriptionRes = R.string.led_anim_kitt_desc,
        baseFrameIntervalMs = 85L
    ),
    RAINBOW_WAVE(
        displayNameRes = R.string.led_anim_rainbow_wave_name,
        descriptionRes = R.string.led_anim_rainbow_wave_desc,
        baseFrameIntervalMs = 55L
    ),
    BREATHE(
        displayNameRes = R.string.led_anim_breathe_name,
        descriptionRes = R.string.led_anim_breathe_desc,
        baseFrameIntervalMs = 50L
    ),
    COMMODORE_BOOT(
        displayNameRes = R.string.led_anim_commodore_boot_name,
        descriptionRes = R.string.led_anim_commodore_boot_desc,
        baseFrameIntervalMs = 150L
    ),
    SPARKLE(
        displayNameRes = R.string.led_anim_sparkle_name,
        descriptionRes = R.string.led_anim_sparkle_desc,
        baseFrameIntervalMs = 90L
    )
}

object LedAnimationEngine {

    private val channels = LedChannel.entries
    private val kittPositions = listOf(0, 1, 2, 3, 4, 3, 2, 1)

    /**
     * Computes brightness values (`0..255`) for all 5 LEDs at the given [frameIndex].
     */
    fun frameFor(
        animation: LedAnimation,
        frameIndex: Int,
        random: Random = Random.Default
    ): Map<LedChannel, Int> {
        val safeFrame = frameIndex.coerceAtLeast(0)
        return when (animation) {
            LedAnimation.KITT -> kittFrame(safeFrame)
            LedAnimation.RAINBOW_WAVE -> rainbowWaveFrame(safeFrame)
            LedAnimation.BREATHE -> breatheFrame(safeFrame)
            LedAnimation.COMMODORE_BOOT -> commodoreBootFrame(safeFrame)
            LedAnimation.SPARKLE -> sparkleFrame(random)
        }
    }

    /**
     * Scales the frame interval by [speedMultiplier] (e.g. 0.5 = half speed, 2.0 = double speed).
     */
    fun frameDelayMs(animation: LedAnimation, speedMultiplier: Float): Long {
        val safeMultiplier = speedMultiplier.coerceIn(0.4f, 2.5f)
        return (animation.baseFrameIntervalMs / safeMultiplier).roundToInt().coerceAtLeast(25)
            .toLong()
    }

    private fun kittFrame(frameIndex: Int): Map<LedChannel, Int> {
        val head = kittPositions[frameIndex % kittPositions.size]
        val prev = kittPositions[(frameIndex - 1).mod(kittPositions.size)]
        val tail = kittPositions[(frameIndex - 2).mod(kittPositions.size)]

        return channels.mapIndexed { idx, channel ->
            val brightness = when (idx) {
                head -> 220
                prev -> 75
                tail -> 20
                else -> 0
            }
            channel to brightness
        }.toMap()
    }

    private fun rainbowWaveFrame(frameIndex: Int): Map<LedChannel, Int> {
        val phaseStep = (2.0 * PI) / 28.0
        val channelSpread = (2.0 * PI) / channels.size.toDouble()
        return channels.mapIndexed { idx, channel ->
            val angle = frameIndex * phaseStep - idx * channelSpread
            val normalized = (sin(angle) + 1.0) / 2.0
            // Apply a subtle curve so dark valleys look crisp on physical LEDs.
            val brightness = (normalized * normalized * 235.0).roundToInt()
            channel to LedChannel.clampBrightness(brightness)
        }.toMap()
    }

    private fun breatheFrame(frameIndex: Int): Map<LedChannel, Int> {
        val phaseStep = (2.0 * PI) / 48.0
        val normalized = (sin(frameIndex * phaseStep - PI / 2.0) + 1.0) / 2.0
        val brightness = LedChannel.clampBrightness((normalized * normalized * 220.0).roundToInt())
        return channels.associateWith { brightness }
    }

    private fun commodoreBootFrame(frameIndex: Int): Map<LedChannel, Int> {
        // 0..4: light up channels 1 by 1
        // 5..7: hold full rainbow
        // 8: dip
        // 9..10: bright flash
        // 11..12: fade out & pause
        val step = frameIndex % 13
        return when {
            step in 0..4 -> channels.mapIndexed { idx, channel ->
                channel to if (idx <= step) 180 else 0
            }.toMap()

            step in 5..7 -> LedChannel.allAt(180)
            step == 8 -> LedChannel.allAt(35)
            step in 9..10 -> LedChannel.allAt(245)
            step == 11 -> LedChannel.allAt(60)
            else -> LedChannel.allOff()
        }
    }

    private fun sparkleFrame(random: Random): Map<LedChannel, Int> {
        val primaryIndex = random.nextInt(channels.size)
        return channels.mapIndexed { idx, channel ->
            val brightness = when {
                idx == primaryIndex -> random.nextInt(150, 256)
                abs(idx - primaryIndex) == 1 && random.nextBoolean() -> random.nextInt(25, 95)
                random.nextInt(5) == 0 -> random.nextInt(40, 140)
                else -> 0
            }
            channel to LedChannel.clampBrightness(brightness)
        }.toMap()
    }
}
