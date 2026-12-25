package com.musicglass.personal.keep

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.string

/** What the notifications say of the downloads: the one on its way, and one for each video that is on the phone now or was not fetched. */
internal object KeepNotes {
    private const val CHANNEL = "kept-downloads"; private const val OVER = 743; private const val PAUSED = 744
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    fun channel(context: Context) = manager(context).createNotificationChannel(NotificationChannel(CHANNEL, string(R.string.keep_channel), NotificationManager.IMPORTANCE_LOW))

    private fun note(context: Context, sign: Int, title: String, words: String) = Notification.Builder(context, CHANNEL).setSmallIcon(sign).setContentTitle(title).setContentText(words).setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), FLAGS))
    private fun button(context: Context, words: Int, code: Int, what: String, id: String? = null): Notification.Action { val to = Intent(context, KeepService::class.java).setAction(what).putExtra(KeepService.ID, id)
        return Notification.Action.Builder(null, string(words), if (what == KeepService.AGAIN) PendingIntent.getForegroundService(context, code, to, FLAGS) else PendingIntent.getService(context, code, to, FLAGS)).build() }

    fun running(context: Context, one: Kept?): Notification = note(context, android.R.drawable.stat_sys_download, one?.title ?: string(R.string.keep_channel), if (one == null) string(R.string.keep_starting) else standing(one) ?: string(R.string.keep_starting)).setOngoing(true).setOnlyAlertOnce(true)
        .apply { if (one != null) setProgress(100, one.far() ?: 0, one.far() == null) }
        .addAction(button(context, R.string.keep_pause, 2, KeepService.PAUSE)).addAction(button(context, R.string.keep_stop, 1, KeepService.STOP)).build()

    fun paused(context: Context) { channel(context); manager(context).notify(PAUSED, note(context, android.R.drawable.stat_sys_download_done, string(R.string.keep_channel), string(R.string.keep_paused)).addAction(button(context, R.string.keep_go_on, 3, KeepService.AGAIN)).build()) }
    fun unpaused(context: Context) = manager(context).cancel(PAUSED)

    /** Songs of a server say nothing when they are there: an album would fill the whole list. */
    fun over(context: Context, one: Kept) { if (!one.film) return; val code = one.id.hashCode(); channel(context)
        val said = when { one.state == KeepState.Failed -> note(context, android.R.drawable.stat_notify_error, one.title, string((one.trouble ?: KeepTrouble.Server).said(one.media))).addAction(button(context, R.string.keep_again, code, KeepService.AGAIN, one.id))
            one.phone && one.out != null -> { fun to(share: Boolean) = PendingIntent.getActivity(context, if (share) code + 1 else code, KeepCopy.intent(context, one.out, share), FLAGS)
                note(context, android.R.drawable.stat_sys_download_done, one.title, string(R.string.keep_copied_x, KeepCopy.folderName(context, one.soundOnly))).setContentIntent(to(false)).addAction(Notification.Action.Builder(null, string(R.string.share), to(true)).build()) }
            else -> return }
        manager(context).notify(one.id, OVER, said.setAutoCancel(true).build()) }
    fun clear(context: Context, ids: Collection<String>) = ids.forEach { manager(context).cancel(it, OVER) }
}
