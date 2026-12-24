package nl.frankkie.commodorephonelabs.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.roundToInt

object BatterySampler {

    fun captureSnapshot(
        context: Context,
        source: BatterySampleSource = BatterySampleSource.PERIODIC,
        batteryChangedIntent: Intent? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): BatterySample {
        val appContext = context.applicationContext
        val stickyIntent = batteryChangedIntent
            ?: appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val batteryManager = appContext.getSystemService(BatteryManager::class.java)

        val levelPct = resolveLevelPct(stickyIntent, batteryManager)
        val status = resolveStatus(stickyIntent, batteryManager)
        val plugged = resolvePlugged(stickyIntent)
        val isCharging = status == BatteryChargeStatus.CHARGING ||
                plugged != BatteryPluggedSource.NONE ||
                (batteryManager?.isCharging == true)

        val currentNowUa = batteryManager
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?.takeIf { it != Int.MIN_VALUE }

        val currentAvgUa = batteryManager
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
            ?.takeIf { it != Int.MIN_VALUE }

        val chargeCounterUah = batteryManager
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            ?.takeIf { it != Int.MIN_VALUE && it > 0 }

        val voltageMv = stickyIntent
            ?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
            ?.takeIf { it > 0 }

        val tempTenthsC = stickyIntent
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }

        return BatterySample(
            timestampMillis = timestampMillis,
            levelPct = levelPct,
            isCharging = isCharging,
            status = status,
            pluggedSource = plugged,
            currentNowMicroAmps = currentNowUa,
            currentAvgMicroAmps = currentAvgUa,
            chargeCounterMicroAh = chargeCounterUah,
            voltageMilliVolts = voltageMv,
            temperatureTenthsC = tempTenthsC,
            sampleSource = source
        )
    }

    fun captureAndStore(
        context: Context,
        source: BatterySampleSource
    ): BatterySample {
        val sample = captureSnapshot(context, source = source)
        val rowId = BatterySampleDatabase.getInstance(context).insertSample(sample)
        return sample.copy(id = rowId)
    }

    private fun resolveLevelPct(intent: Intent?, batteryManager: BatteryManager?): Int {
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                return ((level * 100.0) / scale).roundToInt().coerceIn(0, 100)
            }
        }
        val capacity = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (capacity != null && capacity in 0..100) capacity else 0
    }

    private fun resolveStatus(
        intent: Intent?,
        batteryManager: BatteryManager?
    ): BatteryChargeStatus {
        val rawStatus = intent?.getIntExtra(
            BatteryManager.EXTRA_STATUS,
            BatteryManager.BATTERY_STATUS_UNKNOWN
        ) ?: batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        ?: BatteryManager.BATTERY_STATUS_UNKNOWN

        return when (rawStatus) {
            BatteryManager.BATTERY_STATUS_CHARGING -> BatteryChargeStatus.CHARGING
            BatteryManager.BATTERY_STATUS_DISCHARGING -> BatteryChargeStatus.DISCHARGING
            BatteryManager.BATTERY_STATUS_FULL -> BatteryChargeStatus.FULL
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> BatteryChargeStatus.NOT_CHARGING
            else -> BatteryChargeStatus.UNKNOWN
        }
    }

    private fun resolvePlugged(intent: Intent?): BatteryPluggedSource {
        val rawPlugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return when {
            rawPlugged == 0 -> BatteryPluggedSource.NONE
            (rawPlugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> BatteryPluggedSource.AC
            (rawPlugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> BatteryPluggedSource.USB
            (rawPlugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> BatteryPluggedSource.WIRELESS
            (rawPlugged and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> BatteryPluggedSource.DOCK
            else -> BatteryPluggedSource.UNKNOWN
        }
    }
}
