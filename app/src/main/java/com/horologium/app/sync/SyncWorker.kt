package com.horologium.app.sync

import android.content.Context
import androidx.work.*
import com.horologium.app.HorologiumApplication
import com.horologium.app.data.HorologiumDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as HorologiumApplication
        val nuvem = app.nuvem ?: return Result.success() // sem config: app 100% offline
        return when (rodarSync(app.db, nuvem, app.prefsSync, nuvem::userId)) {
            true -> Result.success()
            false -> Result.retry()
            null -> if (nuvem.renovacaoFalhou()) Result.retry() else Result.success() // sem sessão: fila espera o login
        }
    }
}

// REPLACE é seguro: item só sai da fila após sucesso e upsert/delete são idempotentes.
fun enfileirarSync(ctx: Context) {
    WorkManager.getInstance(ctx).enqueueUniqueWork(
        "sync", ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build(),
    )
}

/** Dispara o worker ao abrir (fila não vazia) e a cada item novo na fila, sem tocar no HorologiumRepository. */
fun observarFila(ctx: Context, dao: HorologiumDao, scope: CoroutineScope) = scope.launch {
    var antes = 0
    dao.tamanhoFila().collect { n ->
        if (n > antes) enfileirarSync(ctx)
        antes = n
    }
}
