package net.vonforst.evmap.notifications

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import net.vonforst.evmap.EXTRA_CHARGER_ID
import net.vonforst.evmap.model.ChargeLocation
import net.vonforst.evmap.model.Chargepoint
import net.vonforst.evmap.model.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AvailabilityNotificationsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val ccs = Chargepoint(Chargepoint.CCS_TYPE_2, 150.0, 2)
    private val charger = ChargeLocation(
        42, "goingelectric", "Parkhaus", Coordinate(54.0, 9.0), null, listOf(ccs), null,
        "https://example.com", null, null, null, false, null, null, null, null, null, null, null,
        null, null, null, null, null, null, null, Instant.EPOCH, true
    )

    @Test
    fun showAvailable_opensCharger() {
        val notifications = AvailabilityNotifications(context)
        notifications.showAvailable(charger, listOf(ccs))

        val shadowManager = shadowOf(manager)
        val id = AvailabilityNotifications.notificationId(charger)
        val notification =
            shadowManager.getNotification(AvailabilityNotifications.TAG_RESULT, id)
        assertNotNull(notification)
        assertEquals(
            "Available: Parkhaus", notification.extras.getString(Notification.EXTRA_TITLE)
        )
        assertEquals("CCS 150 kW", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(
            NotificationManager.IMPORTANCE_HIGH,
            manager.getNotificationChannel(notification.channelId).importance
        )
        val intent = shadowOf(notification.contentIntent).savedIntent
        assertEquals(42L, intent.getLongExtra(EXTRA_CHARGER_ID, 0))

        notifications.dismissResult(charger)
        assertNull(shadowManager.getNotification(AvailabilityNotifications.TAG_RESULT, id))
    }
}
