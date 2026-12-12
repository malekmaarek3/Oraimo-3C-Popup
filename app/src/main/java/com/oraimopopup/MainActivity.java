package com.oraimopopup;

import android.Manifest;
import android.app.Activity;
import android.companion.AssociationInfo;
import android.companion.AssociationRequest;
import android.companion.BluetoothDeviceFilter;
import android.companion.CompanionDeviceManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.Executor;

public class MainActivity extends Activity {

    public static final String TARGET_MAC = "08:E4:DF:A2:97:AB";
    public static final String TARGET_NAME = "Oraimo 3C";

    private static final int REQ_BT_CONNECT = 101;
    private static final int REQ_COMPANION_SELECT = 102;
    private static final String PREFS = "oraimo_popup_prefs";
    private static final String KEY_COLOR_WHITE = "color_white";

    private ImageView previewImg;
    private TextView txtStatus;
    private TextView txtDevice;
    private Button btnPermBt;
    private Button btnPermOverlay;
    private Button btnToggleColor;
    private Button btnTestPopup;
    private boolean autoBindRequested = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        previewImg = findViewById(R.id.main_preview_img);
        txtStatus = findViewById(R.id.txt_status);
        txtDevice = findViewById(R.id.txt_device);
        btnPermBt = findViewById(R.id.btn_perm_bt);
        btnPermOverlay = findViewById(R.id.btn_perm_overlay);
        btnToggleColor = findViewById(R.id.btn_toggle_color);
        btnTestPopup = findViewById(R.id.btn_test_popup);

        btnPermBt.setOnClickListener(v -> requestBluetoothPermission());
        btnPermOverlay.setOnClickListener(v -> requestOverlayPermission());
        btnToggleColor.setOnClickListener(v -> toggleColor());
        btnTestPopup.setOnClickListener(v -> testPopupNow());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        ensureTargetMacObserved();
    }

    private boolean hasBtConnectPermission() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasBtPermission() {
        return hasBtConnectPermission()
                && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasOverlayPermission() {
        return Settings.canDrawOverlays(this);
    }

    private void requestBluetoothPermission() {
        if (!hasBtPermission()) {
            requestPermissions(new String[]{
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
            }, REQ_BT_CONNECT);
        } else {
            Toast.makeText(this, "إذن البلوتوث مفعل بالفعل", Toast.LENGTH_SHORT).show();
        }
    }

    private void requestOverlayPermission() {
        if (!hasOverlayPermission()) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        } else {
            Toast.makeText(this, "إذن الظهور في الأعلى مفعل بالفعل", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleColor() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean nextWhite = !prefs.getBoolean(KEY_COLOR_WHITE, false);
        prefs.edit().putBoolean(KEY_COLOR_WHITE, nextWhite).apply();
        refreshStatus();
    }

    private boolean isTargetAssociated(CompanionDeviceManager cdm) {
        if (cdm == null) return false;
        if (Build.VERSION.SDK_INT >= 33) {
            List<AssociationInfo> list = cdm.getMyAssociations();
            if (list != null) {
                for (AssociationInfo info : list) {
                    if (info.getDeviceMacAddress() != null
                            && TARGET_MAC.equalsIgnoreCase(info.getDeviceMacAddress().toString())) {
                        return true;
                    }
                }
            }
        } else {
            @SuppressWarnings("deprecation")
            List<String> list = cdm.getAssociations();
            if (list != null) {
                for (String addr : list) {
                    if (TARGET_MAC.equalsIgnoreCase(addr)) return true;
                }
            }
        }
        return false;
    }

    private void ensureTargetMacObserved() {
        if (!hasBtConnectPermission() || !hasOverlayPermission()) return;
        CompanionDeviceManager cdm =
                (CompanionDeviceManager) getSystemService(Context.COMPANION_DEVICE_SERVICE);
        if (cdm == null) return;

        if (isTargetAssociated(cdm)) {
            try {
                cdm.startObservingDevicePresence(TARGET_MAC);
            } catch (Exception ignored) {
            }
            refreshStatus();
            return;
        }

        if (autoBindRequested) return;
        autoBindRequested = true;

        // Bind strictly to 08:E4:DF:A2:97:AB with single-device direct association
        BluetoothDeviceFilter exactFilter = new BluetoothDeviceFilter.Builder()
                .setAddress(TARGET_MAC)
                .build();
        AssociationRequest request = new AssociationRequest.Builder()
                .addDeviceFilter(exactFilter)
                .setSingleDevice(true)
                .build();

        CompanionDeviceManager.Callback callback = new CompanionDeviceManager.Callback() {
            @Override
            public void onAssociationPending(IntentSender intentSender) {
                try {
                    startIntentSenderForResult(intentSender, REQ_COMPANION_SELECT, null, 0, 0, 0);
                } catch (IntentSender.SendIntentException ignored) {
                }
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onDeviceFound(IntentSender chooserLauncher) {
                try {
                    startIntentSenderForResult(chooserLauncher, REQ_COMPANION_SELECT, null, 0, 0, 0);
                } catch (IntentSender.SendIntentException ignored) {
                }
            }

            @Override
            public void onAssociationCreated(AssociationInfo associationInfo) {
                try {
                    cdm.startObservingDevicePresence(TARGET_MAC);
                } catch (Exception ignored) {
                }
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "تم ربط " + TARGET_NAME + " تلقائياً ✓", Toast.LENGTH_LONG).show();
                    refreshStatus();
                });
            }

            @Override
            public void onFailure(CharSequence error) {
                // Keep quiet if earbuds aren't in pairing mode right now; user can test popup directly
            }
        };

        if (Build.VERSION.SDK_INT >= 33) {
            Executor mainExec = getMainExecutor();
            cdm.associate(request, mainExec, callback);
        } else {
            cdm.associate(request, callback, null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_COMPANION_SELECT && resultCode == RESULT_OK) {
            CompanionDeviceManager cdm =
                    (CompanionDeviceManager) getSystemService(Context.COMPANION_DEVICE_SERVICE);
            if (cdm != null) {
                try {
                    cdm.startObservingDevicePresence(TARGET_MAC);
                } catch (Exception ignored) {
                }
            }
            refreshStatus();
        }
    }

    private void testPopupNow() {
        if (!hasOverlayPermission()) {
            Toast.makeText(this, "فعّل إذن الظهور في الأعلى (خطوة 2) الأول", Toast.LENGTH_SHORT).show();
            return;
        }
        PopupActivity.launch(this, TARGET_MAC, TARGET_NAME);
    }

    private void refreshStatus() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean isWhite = prefs.getBoolean(KEY_COLOR_WHITE, false);
        previewImg.setImageResource(isWhite ? R.drawable.img_oraimo_white : R.drawable.img_oraimo_black);
        btnToggleColor.setText(isWhite ? "لون السماعة: أبيض" : "لون السماعة: أسود");

        boolean btOk = hasBtConnectPermission();
        boolean ovOk = hasOverlayPermission();
        btnPermBt.setText(btOk ? "✓ 1. إذن البلوتوث مفعل" : "1. السماح بإذن البلوتوث (Nearby Devices)");
        btnPermOverlay.setText(ovOk ? "✓ 2. الظهور في الأعلى مفعل" : "2. السماح بالظهور في الأعلى (Appear on top)");

        txtDevice.setText("السماعة: " + TARGET_NAME + " (" + TARGET_MAC + ")");

        CompanionDeviceManager cdm =
                (CompanionDeviceManager) getSystemService(Context.COMPANION_DEVICE_SERVICE);
        if (btOk && ovOk && isTargetAssociated(cdm)) {
            txtStatus.setText("الحالة: جاهز ومربوط بدون خلفية ✓");
        } else if (btOk && ovOk) {
            txtStatus.setText("الحالة: الأذونات مفعلة ✓ (جاري الربط بالماك)");
        } else {
            txtStatus.setText("الحالة: فعّل الإذنين 1 و 2 فقط");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshStatus();
        ensureTargetMacObserved();
    }
}
