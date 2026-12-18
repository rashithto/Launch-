package com.dotlauncher.app.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.dotlauncher.app.model.NotificationSummary
import com.dotlauncher.app.util.NotificationStateHolder

class DotNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        activeNotifications.orEmpty().forEach(::updatePackage)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = updatePackage(sbn)
    override fun onNotificationRemoved(sbn: StatusBarNotification) = updatePackage(sbn)

    private fun updatePackage(changed: StatusBarNotification) {
        val packageName = changed.packageName
        val active = activeNotifications.orEmpty().filter {
            it.packageName == packageName &&
                (it.notification.flags and android.app.Notification.FLAG_ONGOING_EVENT) == 0 &&
                (it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0
        }
        val latest = active.maxByOrNull { it.postTime }
        if (latest == null) {
            NotificationStateHolder.update(packageName, null)
        } else {
            val extras = latest.notification.extras
            NotificationStateHolder.update(packageName, NotificationSummary(
                active.size,
                extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
                (extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)
                    ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString()
            ))
        }
    }
}
