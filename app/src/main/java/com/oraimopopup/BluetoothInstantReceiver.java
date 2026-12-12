package com.oraimopopup;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Fires immediately (~100ms) at the Bluetooth ACL layer when 08:E4:DF:A2:97:AB connects or disconnects,
 * avoiding the 3-5 second debounce delay of CompanionDeviceService alone.
 */
public class BluetoothInstantReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null) return;
        String mac = device.getAddress();
        if (!MainActivity.TARGET_MAC.equalsIgnoreCase(mac)) return;

        String action = intent.getAction();
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            PopupTrigger.onTargetConnected(context);
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
            PopupTrigger.onTargetDisconnected(context);
        }
    }
}
