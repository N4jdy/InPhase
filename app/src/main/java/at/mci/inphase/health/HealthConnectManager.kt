package at.mci.inphase.health

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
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

        /** Read permissions InPhase needs for recovery data. */
        @JvmField
        val READ_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
        )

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
            emptyList()
        }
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
        val rhrByDay = mutableMapOf<LocalDate, MutableList<Double>>()
        for (r in readAll(RestingHeartRateRecord::class, start, end)) {
            val day = r.time.atZone(zone).toLocalDate()
            val target = result[day] ?: continue
            rhrByDay.getOrPut(day) { mutableListOf() }.add(r.beatsPerMinute.toDouble())
            target.addSource(WearableDay.CATEGORY_RECOVERY, r.metadata.dataOrigin.packageName)
        }
        rhrByDay.forEach { (day, values) -> result[day]?.restingHr = values.average() }

        // HRV: mean of the night, assigned to the wake-up day
        val hrvByDay = mutableMapOf<LocalDate, MutableList<Double>>()
        for (r in readAll(HeartRateVariabilityRmssdRecord::class, start, end)) {
            val day = r.time.plus(NIGHT_SHIFT).atZone(zone).toLocalDate()
            val target = result[day] ?: continue
            hrvByDay.getOrPut(day) { mutableListOf() }.add(r.heartRateVariabilityMillis)
            target.addSource(WearableDay.CATEGORY_RECOVERY, r.metadata.dataOrigin.packageName)
        }
        hrvByDay.forEach { (day, values) -> result[day]?.hrvRmssd = values.average() }

        // Sleep: duration without awake phases, assigned to the wake-up day
        val sleepByDay = mutableMapOf<LocalDate, Long>()
        for (s in readAll(SleepSessionRecord::class, start, end)) {
            val day = s.endTime.atZone(zone).toLocalDate()
            val target = result[day] ?: continue
            val total = Duration.between(s.startTime, s.endTime)
            val awake = s.stages
                .filter { it.stage in AWAKE_STAGES }
                .fold(Duration.ZERO) { acc, st -> acc.plus(Duration.between(st.startTime, st.endTime)) }
            sleepByDay[day] = (sleepByDay[day] ?: 0L) + total.minus(awake).toMinutes()
            target.addSource(WearableDay.CATEGORY_SLEEP, s.metadata.dataOrigin.packageName)
        }
        sleepByDay.forEach { (day, minutes) -> result[day]?.sleepMinutes = minutes.toInt() }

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
