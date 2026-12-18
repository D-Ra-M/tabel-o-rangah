package ru.dram.tabel;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

public final class ShareCleanup extends JobService {
    private static final int CLEANUP = 35;

    static synchronized void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(CLEANUP) == null) {
            scheduler.schedule(new JobInfo.Builder(CLEANUP, new ComponentName(context, ShareCleanup.class))
                    .setPeriodic(3600000L).build());
        }
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        new Thread(() -> {
            ShareProvider.expire(this);
            jobFinished(parameters, false);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) { return false; }
}
