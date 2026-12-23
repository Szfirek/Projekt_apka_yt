package pl.kadr.player

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.job.JobWorkItem
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ShareJobService : JobService() {
    private var worker: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        worker = CoroutineScope(Dispatchers.Main).launch {
            while (isActive) {
                val work = params.dequeueWork() ?: break
                val inbox = (application as KadrApplication).inbox
                if (work.extras.getString(PROFILE) == inbox.profile) {
                    inbox.process()
                }
                if (isActive) params.completeWork(work)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        worker?.cancel()
        worker = null
        return true
    }

    companion object {
        private const val PROFILE = "profile"
        private const val JOB_ID = 101

        internal fun schedule(context: Context, profile: String): Boolean {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            val info = JobInfo.Builder(JOB_ID, ComponentName(context, ShareJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            val extras = PersistableBundle().apply { putString(PROFILE, profile) }
            val work = JobWorkItem.Builder().setExtras(extras).build()
            return runCatching {
                scheduler.enqueue(info, work) == JobScheduler.RESULT_SUCCESS
            }.getOrDefault(false)
        }
    }
}
