package net.vonforst.evmap.notifications

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import net.vonforst.evmap.EXTRA_CHARGER_ID
import net.vonforst.evmap.EXTRA_LAT
import net.vonforst.evmap.EXTRA_LON
import net.vonforst.evmap.MapsActivity
import net.vonforst.evmap.R
import net.vonforst.evmap.api.nameForPlugType
import net.vonforst.evmap.api.stringProvider
import net.vonforst.evmap.model.ChargeLocation
import net.vonforst.evmap.model.Chargepoint
import java.util.Locale

class AvailabilityNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    private fun createChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(
                    CHANNEL_RESULT, NotificationManagerCompat.IMPORTANCE_HIGH
                ).setName(context.getString(R.string.notification_channel_available)).build(),
                NotificationChannelCompat.Builder(
                    CHANNEL_WATCHING, NotificationManagerCompat.IMPORTANCE_LOW
                ).setName(context.getString(R.string.notification_channel_watching)).build()
            )
        )
    }

    /**
     * Ongoing notification that is shown while the charger is being watched
     */
    fun watching(charger: ChargeLocation, stopIntent: PendingIntent): Notification {
        createChannels()
        return builder(charger, CHANNEL_WATCHING)
            .setContentTitle(charger.name)
            .setContentText(context.getString(R.string.notify_available_watching))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, context.getString(R.string.notify_available_stop), stopIntent)
            .build()
    }

    fun showAvailable(charger: ChargeLocation, chargepoints: List<Chargepoint>) {
        val provider = context.stringProvider()
        val names = chargepoints.joinToString(" · ") { cp ->
            listOfNotNull(
                nameForPlugType(provider, cp.type),
                cp.formatPower(Locale.getDefault())
            ).joinToString(" ")
        }
        show(
            charger, builder(charger, CHANNEL_RESULT)
                .setContentTitle(context.getString(R.string.notify_available_title, charger.name))
                .setContentText(names)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .build()
        )
    }

    fun showEnded(charger: ChargeLocation) {
        show(
            charger, builder(charger, CHANNEL_WATCHING)
                .setContentTitle(charger.name)
                .setContentText(context.getString(R.string.notify_available_ended))
                .setAutoCancel(true)
                .build()
        )
    }

    fun dismissResult(charger: ChargeLocation) {
        manager.cancel(TAG_RESULT, notificationId(charger))
    }

    // without the permission, the system silently drops the notification
    @SuppressLint("MissingPermission")
    private fun show(charger: ChargeLocation, notification: Notification) {
        createChannels()
        manager.notify(TAG_RESULT, notificationId(charger), notification)
    }

    private fun builder(charger: ChargeLocation, channel: String) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_appicon_notification)
            .setColor(ContextCompat.getColor(context, R.color.colorPrimary))
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    notificationId(charger),
                    Intent(context, MapsActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(EXTRA_CHARGER_ID, charger.id)
                        .putExtra(EXTRA_LAT, charger.coordinates.lat)
                        .putExtra(EXTRA_LON, charger.coordinates.lng),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

    companion object {
        const val CHANNEL_RESULT = "charger_available"
        const val CHANNEL_WATCHING = "charger_watching"
        const val TAG_RESULT = "charger_available"

        /**
         * Stable ID per charger. Must not be 0, as this is not allowed for foreground services.
         */
        fun notificationId(charger: ChargeLocation): Int =
            "${charger.dataSource}/${charger.id}".hashCode().let { if (it == 0) 1 else it }
    }
}
