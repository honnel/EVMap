package net.vonforst.evmap.notifications

import kotlinx.coroutines.runBlocking
import net.vonforst.evmap.api.availability.ChargeLocationStatus
import net.vonforst.evmap.api.availability.ChargepointStatus
import net.vonforst.evmap.api.availability.ChargepointStatus.AVAILABLE
import net.vonforst.evmap.api.availability.ChargepointStatus.CHARGING
import net.vonforst.evmap.api.availability.ChargepointStatus.FAULTED
import net.vonforst.evmap.api.availability.ChargepointStatus.UNKNOWN
import net.vonforst.evmap.model.Chargepoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class AvailabilityWatchTest {
    private val ccs = Chargepoint(Chargepoint.CCS_TYPE_2, 150.0, 2)
    private val type2 = Chargepoint(Chargepoint.TYPE_2_UNKNOWN, 22.0, 2)
    private val chademo = Chargepoint(Chargepoint.CHADEMO, null, 1)
    private val start = Instant.parse("2026-01-01T12:00:00Z")
    private val interval = Duration.ofMillis(1)

    private fun status(vararg status: Pair<Chargepoint, List<ChargepointStatus>>) =
        ChargeLocationStatus(mapOf(*status), "test")

    @Test
    fun occupiedChargepoints_onlyThoseWorthWaitingFor() {
        val status = status(
            ccs to listOf(CHARGING, UNKNOWN),
            type2 to listOf(AVAILABLE, CHARGING),
            chademo to listOf(UNKNOWN)
        )
        assertEquals(listOf(ccs), status.occupiedChargepoints())
        assertEquals(
            listOf(chademo), status(chademo to listOf(FAULTED)).occupiedChargepoints()
        )
    }

    @Test
    fun waitUntilAvailable_ignoresOtherChargepointsAndErrors() {
        val responses = ArrayDeque(
            listOf(
                status(ccs to listOf(CHARGING, CHARGING), type2 to listOf(AVAILABLE, AVAILABLE)),
                null,
                status(ccs to listOf(CHARGING, UNKNOWN), type2 to listOf(AVAILABLE, AVAILABLE)),
                // details of the chargepoint may change while watching
                status(ccs.copy(voltage = 800.0) to listOf(CHARGING, AVAILABLE)),
            )
        )
        val result = runBlocking {
            waitUntilAvailable(
                setOf(ccs.watchKey, chademo.watchKey), start.plusSeconds(3600), interval, { start }
            ) { responses.removeFirst() }
        }
        assertEquals(listOf(ccs.watchKey), result?.map { it.watchKey })
        assertEquals(0, responses.size)
    }

    @Test
    fun waitUntilAvailable_stopsAtDeadline() {
        var now = start
        var checks = 0
        val result = runBlocking {
            waitUntilAvailable(
                setOf(ccs.watchKey), start.plusSeconds(150), interval,
                { now }
            ) {
                checks++
                now = now.plusSeconds(60)
                status(ccs to listOf(CHARGING, CHARGING))
            }
        }
        assertNull(result)
        assertEquals(3, checks)
    }
}
