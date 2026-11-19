package app.philosophyreader.data.work

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.philosophyreader.App
import app.philosophyreader.data.backup.BackupManager
import java.util.concurrent.TimeUnit

/** Daily: fetch SEP's RSS feed (≤ once a day) and flag revised cached entries. */
class RevisionCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as App).container
        return runCatching { c.entries.refreshRss(force = false, background = true) }
            .fold({ Result.success() }, { if (runAttemptCount < 3) Result.retry() else Result.failure() })
    }
}

/** Daily: writes a backup into the user's chosen folder, if auto-backup is on. */
class AutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as App).container
        val app = c.settings.app()
        if (app.autoBackupUri.isBlank()) return Result.success()
        return runCatching {
            BackupManager(applicationContext, c.db, c.settings).autoBackup(Uri.parse(app.autoBackupUri), app.autoBackupKeep)
            c.settings.updateApp { it.copy(lastAutoBackup = System.currentTimeMillis()) }
        }.fold({ Result.success() }, { Result.retry() })
    }
}

/** Downloads a folder's entries for offline reading, at least 5 s apart (SEP crawl-delay). */
class OfflineFolderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as App).container
        val slugs = inputData.getStringArray(KEY_SLUGS) ?: return Result.success()
        var done = 0
        for (slug in slugs) {
            val cached = c.entries.cached(slug)
            if (cached == null || cached.revised) {
                runCatching { c.entries.fetchAndStore(slug, background = true) }
            }
            done++
            setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to slugs.size))
        }
        return Result.success()
    }

    companion object {
        const val KEY_SLUGS = "slugs"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
    }
}

object Workers {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun scheduleDaily(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            "revision-check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RevisionCheckWorker>(1, TimeUnit.DAYS).setConstraints(online).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "auto-backup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS).build(),
        )
    }

    fun makeOffline(context: Context, folderId: Long, slugs: List<String>) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "offline-$folderId", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<OfflineFolderWorker>()
                .setConstraints(online)
                .setInputData(workDataOf(OfflineFolderWorker.KEY_SLUGS to slugs.toTypedArray()))
                .build(),
        )
    }
}
