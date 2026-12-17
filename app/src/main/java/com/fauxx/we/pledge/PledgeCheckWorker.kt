package com.fauxx.we.pledge

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fauxx.R
import com.fauxx.locale.AppLocale
import com.fauxx.service.NotificationChannels
import com.fauxx.service.PLEDGE_CHANNEL_ID
import com.fauxx.ui.MainActivity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import timber.log.Timber
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Every few hours while this phone has a live pledge: count the campaign again and remind once
 * when enough have joined, on the start day, a few days after it, or when it didn't get there.
 */
@HiltWorker
class PledgeCheckWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val book: PledgeRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (book.watched().isEmpty()) {
            PledgeSchedule.stop(applicationContext)
            return Result.success()
        }
        val notices = try {
            book.check()
        } catch (e: Exception) {
            Timber.w(e, "PledgeCheckWorker: check failed")
            return Result.retry()
        }
        notices.forEach { postPledgeNotice(applicationContext, it) }
        return Result.success()
    }
}

/** Starts and stops the background check. */
object PledgeSchedule {
    const val WORK_NAME = "iatwa_pledge_check"

    fun start(context: Context) {
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PledgeCheckWorker>(6, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }.onFailure { Timber.w(it, "Could not schedule the pledge check") }
    }

    fun stop(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
    }
}

internal fun postPledgeNotice(context: Context, notice: PledgeNotice) {
    NotificationChannels.ensure(context, PLEDGE_CHANNEL_ID)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !NotificationManagerCompat.from(context).areNotificationsEnabled()
    ) return
    val text = AppLocale.localizedContext(context)
    val day = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(notice.startOn * 1000))
    val (titleRes, body) = when (notice.kind) {
        PledgeNotice.Kind.REACHED -> R.string.pledge_reached_title to
            text.getString(R.string.pledge_reached_text, notice.title, notice.counted, day)
        PledgeNotice.Kind.GO -> R.string.pledge_go_title to text.getString(R.string.pledge_go_text, notice.title)
        PledgeNotice.Kind.CHECK_IN -> R.string.pledge_checkin_title to text.getString(R.string.pledge_checkin_text, notice.title)
        PledgeNotice.Kind.MISSED -> R.string.pledge_missed_title to
            text.getString(R.string.pledge_missed_text, notice.title, notice.counted, notice.needed)
    }
    val open = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        setPackage(context.packageName)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val pending = PendingIntent.getActivity(
        context, 3, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, PLEDGE_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(text.getString(titleRes))
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setContentIntent(pending)
        .setAutoCancel(true)
        .build()
    try {
        NotificationManagerCompat.from(context).notify(7000 + (notice.campaignId.hashCode() and 0xfff), notification)
    } catch (e: SecurityException) {
        Timber.w(e, "Could not post the pledge reminder")
    }
}
