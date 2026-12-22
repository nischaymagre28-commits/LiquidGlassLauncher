package com.liquidglass.launcher

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Optional notification listener enabling live song title / artist / app name
 * in the frosted Liquid Glass Music widget on the Widgets screen.
 */
class GlassNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        extractMedia(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == activePackage) {
            // Leave gracefully if removed
        }
    }

    private fun extractMedia(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val cat = n.category
        val hasMedia = cat == Notification.CATEGORY_TRANSPORT || n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
        if (!hasMedia) return
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        val text = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        if (!title.isNullOrEmpty()) {
            activeTitle = title
            activeArtist = text ?: ""
            activePackage = sbn.packageName
            onMediaUpdated?.invoke()
        }
    }

    companion object {
        @Volatile var activeTitle: String = "Tap Play for Music"
        @Volatile var activeArtist: String = "Liquid Glass Player"
        @Volatile var activePackage: String? = null
        @Volatile var onMediaUpdated: (() -> Unit)? = null

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val cn = ComponentName(context, GlassNotificationListener::class.java).flattenToString()
            return flat.contains(cn)
        }
    }
}
