package nl.frankkie.commodorephonelabs.battery

import android.content.Context
import androidx.core.content.edit

class BatteryMonitorPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    var isEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_ENABLED, value) }
        }

    var interval: MonitorInterval
        get() = MonitorInterval.fromMinutes(
            prefs.getInt(KEY_INTERVAL_MINUTES, MonitorInterval.MIN_15.minutes)
        )
        set(value) {
            prefs.edit { putInt(KEY_INTERVAL_MINUTES, value.minutes) }
        }

    companion object {
        private const val PREFS_NAME = "battery_monitor_prefs"
        private const val KEY_ENABLED = "monitoring_enabled"
        private const val KEY_INTERVAL_MINUTES = "monitoring_interval_minutes"
    }
}
