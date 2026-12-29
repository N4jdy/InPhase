package at.mci.inphase.health

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.future.future
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import kotlin.reflect.KClass

/**
 * Access to Health Connect for the rest of the (Java) app.
 *
 * The Health Connect client uses Kotlin coroutines. This class wraps them and returns
 * CompletableFutures, which Java code uses like this:
 *
 *   manager.readDays(30).whenComplete((days, error) -> runOnUiThread(() -> ...));
 */
class HealthConnectManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(appContext) }

    companion object {
        const val STATUS_AVAILABLE = 0
        const val STATUS_NOT_INSTALLED = 1
        const val STATUS_UPDATE_REQUIRED = 2

        private const val TAG = "HealthConnect"

        /** Read permissions InPhase needs for recovery data. */
        @JvmField
        val READ_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
        )

        /**
         * Optional: heart rate during the night. Many watch apps (Garmin, COROS, Suunto, Polar)
         * share heart rate but no resting heart rate; InPhase then estimates it from the night.
         */
        @JvmField
        val HEART_RATE_PERMISSION: String = HealthPermission.getReadPermission(HeartRateRecord::class)

        /** What InPhase asks for: the required values plus heart rate. */
        @JvmField
        val REQUESTED_PERMISSIONS: Set<String> = READ_PERMISSIONS + HEART_RATE_PERMISSION

        /** Polar writes the resting heart rate from the user's profile, not a measurement. */
        private const val POLAR_FLOW = "fi.polar.polarflow"

        /** One heart rate value from one app. */
        data class HrSample(val app: String, val time: Instant, val bpm: Long)

        /**
         * Lowest 10-minute average per app; the app with the lowest value wins. Blocks need two
         * samples, an app needs three blocks. Returns (app, bpm) or null.
         */
        @JvmStatic
        fun lowestBlockAverage(samples: List<HrSample>): Pair<String, Double>? =
            samples
                .groupBy { it.app to it.time.toEpochMilli() / BUCKET.toMillis() }
                .filterValues { it.size >= 2 }
                .entries
                .groupBy({ it.key.first }, { block -> block.value.map { it.bpm }.average() })
                .filterValues { it.size >= 3 }
                .mapValues { (_, means) -> means.minOrNull()!! }
                .minByOrNull { it.value }
                ?.let { it.key to it.value }

        /** Resting heart rate is estimated for this many recent days (one read per night). */
        private const val ESTIMATE_DAYS = 42L
        private val BUCKET: Duration = Duration.ofMinutes(10)

        /** For registerForActivityResult(...) in an activity. */
        @JvmStatic
        fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
            PermissionController.createRequestPermissionResultContract()

        /** Measurements after 6 pm count for the next day: a night belongs to the day you wake up. */
        private val NIGHT_SHIFT: Duration = Duration.ofHours(6)

        private val AWAKE_STAGES = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        )
    }

    /** Whether Health Connect can be used on this device (see STATUS_*). */
    fun getStatus(): Int = try {
        when (HealthConnectClient.getSdkStatus(appContext)) {
            HealthConnectClient.SDK_AVAILABLE -> STATUS_AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> STATUS_UPDATE_REQUIRED
            else -> STATUS_NOT_INSTALLED
        }
    } catch (e: Throwable) {
        STATUS_NOT_INSTALLED
    }

    /** Returns the Health Connect permissions granted so far. */
    fun getGrantedPermissions(): CompletableFuture<Set<String>> = scope.future {
        try {
            client.permissionController.getGrantedPermissions()
        } catch (e: Throwable) {
            emptySet()
        }
    }

    /** Disconnects InPhase from Health Connect: revokes all permissions granted to the app. */
    fun revokeAllPermissions(): CompletableFuture<Unit> = scope.future {
        try {
            client.permissionController.revokeAllPermissions()
        } catch (e: Throwable) {
            // Ignored
        }
    }

    /** Opens the Health Connect settings, where the athlete manages sources and permissions. */
    fun settingsIntent(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

    /**
     * Reads resting heart rate, HRV and sleep of the last [days] days (including today) and
     * summarises them per calendar day. Days without measurements are included with null values.
     * Without READ_HEALTH_DATA_HISTORY, Health Connect returns at most 30 days before the
     * permission was granted.
     */
    fun readDays(days: Int): CompletableFuture<List<WearableDay>> = scope.future {
        try {
            readDaysInternal(days)
        } catch (e: Throwable) {
            Log.w(TAG, "Reading Health Connect failed", e)
            emptyList()
        }
    }

    /** What Health Connect holds per data type, for the troubleshooting screen. */
    class TypeReport(
        /** Number of records in the period. */
        @JvmField val count: Int,
        /** Source app package -> number of records. */
        @JvmField val sources: Map<String, Int>,
        /** Time of the newest record, null if there is none. */
        @JvmField val latest: Instant?,
    )

    class Diagnosis(
        @JvmField val restingHr: TypeReport?,
        @JvmField val hrv: TypeReport?,
        @JvmField val sleep: TypeReport?,
        /** Null if InPhase may not read heart rate. */
        @JvmField val heartRate: TypeReport?,
        /** Message of the read error, null if reading worked. */
        @JvmField val error: String?,
    )

    /** Counts the records of the last [days] days per type and source app. */
    fun diagnose(days: Int): CompletableFuture<Diagnosis> = scope.future {
        try {
            val end = Instant.now()
            val start = end.minus(Duration.ofDays(days.toLong()))
            Diagnosis(
                report(readAll(RestingHeartRateRecord::class, start, end)) { it.time },
                report(readAll(HeartRateVariabilityRmssdRecord::class, start, end)) { it.time },
                report(readAll(SleepSessionRecord::class, start, end)) { it.endTime },
                if (HEART_RATE_PERMISSION in client.permissionController.getGrantedPermissions()) {
                    report(readAll(HeartRateRecord::class, start, end)) { it.endTime }
                } else null,
                null,
            )
        } catch (e: Throwable) {
            Log.w(TAG, "Health Connect diagnosis failed", e)
            Diagnosis(null, null, null, null, e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Lowest 10-minute average of the heart rate in the given windows, a common estimate of
     * the resting heart rate. Needs at least three 10-minute blocks with two or more samples.
     * Returns the source app and the value, or null without enough data.
     */
    private suspend fun estimateRestingHr(windows: List<Pair<Instant, Instant>>): Pair<String, Double>? {
        val samples = mutableListOf<HrSample>()
        for ((from, to) in windows) {
            if (!to.isAfter(from)) continue
            for (record in readAll(HeartRateRecord::class, from, to)) {
                val app = record.metadata.dataOrigin.packageName
                for (sample in record.samples) {
                    if (sample.time.isBefore(from) || sample.time.isAfter(to)) continue
                    samples += HrSample(app, sample.time, sample.beatsPerMinute)
                }
            }
        }
        return lowestBlockAverage(samples)
    }

    private fun countBySource(records: List<Record>): Map<String, Int> =
        records.groupingBy { it.metadata.dataOrigin.packageName }.eachCount()

    private fun <T : Record> report(records: List<T>, time: (T) -> Instant): TypeReport {
        val sources = linkedMapOf<String, Int>()
        records.forEach { r -> sources.merge(r.metadata.dataOrigin.packageName, 1, Int::plus) }
        return TypeReport(records.size, sources, records.maxOfOrNull(time))
    }

    private suspend fun readDaysInternal(days: Int): List<WearableDay> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val firstDay = today.minusDays((days - 1).toLong())
        // Start one evening earlier so the first night is complete
        val start = firstDay.atStartOfDay(zone).toInstant().minus(NIGHT_SHIFT)
        val end = Instant.now()

        val result = linkedMapOf<LocalDate, WearableDay>()
        var d = firstDay
        while (!d.isAfter(today)) {
            result[d] = WearableDay(d.toString())
            d = d.plusDays(1)
        }

        // Resting heart rate: mean per day
        val rhrRecords = readAll(RestingHeartRateRecord::class, start, end)
        val hrvRecords = readAll(HeartRateVariabilityRmssdRecord::class, start, end)
        val sleepRecords = readAll(SleepSessionRecord::class, start, end)
        Log.i(TAG, "Records $start..$end: rhr=${countBySource(rhrRecords)} " +
            "hrv=${countBySource(hrvRecords)} sleep=${countBySource(sleepRecords)}")

        // Resting heart rate: mean per day. Measured values win over Polar's profile value.
        val rhrByDay = mutableMapOf<LocalDate, MutableMap<String, MutableList<Double>>>()
        for (r in rhrRecords) {
            val day = r.time.atZone(zone).toLocalDate()
            if (result[day] == null) continue
            rhrByDay.getOrPut(day) { mutableMapOf() }
                .getOrPut(r.metadata.dataOrigin.packageName) { mutableListOf() }
                .add(r.beatsPerMinute.toDouble())
        }
        val profileRhr = mutableMapOf<LocalDate, Pair<String, Double>>()
        rhrByDay.forEach { (day, byApp) ->
            val measured = byApp.filterKeys { it != POLAR_FLOW }
            if (measured.isEmpty()) {
                byApp[POLAR_FLOW]?.let { profileRhr[day] = POLAR_FLOW to it.average() }
                return@forEach
            }
            result[day]?.let { target ->
                target.restingHr = measured.values.flatten().average()
                measured.keys.forEach { target.addSource(WearableDay.CATEGORY_RECOVERY, it) }
            }
        }

        // HRV: mean of the night, assigned to the wake-up day
        val hrvByDay = mutableMapOf<LocalDate, MutableList<Double>>()
        for (r in hrvRecords) {
            val day = r.time.plus(NIGHT_SHIFT).atZone(zone).toLocalDate()
            val target = result[day] ?: continue
            hrvByDay.getOrPut(day) { mutableListOf() }.add(r.heartRateVariabilityMillis)
            target.addSource(WearableDay.CATEGORY_RECOVERY, r.metadata.dataOrigin.packageName)
        }
        hrvByDay.forEach { (day, values) -> result[day]?.hrvRmssd = values.average() }

        // Sleep: duration without awake phases, assigned to the wake-up day. Several apps often
        // record the same night (e.g. the watch app and Samsung Health), so the minutes are
        // summed per app (night + naps) and the app with the most sleep is used, not the sum.
        val sleepByDayAndApp = mutableMapOf<LocalDate, MutableMap<String, Long>>()
        for (s in sleepRecords) {
            val day = s.endTime.atZone(zone).toLocalDate()
            if (result[day] == null) continue
            val total = Duration.between(s.startTime, s.endTime)
            val awake = s.stages
                .filter { it.stage in AWAKE_STAGES }
                .fold(Duration.ZERO) { acc, st -> acc.plus(Duration.between(st.startTime, st.endTime)) }
            val minutes = total.minus(awake).toMinutes().coerceAtLeast(0)
            sleepByDayAndApp.getOrPut(day) { mutableMapOf() }
                .merge(s.metadata.dataOrigin.packageName, minutes, Long::plus)
        }
        val nightWindows = mutableMapOf<LocalDate, List<Pair<Instant, Instant>>>()
        sleepByDayAndApp.forEach { (day, byApp) ->
            val best = byApp.maxByOrNull { it.value } ?: return@forEach
            result[day]?.let {
                it.sleepMinutes = best.value.toInt()
                it.addSource(WearableDay.CATEGORY_SLEEP, best.key)
            }
            nightWindows[day] = sleepRecords
                .filter { it.metadata.dataOrigin.packageName == best.key && it.endTime.atZone(zone).toLocalDate() == day }
                .map { it.startTime to it.endTime }
        }

        // No measured resting heart rate: estimate it from the heart rate during the night
        val canReadHeartRate = HEART_RATE_PERMISSION in client.permissionController.getGrantedPermissions()
        val estimateFrom = today.minusDays(ESTIMATE_DAYS - 1)
        for ((day, target) in result) {
            if (target.restingHr != null) continue
            if (canReadHeartRate && !day.isBefore(estimateFrom)) {
                // Sleep times if known, otherwise midnight to 6 am
                val windows = nightWindows[day]?.takeIf { it.isNotEmpty() }
                    ?: listOf(day.atStartOfDay(zone).toInstant() to day.atStartOfDay(zone).plusHours(6).toInstant())
                val estimate = estimateRestingHr(windows)
                if (estimate != null) {
                    target.restingHr = estimate.second
                    target.addSource(WearableDay.CATEGORY_RECOVERY, estimate.first)
                    continue
                }
            }
            profileRhr[day]?.let { (app, value) ->
                target.restingHr = value
                target.addSource(WearableDay.CATEGORY_RECOVERY, app)
            }
        }

        // Counts and sources only (no values), to see in logcat what Health Connect delivers
        Log.i(TAG, "Days with values: rhr=${result.values.count { it.restingHr != null }} " +
            "hrv=${result.values.count { it.hrvRmssd != null }} " +
            "sleep=${result.values.count { it.sleepMinutes != null }} of $days")
        val now = System.currentTimeMillis()
        return result.values.onEach { it.syncedAt = now }.toList()
    }

    /** Reads all records of one type in the time range, across all pages. */
    private suspend fun <T : Record> readAll(type: KClass<T>, start: Instant, end: Instant): List<T> {
        val out = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = type,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    pageToken = pageToken,
                )
            )
            out += response.records
            pageToken = response.pageToken
        } while (pageToken != null)
        return out
    }
}
