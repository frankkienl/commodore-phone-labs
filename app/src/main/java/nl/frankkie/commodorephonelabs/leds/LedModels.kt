package nl.frankkie.commodorephonelabs.leds

import androidx.annotation.StringRes
import nl.frankkie.commodorephonelabs.R

/**
 * The five physical Commodore rainbow LEDs mapped on the Awinic AW9110B/AW9106B
 * I2C LED driver (`/sys/class/leds/aw91xxx_led`).
 */
enum class LedChannel(
    val register: Int,
    @get:StringRes val displayNameRes: Int,
    val argbColor: Long
) {
    RED(register = 0x20, displayNameRes = R.string.led_channel_red, argbColor = 0xFFE53935),
    ORANGE(register = 0x21, displayNameRes = R.string.led_channel_orange, argbColor = 0xFFFB8C00),
    YELLOW(register = 0x22, displayNameRes = R.string.led_channel_yellow, argbColor = 0xFFFDD835),
    GREEN(register = 0x23, displayNameRes = R.string.led_channel_green, argbColor = 0xFF43A047),
    BLUE(register = 0x24, displayNameRes = R.string.led_channel_blue, argbColor = 0xFF1E88E5);

    val registerHex: String
        get() = "0x%02x".format(register)

    companion object {
        const val MIN_BRIGHTNESS: Int = 0
        const val MAX_BRIGHTNESS: Int = 255

        fun clampBrightness(value: Int): Int = value.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)

        fun formatRegisterCommand(channel: LedChannel, brightness: Int): String {
            val clamped = clampBrightness(brightness)
            return "0x%02x 0x%02x".format(channel.register, clamped)
        }

        fun allOff(): Map<LedChannel, Int> = entries.associateWith { MIN_BRIGHTNESS }

        fun allAt(brightness: Int): Map<LedChannel, Int> {
            val clamped = clampBrightness(brightness)
            return entries.associateWith { clamped }
        }
    }
}

enum class HardwareStatus {
    READY,
    PERMISSION_DENIED,
    DRIVER_NOT_FOUND,
    SYSFS_UNAVAILABLE
}

data class LedDiagnostics(
    val isVisible: Boolean,
    val driverPath: String,
    val regPath: String,
    val sysLedsExists: Boolean,
    val availableSysLeds: List<String>,
    val driverDirExists: Boolean,
    val regFileExists: Boolean,
    val regReadable: Boolean,
    val regWritable: Boolean,
    val hwenFileExists: Boolean,
    val hwenValue: String?,
    val status: HardwareStatus
)

enum class LedWriteErrorReason {
    PERMISSION_DENIED,
    FILE_NOT_FOUND,
    SELINUX_DENIED,
    WRITE_FAILED,
    UNEXPECTED
}

sealed interface LedWriteResult {
    data object Success : LedWriteResult
    data class Failure(
        val reason: LedWriteErrorReason,
        val targetPath: String,
        val technicalDetail: String? = null
    ) : LedWriteResult
}
