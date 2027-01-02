package com.manny0730.dango.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.manny0730.dango.MainActivity
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.security.AuthProvider

data class NotificationMediaDeepLink(
    val mediaTypeKind: MediaTypeKind,
    val provider: AuthProvider,
    val providerMediaId: Long,
    val idMal: Long?,
)

object EpisodeNotificationPoster {

    const val CHANNEL_ID = "dango_episode_airing"
    const val TEST_NOTIFICATION_ID = 900_001
    const val ACTION_OPEN_MEDIA_OVERVIEW = "com.manny0730.dango.action.OPEN_MEDIA_OVERVIEW"
    const val EXTRA_MEDIA_KIND = "dango_dl_media_kind"
    const val EXTRA_PROVIDER = "dango_dl_provider"
    const val EXTRA_PROVIDER_MEDIA_ID = "dango_dl_provider_media_id"
    const val EXTRA_ID_MAL = "dango_dl_id_mal"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_episode_airing_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_episode_airing_description)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun postEpisodeAlert(
        context: Context,
        decision: EpisodeAlertDecision.Post,
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        val managerCompat = NotificationManagerCompat.from(context)
        if (!managerCompat.areNotificationsEnabled()) return false

        ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_MEDIA_OVERVIEW
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_MEDIA_KIND, MediaTypeKind.ANIME.name)
            putExtra(EXTRA_PROVIDER, decision.targetProvider.name)
            putExtra(EXTRA_PROVIDER_MEDIA_ID, decision.targetProviderMediaId)
            putExtra(EXTRA_ID_MAL, decision.idMal ?: -1L)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            decision.notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_dango)
            .setContentTitle(decision.title)
            .setContentText(context.getString(R.string.notification_episode_out_now, decision.episode))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        managerCompat.notify(decision.notificationId, notification)
        return true
    }

    /**
     * Posts a one-tap test alert on [CHANNEL_ID] using a clean launcher [PendingIntent] with no
     * media deep-link extras so tapping simply brings Dango to the foreground.
     */
    @SuppressLint("MissingPermission")
    fun postTestNotification(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        val managerCompat = NotificationManagerCompat.from(context)
        if (!managerCompat.areNotificationsEnabled()) return false

        ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            TEST_NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_dango)
            .setContentTitle(context.getString(R.string.notification_test_title))
            .setContentText(context.getString(R.string.notification_test_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        managerCompat.notify(TEST_NOTIFICATION_ID, notification)
        return true
    }

    fun parseDeepLink(intent: Intent?): NotificationMediaDeepLink? {
        if (intent == null || intent.action != ACTION_OPEN_MEDIA_OVERVIEW) return null
        val mediaKindRaw = intent.getStringExtra(EXTRA_MEDIA_KIND) ?: return null
        val providerRaw = intent.getStringExtra(EXTRA_PROVIDER) ?: return null
        val mediaId = intent.getLongExtra(EXTRA_PROVIDER_MEDIA_ID, -1L)
        if (mediaId <= 0L) return null

        val mediaKind = runCatching { MediaTypeKind.valueOf(mediaKindRaw) }.getOrNull() ?: return null
        val provider = runCatching { AuthProvider.valueOf(providerRaw) }.getOrNull() ?: return null
        val idMal = intent.getLongExtra(EXTRA_ID_MAL, -1L).takeIf { it > 0L }

        return NotificationMediaDeepLink(
            mediaTypeKind = mediaKind,
            provider = provider,
            providerMediaId = mediaId,
            idMal = idMal,
        )
    }

    fun stripDeepLinkExtras(intent: Intent) {
        if (intent.action == ACTION_OPEN_MEDIA_OVERVIEW) {
            intent.action = null
        }
        intent.removeExtra(EXTRA_MEDIA_KIND)
        intent.removeExtra(EXTRA_PROVIDER)
        intent.removeExtra(EXTRA_PROVIDER_MEDIA_ID)
        intent.removeExtra(EXTRA_ID_MAL)
    }
}
