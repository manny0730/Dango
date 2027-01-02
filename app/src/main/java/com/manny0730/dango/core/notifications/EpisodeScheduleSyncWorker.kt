package com.manny0730.dango.core.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.manny0730.dango.DangoApplication

/**
 * Periodic (~6h) and on-demand refresh worker that fetches upcoming airing timestamps (including
 * AniList public `airingSchedules` matched by `idMal` for MAL-Only accounts) and schedules
 * one-shot [EpisodeAiringAlertWorker] jobs for eligible episodes airing within the next 48 hours.
 */
class EpisodeScheduleSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? DangoApplication)?.appContainer
            ?: return Result.success()
        val succeeded = container.episodeNotificationScheduler.syncAndScheduleUpcoming(
            allowNetwork = true,
        )
        return if (succeeded || runAttemptCount >= MAX_RETRY_ATTEMPTS) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    private companion object {
        const val MAX_RETRY_ATTEMPTS = 2
    }
}
