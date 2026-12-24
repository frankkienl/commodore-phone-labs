package nl.frankkie.commodorephonelabs

import nl.frankkie.commodorephonelabs.battery.BatteryChargeStatus
import nl.frankkie.commodorephonelabs.battery.BatteryDisplayFormatter
import nl.frankkie.commodorephonelabs.battery.BatteryExportFormatter
import nl.frankkie.commodorephonelabs.battery.BatteryPluggedSource
import nl.frankkie.commodorephonelabs.battery.BatterySample
import nl.frankkie.commodorephonelabs.battery.BatterySampleSource
import nl.frankkie.commodorephonelabs.battery.BatteryStatsCalculator
import nl.frankkie.commodorephonelabs.battery.MonitorInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class BatteryMonitorTest {

    @Test
    fun sampleComputesDerivedElectricalMetrics() {
        val sample = BatterySample(
            timestampMillis = 1_700_000_000_000L,
            levelPct = 74,
            isCharging = false,
            status = BatteryChargeStatus.DISCHARGING,
            pluggedSource = BatteryPluggedSource.NONE,
            currentNowMicroAmps = -250_000,
            currentAvgMicroAmps = -200_000,
            chargeCounterMicroAh = 3_200_000,
            voltageMilliVolts = 4_000,
            temperatureTenthsC = 315,
            sampleSource = BatterySampleSource.PERIODIC
        )

        assertEquals(-250.0, sample.currentNowMilliAmps!!, 0.001)
        assertEquals(-200.0, sample.currentAvgMilliAmps!!, 0.001)
        assertEquals(3200.0, sample.chargeCounterMilliAh!!, 0.001)
        assertEquals(4.0, sample.voltageVolts!!, 0.001)
        assertEquals(31.5, sample.temperatureCelsius!!, 0.001)
        assertEquals(-1000.0, sample.powerNowMilliWatts!!, 0.01)
        assertEquals(-800.0, sample.powerAvgMilliWatts!!, 0.01)

        val missingSensors = sample.copy(
            currentNowMicroAmps = null,
            voltageMilliVolts = null
        )
        assertNull(missingSensors.powerNowMilliWatts)
        assertNull(missingSensors.voltageVolts)
    }

    @Test
    fun statsCalculatorComputesAverageDischargeFromChargeCounterAndSkipsCharging() {
        val baseTime = 1_766_500_000_000L
        val samples = listOf(
            // Unsorted intentionally to verify chronological sorting
            BatterySample(
                timestampMillis = baseTime + 3_600_000L, // +1 hour, -200 mAh, -4%
                levelPct = 76,
                isCharging = false,
                status = BatteryChargeStatus.DISCHARGING,
                pluggedSource = BatteryPluggedSource.NONE,
                currentNowMicroAmps = -210_000,
                chargeCounterMicroAh = 3_800_000,
                voltageMilliVolts = 4_000
            ),
            BatterySample(
                timestampMillis = baseTime,
                levelPct = 80,
                isCharging = false,
                status = BatteryChargeStatus.DISCHARGING,
                pluggedSource = BatteryPluggedSource.NONE,
                currentNowMicroAmps = -190_000,
                chargeCounterMicroAh = 4_000_000,
                voltageMilliVolts = 4_000
            ),
            BatterySample(
                timestampMillis = baseTime + 4_500_000L, // Charging sample should not skew discharge
                levelPct = 85,
                isCharging = true,
                status = BatteryChargeStatus.CHARGING,
                pluggedSource = BatteryPluggedSource.USB,
                currentNowMicroAmps = 1_200_000,
                chargeCounterMicroAh = 4_250_000,
                voltageMilliVolts = 4_200
            )
        )

        val stats = BatteryStatsCalculator.calculate(samples)
        assertEquals(3, stats.totalSamples)
        assertEquals(baseTime, stats.firstTimestampMillis)
        assertEquals(baseTime + 4_500_000L, stats.lastTimestampMillis)
        assertEquals(76, stats.minLevelPct)
        assertEquals(85, stats.maxLevelPct)
        assertEquals(1, stats.chargingSamples)
        assertEquals(2, stats.dischargingSamples)
        assertEquals(200.0, stats.avgDischargeCurrentMa!!, 0.01)
        assertEquals(800.0, stats.avgDischargePowerMw!!, 0.1)
        assertEquals(4.0, stats.avgDrainPctPerHour!!, 0.01)
    }

    @Test
    fun statsCalculatorFallsBackToInstantCurrentWhenChargeCounterMissing() {
        val samples = listOf(
            BatterySample(
                timestampMillis = 1_000_000L,
                levelPct = 60,
                isCharging = false,
                status = BatteryChargeStatus.DISCHARGING,
                pluggedSource = BatteryPluggedSource.NONE,
                currentNowMicroAmps = -300_000,
                chargeCounterMicroAh = null,
                voltageMilliVolts = 3_800
            )
        )

        val stats = BatteryStatsCalculator.calculate(samples)
        assertEquals(300.0, stats.avgDischargeCurrentMa!!, 0.01)
        assertEquals(1140.0, stats.avgDischargePowerMw!!, 0.1)
        assertNull(stats.avgDrainPctPerHour)
    }

    @Test
    fun csvExportProducesValidHeaderAndUsFormattedRows() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val ts = ZonedDateTime.of(2026, 12, 24, 21, 55, 0, 0, zone)
            .toInstant()
            .toEpochMilli()

        val samples = listOf(
            BatterySample(
                timestampMillis = ts,
                levelPct = 65,
                isCharging = false,
                status = BatteryChargeStatus.DISCHARGING,
                pluggedSource = BatteryPluggedSource.NONE,
                currentNowMicroAmps = -245_500,
                currentAvgMicroAmps = -230_000,
                chargeCounterMicroAh = 2_900_000,
                voltageMilliVolts = 3_920,
                temperatureTenthsC = 312,
                sampleSource = BatterySampleSource.PERIODIC
            ),
            BatterySample(
                timestampMillis = ts + 900_000L,
                levelPct = 67,
                isCharging = true,
                status = BatteryChargeStatus.CHARGING,
                pluggedSource = BatteryPluggedSource.AC,
                currentNowMicroAmps = null,
                currentAvgMicroAmps = null,
                chargeCounterMicroAh = null,
                voltageMilliVolts = null,
                temperatureTenthsC = null,
                sampleSource = BatterySampleSource.CHARGING_EVENT
            )
        )

        val csv = BatteryExportFormatter.toCsvString(samples, zone)
        val lines = csv.trimEnd().lines()
        assertEquals(3, lines.size)
        assertEquals(BatteryExportFormatter.CSV_HEADER, lines[0])
        assertEquals(
            "2026-12-24T21:55:00+01:00,$ts,65,false,DISCHARGING,NONE," +
                    "-245500,-245.500,-230000,-230.000,-962.36,2900000,3920,31.2,PERIODIC",
            lines[1]
        )
        assertEquals(
            "2026-12-24T22:10:00+01:00,${ts + 900_000L},67,true,CHARGING,AC," +
                    ",,,,,,,,CHARGING_EVENT",
            lines[2]
        )
    }

    @Test
    fun jsonExportIncludesMetadataAndHandlesNullSensorFields() {
        val zone = ZoneId.of("UTC")
        val ts = ZonedDateTime.of(2026, 12, 24, 20, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()

        val sample = BatterySample(
            timestampMillis = ts,
            levelPct = 100,
            isCharging = true,
            status = BatteryChargeStatus.FULL,
            pluggedSource = BatteryPluggedSource.USB,
            currentNowMicroAmps = null,
            voltageMilliVolts = 4_350,
            temperatureTenthsC = 285,
            sampleSource = BatterySampleSource.MANUAL
        )

        val json = BatteryExportFormatter.toJsonString(
            samples = listOf(sample),
            exportedAtMillis = ts,
            zoneId = zone
        )

        assertTrue(json.contains("\"exportedAtIso\": \"2026-12-24T20:00:00Z\""))
        assertTrue(json.contains("\"levelPct\":100"))
        assertTrue(json.contains("\"isCharging\":true"))
        assertTrue(json.contains("\"currentNowMicroAmps\":null"))
        assertTrue(json.contains("\"voltageMilliVolts\":4350"))
        assertTrue(json.contains("\"temperatureCelsius\":28.5"))
        assertTrue(json.contains("\"source\":\"MANUAL\""))
    }

    @Test
    fun monitorIntervalsRespectAndroidMinimumsAndDisplayLabels() {
        for (interval in MonitorInterval.entries) {
            assertTrue(interval.intervalMillis >= 15 * 60_000L)
            assertTrue(interval.flexMillis >= 5 * 60_000L)
            assertTrue(interval.flexMillis <= interval.intervalMillis)
            assertEquals(interval, MonitorInterval.fromMinutes(interval.minutes))
        }
        assertEquals(MonitorInterval.MIN_15, MonitorInterval.fromMinutes(999))

        val zone = ZoneId.of("Europe/Amsterdam")
        val ts = ZonedDateTime.of(2026, 12, 24, 21, 55, 10, 0, zone).toInstant().toEpochMilli()
        assertEquals(
            "battery-log-20261224-215510.csv",
            BatteryDisplayFormatter.formatExportFilename("csv", ts, zone)
        )
        assertEquals(
            "batterij-log-20261224-215510.csv",
            BatteryDisplayFormatter.formatExportFilename("csv", ts, zone, prefix = "batterij-log")
        )
    }
}
