package com.home.tvlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/**
 * Android's answer to an update install (not exported: only our own PendingIntent reaches it). When Android
 * wants the person to confirm, it opens its confirm screen; any other answer is passed to Settings > Updates.
 */
public class UpdateResult extends BroadcastReceiver {
    /** Settings > Updates, while it is open. */
    static volatile Listener listener;

    interface Listener {
        void result(String message);
        /** Opens Android's confirm screen from Settings > Updates itself, so that screen stays behind it. */
        boolean confirm(Intent confirm);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        // an answer for an older session (e.g. one abandoned when Install was pressed again) changes nothing
        if (!Updater.current(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1), Updater.currentSession)) return;
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            Listener on = listener;
            if (confirm != null && UpdateActivity.open && on != null && system(c, confirm)) { // only while Settings > Updates is on screen
                // From the activity, not from here with a new task: a new task lets the stock home show behind
                // the see-through confirm screen, and the Home redirect would then close Settings > Updates.
                android.content.ComponentName who = confirm.resolveActivity(c.getPackageManager());
                UpdateActivity.confirmPkg = who == null ? null : who.getPackageName();
                UpdateActivity.confirmAt = android.os.SystemClock.elapsedRealtime();
                UpdateActivity.awaitingAnswer = true;
                UpdateActivity.confirming = true; // before it opens: the Home redirect waits from now on
                if (on.confirm(confirm)) return;
                msg = "Android couldn't show the install screen.";
            } else {
                msg = "The install was stopped because Settings > Updates was closed.";
            }
            abandon(c, i);
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            msg = "Updated.";
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            msg = "The update was cancelled.";
        } else if (status == PackageInstaller.STATUS_FAILURE_STORAGE) {
            msg = "There isn't enough room on the TV for the update.";
        } else if (status == PackageInstaller.STATUS_FAILURE_BLOCKED) {
            msg = "Android blocked the update.";
        } else {
            msg = "The update didn't install.";
        }
        UpdateActivity.confirming = false;
        UpdateActivity.awaitingAnswer = false;
        if (status != PackageInstaller.STATUS_SUCCESS) {
            c.getSharedPreferences("state", Context.MODE_PRIVATE).edit().remove("self_update_at").apply();
        }
        Listener l = listener;
        if (l != null) l.result(msg);
    }

    /** The confirm screen must belong to the TV's own system software. */
    private static boolean system(Context c, Intent confirm) {
        android.content.pm.PackageManager pm = c.getPackageManager();
        android.content.ComponentName who = confirm.resolveActivity(pm);
        if (who == null) return false;
        try {
            int flags = pm.getApplicationInfo(who.getPackageName(), 0).flags;
            return (flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static void abandon(Context c, Intent i) {
        int id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
        if (id < 0) return;
        try {
            c.getPackageManager().getPackageInstaller().abandonSession(id);
        } catch (RuntimeException e) { Oops.once("clearing a finished install session", e); }
    }
}
