package com.home.tvlauncher;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Background jobs: one check of the Home redirect shortly after start-up, and the daily update check. */
public class LockJob extends JobService {
    private static final int PERIODIC_ID = 1001;
    private static final int SOON_ID = 1002;
    /** Settings > Updates: a look at GitHub's latest release about once a day, when there is a network. */
    private static final int UPDATE_ID = 1003;

    static void schedule(Context c) {
        schedule(c, false);
    }

    /** {@code afterBoot}: the one-off check also turns Wireless debugging back on. */
    static void schedule(Context c, boolean afterBoot) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        ComponentName me = new ComponentName(c, LockJob.class);
        if (js.getPendingJob(PERIODIC_ID) == null) {
            js.schedule(new JobInfo.Builder(PERIODIC_ID, me)
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build());
        }
        if (js.getPendingJob(UPDATE_ID) == null) {
            js.schedule(new JobInfo.Builder(UPDATE_ID, me)
                    .setPeriodic(Updater.DAY)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build());
        }
        // One more check a little after start-up, in case Android clears the setting late in boot.
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean("wifi_adb", afterBoot);
        JobInfo pending = js.getPendingJob(SOON_ID);
        // one already waiting (the boot one, or from an earlier Home visit): keep it, so frequent Home visits
        // don't keep pushing it back
        if (pending != null && !afterBoot) return;
        js.schedule(new JobInfo.Builder(SOON_ID, me)
                .setMinimumLatency(45 * 1000L)
                .setOverrideDeadline(120 * 1000L)
                .setExtras(extras)
                .build());
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (params.getJobId() == UPDATE_ID) {
            new Thread(() -> {
                Updater.checkIfDue(this);
                jobFinished(params, false);
            }, "update-check").start();
            return true;
        }
        // The one-off job after start-up checks once more, in case Android cleared the setting late in boot;
        // other runs (and the one-off job after a Home visit) leave it as it is.
        boolean afterBoot = params.getJobId() == SOON_ID && params.getExtras().getBoolean("wifi_adb");
        Lock.ensure(this, afterBoot);
        // ~1 minute after start-up: Wi-Fi is connected by then.
        if (afterBoot) Lock.ensureWirelessDebugging(this);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
