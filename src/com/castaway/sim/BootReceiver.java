package com.castaway.sim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * Restarts the sim service after a reboot so the island keeps running
 * in real time even if the phone is restarted before the app is opened.
 *
 * <p>BOOT_COMPLETED is one of the exemptions from Android 12+'s foreground
 * service start restrictions: a receiver that got BOOT_COMPLETED may start
 * a foreground service, so {@code startForegroundService()} is legal here.
 * The start is still wrapped in try/catch — if the system ever refuses
 * (e.g. the app is background-restricted), we log it instead of crashing
 * the receiver, and the next app open catches up via
 * {@link SimStore#advanceToNow()} so no sim time is lost.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        Log.i(TAG, "BOOT_COMPLETED received; restarting sim service");
        Intent service = new Intent(context, SimService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(service);
            } else {
                context.startService(service);
            }
        } catch (Exception e) {
            // SecurityException / IllegalStateException: the system refused
            // the background start. Catch-up on next open covers the gap.
            Log.e(TAG, "could not restart SimService after boot", e);
        }
    }
}
