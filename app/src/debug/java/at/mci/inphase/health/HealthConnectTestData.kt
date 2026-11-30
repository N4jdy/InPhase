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
 * Nur im Debug-Build: schreibt realistische Testwerte in Health Connect,
 * weil der Emulator keine Uhr hat.
 *
 * - Ruhepuls um 54 bpm, HRV um 65 ms, Schlaf um 7,5 h, mit leichtem Rauschen
 * - Die letzten 3 Tage zeigen eine schlechte Erholung (HRV runter, Ruhepuls hoch,
 *   weniger Schlaf), damit Baseline und Warnungen später etwas zu erkennen haben.
 *
 * Mehrfaches Einspielen erzeugt keine Duplikate: Jeder Eintrag hat eine feste
 * clientRecordId und wird beim zweiten Mal überschrieben.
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

    /** Schreibt [days] Tage Testdaten bis einschließlich heute. Liefert die Anzahl Einträge. */
    @JvmStatic
    fun seed(context: Context, days: Int): CompletableFuture<Int> = scope.future {
        val client = HealthConnectClient.getOrCreate(context.applicationContext)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val random = Random(42) // fester Seed: jedes Mal dieselben Werte
        val records = mutableListOf<Record>()

        for (i in days - 1 downTo 0) {
            val day = today.minusDays(i.toLong())
            val badPhase = i < 3

            // Schlaf: Einschlafen gegen 23 Uhr am Vorabend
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

            // HRV: ein Wert gegen 3 Uhr nachts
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

            // Ruhepuls: ein Tageswert am Morgen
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

        // Zukünftige Zeitpunkte (z. B. Ruhepuls heute 7 Uhr, wenn es früher ist) lässt Health Connect nicht zu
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
