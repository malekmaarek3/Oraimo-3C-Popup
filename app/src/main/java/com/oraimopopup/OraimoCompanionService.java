package com.oraimopopup;

import android.companion.AssociationInfo;
import android.companion.CompanionDeviceService;
import android.net.MacAddress;

/**
 * Zero-background OS-managed CompanionDeviceService.
 * Works together with BluetoothInstantReceiver via PopupTrigger deduplication.
 */
public class OraimoCompanionService extends CompanionDeviceService {

    @Override
    public void onDeviceAppeared(AssociationInfo associationInfo) {
        MacAddress mac = associationInfo.getDeviceMacAddress();
        if (mac != null && !MainActivity.TARGET_MAC.equalsIgnoreCase(mac.toString())) return;
        PopupTrigger.onTargetConnected(this);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onDeviceAppeared(String address) {
        if (address != null && !MainActivity.TARGET_MAC.equalsIgnoreCase(address)) return;
        PopupTrigger.onTargetConnected(this);
    }

    @Override
    public void onDeviceDisappeared(AssociationInfo associationInfo) {
        MacAddress mac = associationInfo.getDeviceMacAddress();
        if (mac != null && !MainActivity.TARGET_MAC.equalsIgnoreCase(mac.toString())) return;
        PopupTrigger.onTargetDisconnected(this);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onDeviceDisappeared(String address) {
        if (address != null && !MainActivity.TARGET_MAC.equalsIgnoreCase(address)) return;
        PopupTrigger.onTargetDisconnected(this);
    }

    @Override
    public void onDestroy() {
        PopupTrigger.clearPendingUnlock(this);
        super.onDestroy();
    }
}
