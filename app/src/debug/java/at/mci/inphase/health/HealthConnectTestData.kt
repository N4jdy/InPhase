package at.mci.inphase.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.future.future
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Debug builds only: writes realistic test values into Health Connect,
 * because the emulator has no watch.
 *
 * - Resting heart rate around 54 bpm, HRV around 65 ms, sleep around 7.5 h, with slight noise
 * - The last 3 days show poor recovery (HRV down, resting heart rate up, less sleep),
 *   so baseline and warnings have something to detect.
 *
 * Writing again creates no duplicates: every record has a fixed clientRecordId
 * and is overwritten the second time.
 */
object HealthConnectTestData {

    @JvmField
    val WRITE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(RestingHeartRateRecord::class),
        HealthPermission.getWritePermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getWritePermission(SleepSessionRecord::class),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val testDevice = Device(type = Device.TYPE_WATCH, manufacturer = "InPhase", model = "Testdaten")

    /** Writes [days] days of test data up to and including today. Returns the number of records. */
    @JvmStatic
    fun seed(context: Context, days: Int): CompletableFuture<Int> = scope.future {
        val client = HealthConnectClient.getOrCreate(context.applicationContext)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val random = Random(42) // fixed seed: same values every time
        val records = mutableListOf<Record>()

        for (i in days - 1 downTo 0) {
            val day = today.minusDays(i.toLong())
            val badPhase = i < 3

            // Sleep: falling asleep around 11 pm the evening before
            val sleepStart = day.minusDays(1).atTime(22, 45)
                .plusMinutes(random.nextLong(0, 60))
                .atZone(zone)
            val sleepMinutes = (if (badPhase) 360 else 450) + random.nextInt(-40, 41)
            val sleepEnd = sleepStart.plusMinutes(sleepMinutes.toLong())
            records += SleepSessionRecord(
                startTime = sleepStart.toInstant(),
                startZoneOffset = sleepStart.offset,
                endTime = sleepEnd.toInstant(),
                endZoneOffset = sleepEnd.offset,
                metadata = Metadata.autoRecorded(
                    clientRecordId = "inphase-test-sleep-$day",
                    clientRecordVersion = 1,
                    device = testDevice,
                ),
            )

            // HRV: one value around 3 am
            val hrvTime = day.atTime(3, 0).atZone(zone)
            val hrvBase = if (badPhase) 48.0 else 65.0
            records += HeartRateVariabilityRmssdRecord(
                time = hrvTime.toInstant(),
                zoneOffset = hrvTime.offset,
                heartRateVariabilityMillis = hrvBase + random.nextDouble(-8.0, 8.0),
                metadata = Metadata.autoRecorded(
                    clientRecordId = "inphase-test-hrv-$day",
                    clientRecordVersion = 1,
                    device = testDevice,
                ),
            )

            // Resting heart rate: one daily value in the morning
            val rhrTime = day.atTime(7, 0).atZone(zone)
            val rhrBase = if (badPhase) 60.0 else 54.0
            records += RestingHeartRateRecord(
                time = rhrTime.toInstant(),
                zoneOffset = rhrTime.offset,
                beatsPerMinute = (rhrBase + random.nextDouble(-2.0, 2.0)).roundToLong(),
                metadata = Metadata.autoRecorded(
                    clientRecordId = "inphase-test-rhr-$day",
                    clientRecordVersion = 1,
                    device = testDevice,
                ),
            )
        }

        // Health Connect rejects future timestamps (e.g. today's 7 am value when it is earlier)
        val now = java.time.Instant.now()
        val valid = records.filter { r ->
            when (r) {
                is SleepSessionRecord -> r.endTime.isBefore(now)
                is HeartRateVariabilityRmssdRecord -> r.time.isBefore(now)
                is RestingHeartRateRecord -> r.time.isBefore(now)
                else -> true
            }
        }
        client.insertRecords(valid)
        valid.size
    }
}
