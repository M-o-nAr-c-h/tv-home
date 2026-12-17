package com.home.tvlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart or an app update, switch the Home redirect back on if Android cleared it. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // only the system's own start-up and update notices (the receiver has to be exported for them)
        String act = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(act) && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(act)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(act)) return;
        boolean started = !Intent.ACTION_MY_PACKAGE_REPLACED.equals(act); // the TV itself started
        if (started) Lock.tvStarted(context);
        Lock.ensure(context, true); // after an update too, unless the person switched it off
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(act);
        if (boot) Lock.ensureWirelessDebugging(context);
        LockJob.schedule(context, boot);
    }
}
