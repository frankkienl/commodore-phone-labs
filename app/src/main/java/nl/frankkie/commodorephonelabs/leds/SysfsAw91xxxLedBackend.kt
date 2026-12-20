package nl.frankkie.commodorephonelabs.leds

import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

interface LedHardwareBackend {
    fun inspect(): LedDiagnostics
    fun ensureEnabled(): LedWriteResult
    fun setChannelBrightness(channel: LedChannel, brightness: Int): LedWriteResult
    fun setAllBrightness(values: Map<LedChannel, Int>): LedWriteResult
}

/**
 * Direct sysfs backend targeting `/sys/class/leds/aw91xxx_led`.
 *
 * Every filesystem operation is wrapped so running on a non-Sailfish device or
 * inside a restricted Android container never crashes the app.
 */
class SysfsAw91xxxLedBackend(
    private val sysLedsRoot: File = File(DEFAULT_SYS_LEDS_ROOT),
    private val driverDir: File = File(DEFAULT_DRIVER_PATH)
) : LedHardwareBackend {

    private val regFile: File get() = File(driverDir, "reg")
    private val hwenFile: File get() = File(driverDir, "hwen")

    override fun inspect(): LedDiagnostics {
        val sysLedsExists = safeCheck { sysLedsRoot.exists() && sysLedsRoot.isDirectory }
        val availableSysLeds = if (sysLedsExists) {
            safeReadList { sysLedsRoot.list()?.sorted().orEmpty() }
        } else {
            emptyList()
        }

        val driverDirExists = safeCheck { driverDir.exists() && driverDir.isDirectory }
        val regExists = safeCheck { regFile.exists() }
        val regReadable = safeCheck { regFile.canRead() }
        val regWritable = safeCheck { regFile.canWrite() }
        val hwenExists = safeCheck { hwenFile.exists() }
        val hwenValue = if (hwenExists) {
            safeReadText { hwenFile.readText(Charsets.US_ASCII).trim() }
        } else {
            null
        }

        val (status, summary, hint) = when {
            !sysLedsExists -> Triple(
                HardwareStatus.SYSFS_UNAVAILABLE,
                "Geen toegang tot /sys/class/leds (geen ondersteunde LED-hardware gevonden).",
                "Op een reguliere Android-telefoon of afgeschermde container is /sys/class/leds meestal niet beschikbaar. De UI werkt wel in simulatiemodus."
            )

            !driverDirExists || !regExists -> Triple(
                HardwareStatus.DRIVER_NOT_FOUND,
                "AW91xxx LED-driver niet gevonden op ${driverDir.path}.",
                "Dit apparaat is waarschijnlijk geen Commodore Phone met Sailfish OS, of Android AppSupport geeft de aw91xxx_led-driver niet door aan de container."
            )

            !regWritable -> Triple(
                HardwareStatus.PERMISSION_DENIED,
                "LED-driver gevonden, maar geen schrijfrechten op ${regFile.path}.",
                "Probeer op Sailfish OS via SSH (als root via devel-su):\nchmod 666 ${regFile.path}\nAls Android AppSupport/SELinux schrijven blijft blokkeren, is een Sailfish-bridge nodig."
            )

            else -> Triple(
                HardwareStatus.READY,
                "AW91xxx LED-driver gevonden en schrijfbaar.",
                if (hwenValue == "0") {
                    "Chip staat momenteel uit (hwen=0). De app probeert deze automatisch in te schakelen."
                } else {
                    null
                }
            )
        }

        return LedDiagnostics(
            isVisible = true,
            driverPath = driverDir.path,
            regPath = regFile.path,
            sysLedsExists = sysLedsExists,
            availableSysLeds = availableSysLeds,
            driverDirExists = driverDirExists,
            regFileExists = regExists,
            regReadable = regReadable,
            regWritable = regWritable,
            hwenFileExists = hwenExists,
            hwenValue = hwenValue,
            status = status,
            summary = summary,
            hint = hint
        )
    }

    override fun ensureEnabled(): LedWriteResult {
        val hwenExists = safeCheck { hwenFile.exists() }
        if (!hwenExists) {
            return LedWriteResult.Success
        }

        val currentValue = safeReadText { hwenFile.readText(Charsets.US_ASCII).trim() }
        if (currentValue == "1") {
            return LedWriteResult.Success
        }

        return writeSinglePayload(hwenFile, "1\n")
    }

    override fun setChannelBrightness(channel: LedChannel, brightness: Int): LedWriteResult {
        val payload = "${LedChannel.formatRegisterCommand(channel, brightness)}\n"
        return writeSinglePayload(regFile, payload)
    }

    override fun setAllBrightness(values: Map<LedChannel, Int>): LedWriteResult {
        for (channel in LedChannel.entries) {
            val brightness = values[channel] ?: continue
            val result = setChannelBrightness(channel, brightness)
            if (result is LedWriteResult.Failure) {
                return result
            }
        }
        return LedWriteResult.Success
    }

    private fun writeSinglePayload(target: File, payload: String): LedWriteResult {
        return try {
            val bytes = payload.toByteArray(Charsets.US_ASCII)
            FileOutputStream(target).use { output ->
                output.write(bytes)
                output.flush()
            }
            LedWriteResult.Success
        } catch (e: FileNotFoundException) {
            val detail = e.message ?: target.path
            val friendly = if (isPermissionError(detail)) {
                "Geen schrijfrechten voor ${target.path}."
            } else {
                "LED-bestand niet gevonden: ${target.path}."
            }
            LedWriteResult.Failure(message = friendly, technicalDetail = detail)
        } catch (e: SecurityException) {
            LedWriteResult.Failure(
                message = "Toegang geweigerd door Android/SELinux voor ${target.path}.",
                technicalDetail = e.message
            )
        } catch (e: IOException) {
            val detail = e.message
            val friendly = if (isPermissionError(detail)) {
                "Geen schrijfrechten voor ${target.path}."
            } else {
                "Schrijven naar ${target.path} is mislukt."
            }
            LedWriteResult.Failure(message = friendly, technicalDetail = detail)
        } catch (e: Throwable) {
            LedWriteResult.Failure(
                message = "Onverwachte fout bij schrijven naar ${target.path}.",
                technicalDetail = "${e::class.java.simpleName}: ${e.message}"
            )
        }
    }

    private fun isPermissionError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return "permission denied" in lower || "eacces" in lower || "eperm" in lower || "read-only" in lower
    }

    private fun safeCheck(block: () -> Boolean): Boolean =
        try {
            block()
        } catch (_: Throwable) {
            false
        }

    private fun safeReadText(block: () -> String): String? =
        try {
            block()
        } catch (_: Throwable) {
            null
        }

    private fun safeReadList(block: () -> List<String>): List<String> =
        try {
            block()
        } catch (_: Throwable) {
            emptyList()
        }

    companion object {
        const val DEFAULT_SYS_LEDS_ROOT: String = "/sys/class/leds"
        const val DEFAULT_DRIVER_PATH: String = "/sys/class/leds/aw91xxx_led"
    }
}
