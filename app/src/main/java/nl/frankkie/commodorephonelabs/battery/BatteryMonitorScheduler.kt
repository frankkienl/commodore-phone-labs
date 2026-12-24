package nl.frankkie.commodorephonelabs.battery

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context

object BatteryMonitorScheduler {
    const val PERIODIC_JOB_ID = 4101
    const val CHARGING_TRIGGER_JOB_ID = 4102

    private const val CHARGING_TRIGGER_MIN_LATENCY_MS = 60_000L

    fun enable(
        context: Context,
        interval: MonitorInterval
    ): Boolean {
        val appContext = context.applicationContext
        val prefs = BatteryMonitorPreferences(appContext)
        prefs.isEnabled = true
        prefs.interval = interval

        val scheduled = schedulePeriodicJob(appContext, interval)
        val snapshot = BatterySampler.captureSnapshot(
            appContext,
            source = BatterySampleSource.MONITOR_START
        )
        armChargingTriggerIfNotCharging(appContext, isCurrentlyCharging = snapshot.isCharging)
        return scheduled
    }

    fun disable(context: Context) {
        val appContext = context.applicationContext
        BatteryMonitorPreferences(appContext).isEnabled = false
        val scheduler = appContext.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(PERIODIC_JOB_ID)
        scheduler.cancel(CHARGING_TRIGGER_JOB_ID)
    }

    fun updateInterval(context: Context, interval: MonitorInterval): Boolean {
        val appContext = context.applicationContext
        val prefs = BatteryMonitorPreferences(appContext)
        prefs.interval = interval
        return if (prefs.isEnabled) {
            schedulePeriodicJob(appContext, interval)
        } else {
            false
        }
    }

    fun rescheduleIfEnabled(context: Context) {
        val appContext = context.applicationContext
        val prefs = BatteryMonitorPreferences(appContext)
        if (!prefs.isEnabled) return

        schedulePeriodicJob(appContext, prefs.interval)
        val snapshot = BatterySampler.captureSnapshot(appContext)
        armChargingTriggerIfNotCharging(appContext, isCurrentlyCharging = snapshot.isCharging)
    }

    fun armChargingTriggerIfNotCharging(
        context: Context,
        isCurrentlyCharging: Boolean
    ) {
        val appContext = context.applicationContext
        val scheduler = appContext.getSystemService(JobScheduler::class.java) ?: return
        if (!BatteryMonitorPreferences(appContext).isEnabled || isCurrentlyCharging) {
            scheduler.cancel(CHARGING_TRIGGER_JOB_ID)
            return
        }

        if (scheduler.getPendingJob(CHARGING_TRIGGER_JOB_ID) != null) {
            return
        }

        val component = ComponentName(appContext, BatteryMonitorJobService::class.java)
        val job = JobInfo.Builder(CHARGING_TRIGGER_JOB_ID, component)
            .setRequiresCharging(true)
            .setMinimumLatency(CHARGING_TRIGGER_MIN_LATENCY_MS)
            .setPersisted(true)
            .build()

        scheduler.schedule(job)
    }

    fun isPeriodicJobScheduled(context: Context): Boolean {
        val scheduler = context.applicationContext.getSystemService(JobScheduler::class.java)
            ?: return false
        return scheduler.getPendingJob(PERIODIC_JOB_ID) != null
    }

    private fun schedulePeriodicJob(
        context: Context,
        interval: MonitorInterval
    ): Boolean {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
        val component = ComponentName(context, BatteryMonitorJobService::class.java)

        val minPeriod = JobInfo.getMinPeriodMillis()
        val minFlex = JobInfo.getMinFlexMillis()
        val periodMs = interval.intervalMillis.coerceAtLeast(minPeriod)
        val flexMs = interval.flexMillis.coerceAtLeast(minFlex).coerceAtMost(periodMs)

        val job = JobInfo.Builder(PERIODIC_JOB_ID, component)
            .setPeriodic(periodMs, flexMs)
            .setPersisted(true)
            .build()

        return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
    }
}
