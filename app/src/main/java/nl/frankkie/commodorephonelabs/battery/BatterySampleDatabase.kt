package nl.frankkie.commodorephonelabs.battery

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class BatterySampleDatabase private constructor(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SAMPLES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_TIMESTAMP_MS INTEGER NOT NULL,
                $COL_LEVEL_PCT INTEGER NOT NULL,
                $COL_IS_CHARGING INTEGER NOT NULL,
                $COL_STATUS TEXT NOT NULL,
                $COL_PLUGGED TEXT NOT NULL,
                $COL_CURRENT_NOW_UA INTEGER,
                $COL_CURRENT_AVG_UA INTEGER,
                $COL_CHARGE_COUNTER_UAH INTEGER,
                $COL_VOLTAGE_MV INTEGER,
                $COL_TEMP_TENTHS_C INTEGER,
                $COL_SOURCE TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX idx_battery_samples_ts ON $TABLE_SAMPLES($COL_TIMESTAMP_MS)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Initial schema version 1.
    }

    fun insertSample(sample: BatterySample): Long {
        val values = ContentValues().apply {
            put(COL_TIMESTAMP_MS, sample.timestampMillis)
            put(COL_LEVEL_PCT, sample.levelPct)
            put(COL_IS_CHARGING, if (sample.isCharging) 1 else 0)
            put(COL_STATUS, sample.status.wireName)
            put(COL_PLUGGED, sample.pluggedSource.wireName)
            putNullableInt(COL_CURRENT_NOW_UA, sample.currentNowMicroAmps)
            putNullableInt(COL_CURRENT_AVG_UA, sample.currentAvgMicroAmps)
            putNullableInt(COL_CHARGE_COUNTER_UAH, sample.chargeCounterMicroAh)
            putNullableInt(COL_VOLTAGE_MV, sample.voltageMilliVolts)
            putNullableInt(COL_TEMP_TENTHS_C, sample.temperatureTenthsC)
            put(COL_SOURCE, sample.sampleSource.wireName)
        }
        return writableDatabase.insert(TABLE_SAMPLES, null, values)
    }

    fun getRecentSamples(limit: Int = 50): List<BatterySample> {
        val result = mutableListOf<BatterySample>()
        readableDatabase.query(
            TABLE_SAMPLES,
            ALL_COLUMNS,
            null,
            null,
            null,
            null,
            "$COL_TIMESTAMP_MS DESC, $COL_ID DESC",
            limit.coerceAtLeast(1).toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toBatterySample())
            }
        }
        return result
    }

    fun getAllSamplesChronological(): List<BatterySample> {
        val result = mutableListOf<BatterySample>()
        useSamplesChronological { sequence ->
            sequence.forEach { result.add(it) }
        }
        return result
    }

    fun <T> useSamplesChronological(block: (Sequence<BatterySample>) -> T): T {
        return readableDatabase.query(
            TABLE_SAMPLES,
            ALL_COLUMNS,
            null,
            null,
            null,
            null,
            "$COL_TIMESTAMP_MS ASC, $COL_ID ASC"
        ).use { cursor ->
            val seq = sequence {
                while (cursor.moveToNext()) {
                    yield(cursor.toBatterySample())
                }
            }
            block(seq)
        }
    }

    fun getSampleCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_SAMPLES", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun clearAll(): Int {
        return writableDatabase.delete(TABLE_SAMPLES, null, null)
    }

    private fun ContentValues.putNullableInt(key: String, value: Int?) {
        if (value == null) putNull(key) else put(key, value)
    }

    private fun Cursor.toBatterySample(): BatterySample {
        return BatterySample(
            id = getLong(0),
            timestampMillis = getLong(1),
            levelPct = getInt(2),
            isCharging = getInt(3) != 0,
            status = BatteryChargeStatus.fromWireName(getString(4)),
            pluggedSource = BatteryPluggedSource.fromWireName(getString(5)),
            currentNowMicroAmps = if (isNull(6)) null else getInt(6),
            currentAvgMicroAmps = if (isNull(7)) null else getInt(7),
            chargeCounterMicroAh = if (isNull(8)) null else getInt(8),
            voltageMilliVolts = if (isNull(9)) null else getInt(9),
            temperatureTenthsC = if (isNull(10)) null else getInt(10),
            sampleSource = BatterySampleSource.fromWireName(getString(11))
        )
    }

    companion object {
        private const val DATABASE_NAME = "battery_monitor.db"
        private const val DATABASE_VERSION = 1

        private const val TABLE_SAMPLES = "battery_samples"
        private const val COL_ID = "id"
        private const val COL_TIMESTAMP_MS = "timestamp_ms"
        private const val COL_LEVEL_PCT = "level_pct"
        private const val COL_IS_CHARGING = "is_charging"
        private const val COL_STATUS = "status"
        private const val COL_PLUGGED = "plugged"
        private const val COL_CURRENT_NOW_UA = "current_now_ua"
        private const val COL_CURRENT_AVG_UA = "current_avg_ua"
        private const val COL_CHARGE_COUNTER_UAH = "charge_counter_uah"
        private const val COL_VOLTAGE_MV = "voltage_mv"
        private const val COL_TEMP_TENTHS_C = "temp_tenths_c"
        private const val COL_SOURCE = "source"

        private val ALL_COLUMNS = arrayOf(
            COL_ID,
            COL_TIMESTAMP_MS,
            COL_LEVEL_PCT,
            COL_IS_CHARGING,
            COL_STATUS,
            COL_PLUGGED,
            COL_CURRENT_NOW_UA,
            COL_CURRENT_AVG_UA,
            COL_CHARGE_COUNTER_UAH,
            COL_VOLTAGE_MV,
            COL_TEMP_TENTHS_C,
            COL_SOURCE
        )

        @Volatile
        private var instance: BatterySampleDatabase? = null

        fun getInstance(context: Context): BatterySampleDatabase {
            return instance ?: synchronized(this) {
                instance ?: BatterySampleDatabase(context.applicationContext).also { instance = it }
            }
        }
    }
}
