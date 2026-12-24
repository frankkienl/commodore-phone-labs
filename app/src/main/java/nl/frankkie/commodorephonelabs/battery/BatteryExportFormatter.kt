package nl.frankkie.commodorephonelabs.battery

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class BatteryExportFormat(
    val extension: String,
    val mimeType: String,
    val label: String
) {
    CSV("csv", "text/csv", "CSV"),
    JSON("json", "application/json", "JSON")
}

object BatteryExportFormatter {
    const val CSV_HEADER =
        "timestamp_iso,timestamp_ms,level_pct,is_charging,status,plugged," +
                "current_now_ua,current_now_ma,current_avg_ua,current_avg_ma," +
                "power_now_mw,charge_counter_uah,voltage_mv,temperature_c,source"

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun writeCsv(
        samples: Sequence<BatterySample>,
        out: Appendable,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        out.append(CSV_HEADER).append('\n')
        var count = 0
        for (sample in samples) {
            appendCsvRow(sample, out, zoneId)
            count++
        }
        return count
    }

    fun toCsvString(
        samples: List<BatterySample>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val sb = StringBuilder(CSV_HEADER.length + samples.size * 96)
        writeCsv(samples.asSequence(), sb, zoneId)
        return sb.toString()
    }

    fun writeJson(
        samples: Sequence<BatterySample>,
        out: Appendable,
        exportedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        val exportedIso = formatIso(exportedAtMillis, zoneId)
        out.append("{\n")
        out.append("  \"exportedAtIso\": \"").append(escapeJson(exportedIso)).append("\",\n")
        out.append("  \"exportedAtMillis\": ").append(exportedAtMillis.toString()).append(",\n")
        out.append("  \"samples\": [\n")

        var count = 0
        for (sample in samples) {
            if (count > 0) out.append(",\n")
            appendJsonSample(sample, out, zoneId)
            count++
        }

        if (count > 0) out.append('\n')
        out.append("  ]\n")
        out.append("}\n")
        return count
    }

    fun toJsonString(
        samples: List<BatterySample>,
        exportedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val sb = StringBuilder(128 + samples.size * 220)
        writeJson(samples.asSequence(), sb, exportedAtMillis, zoneId)
        return sb.toString()
    }

    private fun appendCsvRow(
        sample: BatterySample,
        out: Appendable,
        zoneId: ZoneId
    ) {
        out.append(formatIso(sample.timestampMillis, zoneId)).append(',')
        out.append(sample.timestampMillis.toString()).append(',')
        out.append(sample.levelPct.toString()).append(',')
        out.append(sample.isCharging.toString()).append(',')
        out.append(sample.status.wireName).append(',')
        out.append(sample.pluggedSource.wireName).append(',')
        out.append(sample.currentNowMicroAmps?.toString().orEmpty()).append(',')
        out.append(formatDecimal(sample.currentNowMilliAmps, 3)).append(',')
        out.append(sample.currentAvgMicroAmps?.toString().orEmpty()).append(',')
        out.append(formatDecimal(sample.currentAvgMilliAmps, 3)).append(',')
        out.append(formatDecimal(sample.powerNowMilliWatts, 2)).append(',')
        out.append(sample.chargeCounterMicroAh?.toString().orEmpty()).append(',')
        out.append(sample.voltageMilliVolts?.toString().orEmpty()).append(',')
        out.append(formatDecimal(sample.temperatureCelsius, 1)).append(',')
        out.append(sample.sampleSource.wireName).append('\n')
    }

    private fun appendJsonSample(
        sample: BatterySample,
        out: Appendable,
        zoneId: ZoneId
    ) {
        out.append("    {")
        out.append("\"timestampIso\":\"")
            .append(escapeJson(formatIso(sample.timestampMillis, zoneId))).append('"')
        out.append(",\"timestampMillis\":").append(sample.timestampMillis.toString())
        out.append(",\"levelPct\":").append(sample.levelPct.toString())
        out.append(",\"isCharging\":").append(sample.isCharging.toString())
        out.append(",\"status\":\"").append(sample.status.wireName).append('"')
        out.append(",\"plugged\":\"").append(sample.pluggedSource.wireName).append('"')
        out.append(",\"currentNowMicroAmps\":")
            .append(sample.currentNowMicroAmps?.toString() ?: "null")
        out.append(",\"currentNowMilliAmps\":")
            .append(formatJsonNumber(sample.currentNowMilliAmps, 3))
        out.append(",\"currentAvgMicroAmps\":")
            .append(sample.currentAvgMicroAmps?.toString() ?: "null")
        out.append(",\"currentAvgMilliAmps\":")
            .append(formatJsonNumber(sample.currentAvgMilliAmps, 3))
        out.append(",\"powerNowMilliWatts\":")
            .append(formatJsonNumber(sample.powerNowMilliWatts, 2))
        out.append(",\"chargeCounterMicroAh\":")
            .append(sample.chargeCounterMicroAh?.toString() ?: "null")
        out.append(",\"voltageMilliVolts\":").append(sample.voltageMilliVolts?.toString() ?: "null")
        out.append(",\"temperatureCelsius\":")
            .append(formatJsonNumber(sample.temperatureCelsius, 1))
        out.append(",\"source\":\"").append(sample.sampleSource.wireName).append('"')
        out.append('}')
    }

    private fun formatIso(epochMillis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(isoFormatter)

    private fun formatDecimal(value: Double?, decimals: Int): String {
        if (value == null || !value.isFinite()) return ""
        return String.format(Locale.US, "%.${decimals}f", value)
    }

    private fun formatJsonNumber(value: Double?, decimals: Int): String {
        if (value == null || !value.isFinite()) return "null"
        return String.format(Locale.US, "%.${decimals}f", value)
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
