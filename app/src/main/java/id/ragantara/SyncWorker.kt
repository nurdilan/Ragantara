package id.ragantara

import android.content.Context
import androidx.work.*

/** Mengirim aktivitas yang belum terkirim begitu ada sambungan, walau app sudah ditutup. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val api = Api(applicationContext)
        val owner = api.userId
        if (!api.configured || owner == null) return Result.success()
        val store = Store(applicationContext, owner)
        for (a in store.list().filter { !store.synced(it.id) }) {
            if (api.userId != owner) return Result.success() // akun berganti
            if (runCatching { api.upload(a, owner) }.isFailure) return Result.retry()
            store.markSynced(a.id)
        }
        return Result.success()
    }

    companion object {
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
