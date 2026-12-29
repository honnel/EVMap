package net.vonforst.evmap.notifications

import kotlinx.coroutines.delay
import net.vonforst.evmap.api.availability.ChargeLocationStatus
import net.vonforst.evmap.api.availability.ChargepointStatus
import net.vonforst.evmap.model.Chargepoint
import java.time.Duration
import java.time.Instant

/**
 * Identifies a type of chargepoint at a charging site independently of its current status, so that
 * it can be recognized again when the availability is refreshed.
 */
val Chargepoint.watchKey: String
    get() = "$type|$power"

/**
 * Chargepoints where it makes sense to wait until one becomes available: None is available right
 * now, but the real-time data source knows the status of at least one of them.
 */
fun ChargeLocationStatus.occupiedChargepoints(): List<Chargepoint> = status.filterValues { list ->
    ChargepointStatus.AVAILABLE !in list && list.any { it != ChargepointStatus.UNKNOWN }
}.keys.toList()

/**
 * The chargepoints out of those given by [watchKeys] where at least one is available
 */
fun ChargeLocationStatus.availableChargepoints(watchKeys: Set<String>): List<Chargepoint> =
    status.filter { (cp, list) ->
        cp.watchKey in watchKeys && ChargepointStatus.AVAILABLE in list
    }.keys.toList()

/**
 * Regularly checks the availability until one of the chargepoints in [watchKeys] is available.
 *
 * @param getAvailability returns the current status, or null if it could not be retrieved
 * @return the available chargepoints, or null if none became available until the [deadline]
 */
suspend fun waitUntilAvailable(
    watchKeys: Set<String>,
    deadline: Instant,
    interval: Duration,
    now: () -> Instant = Instant::now,
    getAvailability: suspend () -> ChargeLocationStatus?
): List<Chargepoint>? {
    while (true) {
        val available = getAvailability()?.availableChargepoints(watchKeys)
        if (!available.isNullOrEmpty()) return available
        if (now().plus(interval).isAfter(deadline)) return null
        delay(interval.toMillis())
    }
}
