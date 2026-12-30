package app.fingram.auto

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import app.fingram.FinGramApp
import kotlinx.coroutines.launch

/** Android hands every notification to this service. Only those of the chosen apps are looked at. */
class PaymentListener : NotificationListenerService() {
    private val app get() = application as FinGramApp

    override fun onListenerConnected() {
        // Catches up on payments that came while the service was not running.
        val active = try {
            activeNotifications
        } catch (e: SecurityException) {
            null
        }
        active?.sortedBy { it.postTime }?.forEach(::take)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = take(sbn)

    private fun take(sbn: StatusBarNotification) {
        if (!app.inbox.reads(sbn.packageName)) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        val packageName = sbn.packageName
        val postTime = sbn.postTime
        val shownTime = notification.`when`
        // The app's scope, so that saving is not cut off when Android stops the service.
        app.scope.launch {
            app.inbox.receive(packageName, title, text, postTime, shownTime, app.repository.currency.value)
        }
    }

    companion object {
        fun component(context: Context) = ComponentName(context, PaymentListener::class.java)

        fun hasAccess(context: Context) =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        /** Android sometimes leaves the service stopped after an update of the app. */
        fun reconnect(context: Context) {
            if (hasAccess(context)) requestRebind(component(context))
        }
    }
}
