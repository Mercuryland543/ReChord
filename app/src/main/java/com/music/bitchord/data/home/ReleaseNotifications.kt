package com.music.bitchord.data.home

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.music.bitchord.MainActivity
import com.music.bitchord.R
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.playback.MusicLink

/** Tells of what [ArtistReleasesStore] found. Tapped, it opens the list. */
internal object ReleaseNotifications {
    private const val CHANNEL_ID = "artist_releases"
    private const val NOTIFICATION_ID = 7_412
    private const val MAX_LINES = 6

    /** One notification for all of [news], beside those of other days still unread. */
    fun post(context: Context, news: List<ArtistRelease>) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val first = news.firstOrNull() ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.releases_title), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MusicLink.EXTRA_RELEASES, true)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, NOTIFICATION_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        if (news.size == 1) {
            builder.setContentTitle(context.getString(R.string.releases_new_from, first.artist)).setContentText(first.title)
        } else {
            val lines = news.map { "${it.artist} • ${it.title}" }
            val style = NotificationCompat.InboxStyle()
            lines.take(MAX_LINES).forEach(style::addLine)
            if (lines.size > MAX_LINES) style.setSummaryText("+${lines.size - MAX_LINES}")
            builder.setContentTitle(context.getString(R.string.releases_new_from_many))
                .setContentText(news.map { it.artist }.distinct().joinToString())
                .setNumber(news.size)
                .setStyle(style)
        }
        runCatching { manager.notify(first.id, NOTIFICATION_ID, builder.build()) }
            .onFailure { Log.w("ArtistReleases", "not notified: ${it.message}") }
    }
}
