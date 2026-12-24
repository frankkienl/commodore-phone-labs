package nl.frankkie.commodorephonelabs.battery

import android.app.job.JobParameters
import android.app.job.JobService
import java.util.concurrent.Executors

class BatteryMonitorJobService : JobService() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = BatteryMonitorPreferences(applicationContext)
        if (!prefs.isEnabled) {
            BatteryMonitorScheduler.disable(applicationContext)
            return false
        }

        val source = when (params.jobId) {
            BatteryMonitorScheduler.CHARGING_TRIGGER_JOB_ID -> BatterySampleSource.CHARGING_EVENT
            else -> BatterySampleSource.PERIODIC
        }

        executor.execute {
            try {
                val sample = BatterySampler.captureAndStore(applicationContext, source)
                if (params.jobId == BatteryMonitorScheduler.PERIODIC_JOB_ID) {
                    BatteryMonitorScheduler.armChargingTriggerIfNotCharging(
                        context = applicationContext,
                        isCurrentlyCharging = sample.isCharging
                    )
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Sampling completes in a few milliseconds; no aggressive retry needed to save power.
        return false
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
