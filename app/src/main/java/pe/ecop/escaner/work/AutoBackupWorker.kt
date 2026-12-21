package pe.ecop.escaner.work

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import pe.ecop.escaner.data.backup.BackupManager
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.data.security.KeystoreBox

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BackupEntryPoint {
    fun backup(): BackupManager
    fun settings(): DataStoreSettingsRepository
}

/** Copia de seguridad cifrada automática en la carpeta elegida; conserva las 3 más recientes. */
class AutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, BackupEntryPoint::class.java)
        val s = ep.settings().current()
        val uri = s.autoBackupUri ?: return Result.success()
        val sealed = s.autoBackupSealedPassword ?: return Result.success()
        return try {
            val dir = DocumentFile.fromTreeUri(applicationContext, Uri.parse(uri)) ?: error("Carpeta no disponible")
            val name = "escaner_auto_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".escb"
            val file = dir.createFile("application/octet-stream", name) ?: error("No se pudo crear el archivo")
            val password = String(KeystoreBox.open(sealed), Charsets.UTF_8)
            ep.backup().export(file.uri, password)
            dir.listFiles().filter { it.name?.startsWith("escaner_auto_") == true }
                .sortedByDescending { it.name }.drop(3).forEach { it.delete() }
            ep.settings().recordAutoBackup(true, null)
            Result.success()
        } catch (e: Exception) {
            ep.settings().recordAutoBackup(false, e.message)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val NAME = "respaldo_automatico"

        fun schedule(context: Context, days: Int) {
            val wm = WorkManager.getInstance(context)
            if (days <= 0) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(days.toLong(), TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueue(androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
        }
    }
}
