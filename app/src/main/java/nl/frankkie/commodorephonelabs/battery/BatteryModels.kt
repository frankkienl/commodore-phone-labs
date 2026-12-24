package nl.frankkie.commodorephonelabs.battery

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class BatteryChargeStatus(val wireName: String, val displayNameNl: String) {
    CHARGING("CHARGING", "Laden"),
    DISCHARGING("DISCHARGING", "Ontladen"),
    FULL("FULL", "Vol"),
    NOT_CHARGING("NOT_CHARGING", "Niet aan het laden"),
    UNKNOWN("UNKNOWN", "Onbekend");

    companion object {
        fun fromWireName(raw: String?): BatteryChargeStatus =
            entries.firstOrNull { it.wireName.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class BatteryPluggedSource(val wireName: String, val displayNameNl: String) {
    NONE("NONE", "Accu"),
    AC("AC", "Netstroom"),
    USB("USB", "USB"),
    WIRELESS("WIRELESS", "Draadloos"),
    DOCK("DOCK", "Dock"),
    UNKNOWN("UNKNOWN", "Onbekend");

    companion object {
        fun fromWireName(raw: String?): BatteryPluggedSource =
            entries.firstOrNull { it.wireName.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class BatterySampleSource(val wireName: String, val displayNameNl: String) {
    PERIODIC("PERIODIC", "Periodiek"),
    CHARGING_EVENT("CHARGING_EVENT", "Lader aangesloten"),
    MONITOR_START("MONITOR_START", "Monitor gestart"),
    MANUAL("MANUAL", "Handmatig");

    companion object {
        fun fromWireName(raw: String?): BatterySampleSource =
            entries.firstOrNull { it.wireName.equals(raw, ignoreCase = true) } ?: PERIODIC
    }
}

enum class MonitorInterval(val minutes: Int, val labelNl: String) {
    MIN_15(15, "15 min"),
    MIN_30(30, "30 min"),
    MIN_60(60, "60 min");

    val intervalMillis: Long
        get() = minutes * 60_000L

    val flexMillis: Long
        get() = when (this) {
            MIN_15 -> 5 * 60_000L
            MIN_30 -> 5 * 60_000L
            MIN_60 -> 10 * 60_000L
        }

    companion object {
        fun fromMinutes(minutes: Int): MonitorInterval =
            entries.firstOrNull { it.minutes == minutes } ?: MIN_15
    }
}

data class BatterySample(
    val id: Long = 0L,
    val timestampMillis: Long,
    val levelPct: Int,
    val isCharging: Boolean,
    val status: BatteryChargeStatus,
    val pluggedSource: BatteryPluggedSource,
    val currentNowMicroAmps: Int? = null,
    val currentAvgMicroAmps: Int? = null,
    val chargeCounterMicroAh: Int? = null,
    val voltageMilliVolts: Int? = null,
    val temperatureTenthsC: Int? = null,
    val sampleSource: BatterySampleSource = BatterySampleSource.PERIODIC
) {
    val currentNowMilliAmps: Double?
        get() = currentNowMicroAmps?.let { it / 1000.0 }

    val currentAvgMilliAmps: Double?
        get() = currentAvgMicroAmps?.let { it / 1000.0 }

    val chargeCounterMilliAh: Double?
        get() = chargeCounterMicroAh?.let { it / 1000.0 }

    val voltageVolts: Double?
        get() = voltageMilliVolts?.let { it / 1000.0 }

    val temperatureCelsius: Double?
        get() = temperatureTenthsC?.let { it / 10.0 }

    val powerNowMilliWatts: Double?
        get() {
            val mv = voltageMilliVolts ?: return null
            val ua = currentNowMicroAmps ?: return null
            return (mv / 1000.0) * (ua / 1000.0)
        }

    val powerAvgMilliWatts: Double?
        get() {
            val mv = voltageMilliVolts ?: return null
            val ua = currentAvgMicroAmps ?: return null
            return (mv / 1000.0) * (ua / 1000.0)
        }
}

data class BatterySummaryStats(
    val totalSamples: Int = 0,
    val firstTimestampMillis: Long? = null,
    val lastTimestampMillis: Long? = null,
    val minLevelPct: Int? = null,
    val maxLevelPct: Int? = null,
    val chargingSamples: Int = 0,
    val dischargingSamples: Int = 0,
    val avgDischargeCurrentMa: Double? = null,
    val avgDischargePowerMw: Double? = null,
    val avgDrainPctPerHour: Double? = null
)

object BatteryStatsCalculator {
    private const val MIN_PAIR_INTERVAL_MS = 60_000L
    private const val MAX_PAIR_INTERVAL_MS = 6 * 3_600_000L

    fun calculate(samples: List<BatterySample>): BatterySummaryStats {
        if (samples.isEmpty()) return BatterySummaryStats()

        val sorted = samples.sortedBy { it.timestampMillis }
        val minLevel = sorted.minOf { it.levelPct }
        val maxLevel = sorted.maxOf { it.levelPct }
        val chargingCount = sorted.count { it.isCharging }
        val dischargingCount = sorted.size - chargingCount

        var totalChargeDeltaUah = 0.0
        var totalChargeHours = 0.0
        var weightedVoltageSum = 0.0
        var weightedVoltageHours = 0.0

        var totalLevelDropPct = 0.0
        var totalLevelHours = 0.0

        for (index in 1 until sorted.size) {
            val prev = sorted[index - 1]
            val curr = sorted[index]
            if (prev.isCharging || curr.isCharging) continue

            val dtMs = curr.timestampMillis - prev.timestampMillis
            if (dtMs !in MIN_PAIR_INTERVAL_MS..MAX_PAIR_INTERVAL_MS) continue
            val dtHours = dtMs / 3_600_000.0

            val prevCharge = prev.chargeCounterMicroAh
            val currCharge = curr.chargeCounterMicroAh
            if (prevCharge != null && currCharge != null && prevCharge >= currCharge) {
                totalChargeDeltaUah += (prevCharge - currCharge).toDouble()
                totalChargeHours += dtHours
                val avgV = listOfNotNull(prev.voltageVolts, curr.voltageVolts)
                    .takeIf { it.isNotEmpty() }
                    ?.average()
                if (avgV != null) {
                    weightedVoltageSum += avgV * dtHours
                    weightedVoltageHours += dtHours
                }
            }

            if (prev.levelPct >= curr.levelPct) {
                totalLevelDropPct += (prev.levelPct - curr.levelPct).toDouble()
                totalLevelHours += dtHours
            }
        }

        val dischargingSamples = sorted.filter { !it.isCharging }
        val avgDischargeCurrentMa = if (totalChargeHours > 0.0) {
            (totalChargeDeltaUah / totalChargeHours) / 1000.0
        } else {
            dischargingSamples
                .mapNotNull { it.currentNowMilliAmps?.let(::abs) }
                .takeIf { it.isNotEmpty() }
                ?.average()
        }

        val avgDischargePowerMw = if (avgDischargeCurrentMa != null && weightedVoltageHours > 0.0) {
            val avgV = weightedVoltageSum / weightedVoltageHours
            avgDischargeCurrentMa * avgV
        } else {
            dischargingSamples
                .mapNotNull { it.powerNowMilliWatts?.let(::abs) }
                .takeIf { it.isNotEmpty() }
                ?.average()
        }

        val avgDrainPctPerHour = if (totalLevelHours > 0.0) {
            totalLevelDropPct / totalLevelHours
        } else {
            null
        }

        return BatterySummaryStats(
            totalSamples = sorted.size,
            firstTimestampMillis = sorted.first().timestampMillis,
            lastTimestampMillis = sorted.last().timestampMillis,
            minLevelPct = minLevel,
            maxLevelPct = maxLevel,
            chargingSamples = chargingCount,
            dischargingSamples = dischargingCount,
            avgDischargeCurrentMa = avgDischargeCurrentMa,
            avgDischargePowerMw = avgDischargePowerMw,
            avgDrainPctPerHour = avgDrainPctPerHour
        )
    }
}

object BatteryDisplayFormatter {
    private val nlLocale: Locale = Locale.forLanguageTag("nl-NL")
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")
    private val shortDateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd-MM HH:mm")
    private val fileTimestampFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    fun formatDateTime(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = Instant.ofEpochMilli(epochMillis)
        .atZone(zoneId)
        .format(dateTimeFormatter)

    fun formatShortDateTime(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String = Instant.ofEpochMilli(epochMillis)
        .atZone(zoneId)
        .format(shortDateTimeFormatter)

    fun formatExportFilename(
        extension: String,
        epochMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val stamp = Instant.ofEpochMilli(epochMillis)
            .atZone(zoneId)
            .format(fileTimestampFormatter)
        return "batterij-log-$stamp.$extension"
    }

    fun formatCurrentMa(currentMa: Double?): String {
        if (currentMa == null) return "—"
        return String.format(nlLocale, "%+.0f mA", currentMa)
    }

    fun formatUnsignedCurrentMa(currentMa: Double?): String {
        if (currentMa == null) return "—"
        return String.format(nlLocale, "%.0f mA", abs(currentMa))
    }

    fun formatPowerW(powerMw: Double?): String {
        if (powerMw == null) return "—"
        val watts = abs(powerMw) / 1000.0
        return String.format(nlLocale, "%.2f W", watts)
    }

    fun formatVoltageV(voltageV: Double?): String {
        if (voltageV == null) return "—"
        return String.format(nlLocale, "%.2f V", voltageV)
    }

    fun formatTemperatureC(tempC: Double?): String {
        if (tempC == null) return "—"
        return String.format(nlLocale, "%.1f °C", tempC)
    }

    fun formatChargeMah(chargeMah: Double?): String {
        if (chargeMah == null) return "—"
        return String.format(nlLocale, "%.0f mAh", chargeMah)
    }

    fun formatDrainPerHour(pctPerHour: Double?): String {
        if (pctPerHour == null) return "—"
        return String.format(nlLocale, "%.1f %%/uur", pctPerHour)
    }

    fun formatChargingLabel(sample: BatterySample): String = when {
        sample.status == BatteryChargeStatus.FULL ->
            if (sample.pluggedSource != BatteryPluggedSource.NONE) {
                "Vol (${sample.pluggedSource.displayNameNl})"
            } else {
                "Vol"
            }

        sample.isCharging ->
            if (sample.pluggedSource != BatteryPluggedSource.NONE &&
                sample.pluggedSource != BatteryPluggedSource.UNKNOWN
            ) {
                "Laden (${sample.pluggedSource.displayNameNl})"
            } else {
                "Laden"
            }

        else -> "Ontladen"
    }
}
