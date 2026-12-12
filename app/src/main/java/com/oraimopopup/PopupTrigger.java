package com.oraimopopup;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.PowerManager;

/**
 * Shared instant trigger & deduplicator used by both BluetoothInstantReceiver (sub-second ACL)
 * and OraimoCompanionService (OS presence fallback). Zero persistent background service.
 */
public final class PopupTrigger {

    private static final long DEDUP_WINDOW_MS = 6000L;
    private static long lastConnectTriggerMs = 0L;
    private static long lastDisconnectTriggerMs = 0L;

    private static BroadcastReceiver unlockReceiver;

    private PopupTrigger() {}

    public static synchronized void onTargetConnected(Context context) {
        long now = System.currentTimeMillis();
        if (now - lastConnectTriggerMs < DEDUP_WINDOW_MS) {
            return;
        }
        lastConnectTriggerMs = now;

        Context appCtx = context.getApplicationContext();
        if (isLockedOrScreenOff(appCtx)) {
            scheduleOnUnlock(appCtx);
        } else {
            clearPendingUnlock(appCtx);
            PopupActivity.launch(appCtx, MainActivity.TARGET_MAC, MainActivity.TARGET_NAME);
        }
    }

    public static synchronized void onTargetDisconnected(Context context) {
        long now = System.currentTimeMillis();
        if (now - lastDisconnectTriggerMs < DEDUP_WINDOW_MS) {
            return;
        }
        lastDisconnectTriggerMs = now;

        Context appCtx = context.getApplicationContext();
        clearPendingUnlock(appCtx);
        if (!isLockedOrScreenOff(appCtx)) {
            PopupActivity.launchClosing(appCtx, MainActivity.TARGET_MAC, MainActivity.TARGET_NAME);
        }
    }

    public static synchronized void clearPendingUnlock(Context context) {
        if (unlockReceiver != null) {
            try {
                context.getApplicationContext().unregisterReceiver(unlockReceiver);
            } catch (Exception ignored) {
            }
            unlockReceiver = null;
        }
    }

    private static boolean isLockedOrScreenOff(Context appCtx) {
        PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) return true;
        KeyguardManager km = (KeyguardManager) appCtx.getSystemService(Context.KEYGUARD_SERVICE);
        return km != null && km.isKeyguardLocked();
    }

    private static void scheduleOnUnlock(Context appCtx) {
        clearPendingUnlock(appCtx);
        unlockReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (!Intent.ACTION_USER_PRESENT.equals(intent.getAction())) return;
                clearPendingUnlock(appCtx);
                PopupActivity.launch(appCtx, MainActivity.TARGET_MAC, MainActivity.TARGET_NAME);
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) {
            appCtx.registerReceiver(unlockReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            appCtx.registerReceiver(unlockReceiver, filter);
        }
    }
}
