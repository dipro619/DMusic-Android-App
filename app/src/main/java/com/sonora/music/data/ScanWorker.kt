package com.sonora.music.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Periodic background library refresh (WorkManager). */
class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        MusicRepository(applicationContext, AppDb.get(applicationContext)).rescan()
        return Result.success()
    }
}
