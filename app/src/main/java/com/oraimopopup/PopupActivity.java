package com.oraimopopup;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Method;

/**
 * Translucent bottom-sheet popup Activity.
 * - Highlights ONLY the connected earbud(s) when single-bud Jieli telemetry arrives.
 * - Shows Case battery on BOTH open and close whenever reported by Jieli BLE (0x05D6).
 * - Auto-dismisses smoothly after animation completes, or anytime on Back / Home / X.
 */
public class PopupActivity extends Activity {

    public static final String EXTRA_MAC = "extra_mac";
    public static final String EXTRA_NAME = "extra_name";
    public static final String EXTRA_CLOSING = "extra_closing";

    private static final String ACTION_BATTERY_LEVEL_CHANGED =
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String EXTRA_BATTERY_LEVEL =
            "android.bluetooth.device.extra.BATTERY_LEVEL";
    private static final String PREFS = "oraimo_popup_prefs";
    private static final String KEY_COLOR_WHITE = "color_white";

    private static final long AUTO_DISMISS_OPEN_MS = 5500L;
    private static final long AUTO_DISMISS_CLOSE_MS = 2700L;
    private static final long CASE_CACHE_VALID_MS = 10 * 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoDismissRunnable;

    private View card;
    private TextView subtitleView;
    private ImageView earbudsImg;
    private View leftContainer;
    private View rightContainer;
    private View caseContainer;
    private ImageView batLeftIcon;
    private ImageView batRightIcon;
    private TextView batLeft;
    private TextView batRight;
    private TextView batCase;
    private AnimatedImageDrawable animDrawable;
    private JieliSppBatteryReader sppReader;
    private BroadcastReceiver batteryReceiver;
    private boolean receivedSeparateTws = false;
    private boolean isDismissing = false;

    public static void launch(Context context, String mac, String fallbackName) {
        launchMode(context, mac, fallbackName, false);
    }

    public static void launchClosing(Context context, String mac, String fallbackName) {
        launchMode(context, mac, fallbackName, true);
    }

    private static void launchMode(Context context, String mac, String fallbackName, boolean closing) {
        Intent intent = new Intent(context, PopupActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (mac != null) intent.putExtra(EXTRA_MAC, mac);
        if (fallbackName != null) intent.putExtra(EXTRA_NAME, fallbackName);
        intent.putExtra(EXTRA_CLOSING, closing);
        try {
            context.startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setFinishOnTouchOutside(false);
        setContentView(R.layout.view_popup);

        card = findViewById(R.id.popup_card);
        subtitleView = findViewById(R.id.popup_subtitle);
        TextView titleView = findViewById(R.id.popup_title);
        earbudsImg = findViewById(R.id.popup_earbuds_img);
        leftContainer = findViewById(R.id.popup_left_container);
        rightContainer = findViewById(R.id.popup_right_container);
        caseContainer = findViewById(R.id.popup_case_container);
        batLeftIcon = findViewById(R.id.popup_bat_left_icon);
        batRightIcon = findViewById(R.id.popup_bat_right_icon);
        batLeft = findViewById(R.id.popup_bat_left);
        batRight = findViewById(R.id.popup_bat_right);
        batCase = findViewById(R.id.popup_bat_case);
        TextView closeBtn = findViewById(R.id.popup_close);
        Button openAppBtn = findViewById(R.id.popup_open_app);

        titleView.setText("Oraimo 3C");

        closeBtn.setOnClickListener(v -> dismissSmoothly());
        openAppBtn.setOnClickListener(v -> {
            openOraimoOrBluetooth();
            finishNoAnim();
        });

        applyIntent(getIntent(), true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        isDismissing = false;
        applyIntent(intent, false);
    }

    private void applyIntent(Intent intent, boolean animateEntrance) {
        cancelAutoDismiss();
        stopActiveAnimAndScanners();
        receivedSeparateTws = false;

        String mac = intent.getStringExtra(EXTRA_MAC);
        boolean closing = intent.getBooleanExtra(EXTRA_CLOSING, false);
        BluetoothDevice device = resolveDevice(mac);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        boolean isWhite = prefs.getBoolean(KEY_COLOR_WHITE, false);

        // Verified live Jieli RCSP SPP query for exact L%, R%, and Case% (0% background)
        sppReader = new JieliSppBatteryReader(this);
        if (!closing && device != null) {
            sppReader.queryOnce(device, (left, leftChg, right, rightChg, caseLvl, caseChg) -> {
                receivedSeparateTws = true;
                applyEarbudState(leftContainer, batLeftIcon, batLeft, left);
                applyEarbudState(rightContainer, batRightIcon, batRight, right);
                if (caseLvl > 0) {
                    batCase.setText(caseLvl + "%");
                    caseContainer.setVisibility(View.VISIBLE);
                }
            });
        }

        if (closing) {
            subtitleView.setText("● Disconnected");
            subtitleView.setTextColor(Color.parseColor("#9AA4B2"));
            loadHeroAnimation(earbudsImg, isWhite, true);
            // When closing the case, dim earbuds and show Case battery if fresh
            leftContainer.setVisibility(View.GONE);
            rightContainer.setVisibility(View.GONE);
            showCachedCaseIfFresh(prefs);
        } else {
            subtitleView.setText("● Connected");
            subtitleView.setTextColor(Color.parseColor("#6CC24A"));
            loadHeroAnimation(earbudsImg, isWhite, false);
            leftContainer.setVisibility(View.VISIBLE);
            rightContainer.setVisibility(View.VISIBLE);
            applyEarbudState(leftContainer, batLeftIcon, batLeft, 0);
            applyEarbudState(rightContainer, batRightIcon, batRight, 0);
            showCachedCaseIfFresh(prefs);

            // Instant HFP battery fallback + delayed retries (overridden immediately if Jieli TWS L/R arrives)
            updateHfpBattery(device);
            handler.postDelayed(() -> updateHfpBattery(device), 600L);
            handler.postDelayed(() -> updateHfpBattery(device), 1500L);

            if (device != null) {
                String targetMac = device.getAddress();
                batteryReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ctx, Intent bIntent) {
                        if (!ACTION_BATTERY_LEVEL_CHANGED.equals(bIntent.getAction())) return;
                        BluetoothDevice changed = bIntent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                        if (changed != null && targetMac.equalsIgnoreCase(changed.getAddress())) {
                            int level = bIntent.getIntExtra(EXTRA_BATTERY_LEVEL, -1);
                            if (level >= 0 && level <= 100 && !receivedSeparateTws) {
                                applyEarbudState(leftContainer, batLeftIcon, batLeft, level);
                                applyEarbudState(rightContainer, batRightIcon, batRight, level);
                            }
                        }
                    }
                };
                IntentFilter filter = new IntentFilter(ACTION_BATTERY_LEVEL_CHANGED);
                if (Build.VERSION.SDK_INT >= 33) {
                    registerReceiver(batteryReceiver, filter, Context.RECEIVER_EXPORTED);
                } else {
                    registerReceiver(batteryReceiver, filter);
                }
            }
        }

        if (animateEntrance) {
            card.setTranslationY(240f);
            card.setAlpha(0f);
            card.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(180L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        autoDismissRunnable = this::dismissSmoothly;
        handler.postDelayed(autoDismissRunnable, closing ? AUTO_DISMISS_CLOSE_MS : AUTO_DISMISS_OPEN_MS);
    }

    private void applyEarbudState(View container, ImageView icon, TextView text, int level) {
        if (level > 0 && level <= 100) {
            container.setAlpha(1.0f);
            icon.setImageResource(R.drawable.ic_battery_green);
            text.setText(level + "%");
            text.setTextColor(Color.WHITE);
        } else {
            container.setAlpha(0.32f);
            icon.setImageResource(R.drawable.ic_battery_dim);
            text.setText("--%");
            text.setTextColor(Color.parseColor("#8A93A2"));
        }
    }

    private void showCachedCaseIfFresh(SharedPreferences prefs) {
        int cachedCase = prefs.getInt(JieliSppBatteryReader.KEY_LAST_CASE_BAT, 0);
        long cachedTs = prefs.getLong(JieliSppBatteryReader.KEY_LAST_CASE_TS, 0L);
        if (cachedCase > 0 && (System.currentTimeMillis() - cachedTs) < CASE_CACHE_VALID_MS) {
            batCase.setText(cachedCase + "%");
            caseContainer.setVisibility(View.VISIBLE);
        } else {
            caseContainer.setVisibility(View.GONE);
        }
    }

    private void loadHeroAnimation(ImageView imageView, boolean isWhite, boolean closing) {
        int resId;
        if (closing) {
            resId = isWhite ? R.drawable.anim_oraimo_3c_white_close : R.drawable.anim_oraimo_3c_close;
        } else {
            resId = isWhite ? R.drawable.anim_oraimo_3c_white : R.drawable.anim_oraimo_3c_open;
        }
        try {
            ImageDecoder.Source src = ImageDecoder.createSource(getResources(), resId);
            Drawable drawable = ImageDecoder.decodeDrawable(src);
            imageView.setImageDrawable(drawable);
            if (drawable instanceof AnimatedImageDrawable) {
                animDrawable = (AnimatedImageDrawable) drawable;
                animDrawable.setRepeatCount(0);
                animDrawable.start();
            }
        } catch (Exception e) {
            imageView.setImageResource(isWhite ? R.drawable.img_oraimo_white : R.drawable.img_oraimo_black);
        }
    }

    @Override
    public void onBackPressed() {
        dismissSmoothly();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        finishNoAnim();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isFinishing()) {
            finishNoAnim();
        }
    }

    private void cancelAutoDismiss() {
        if (autoDismissRunnable != null) {
            handler.removeCallbacks(autoDismissRunnable);
            autoDismissRunnable = null;
        }
    }

    private void stopActiveAnimAndScanners() {
        if (sppReader != null) {
            sppReader.cancel();
            sppReader = null;
        }
        if (animDrawable != null) {
            try {
                animDrawable.stop();
            } catch (Exception ignored) {
            }
            animDrawable = null;
        }
        if (batteryReceiver != null) {
            try {
                unregisterReceiver(batteryReceiver);
            } catch (Exception ignored) {
            }
            batteryReceiver = null;
        }
    }

    private void dismissSmoothly() {
        if (isDismissing) return;
        isDismissing = true;
        cancelAutoDismiss();
        if (card == null) {
            finishNoAnim();
            return;
        }
        ObjectAnimator anim = ObjectAnimator.ofFloat(card, "translationY", 0f, 300f);
        anim.setDuration(220L);
        card.animate().alpha(0f).setDuration(190L).start();
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                finishNoAnim();
            }
        });
        anim.start();
    }

    private void finishNoAnim() {
        cancelAutoDismiss();
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        cancelAutoDismiss();
        stopActiveAnimAndScanners();
        super.onDestroy();
    }

    private void updateHfpBattery(BluetoothDevice device) {
        if (isFinishing() || isDestroyed() || receivedSeparateTws) return;
        int hfpLevel = readBatteryLevel(device);
        if (hfpLevel >= 0 && hfpLevel <= 100) {
            applyEarbudState(leftContainer, batLeftIcon, batLeft, hfpLevel);
            applyEarbudState(rightContainer, batRightIcon, batRight, hfpLevel);
        }
    }

    private BluetoothDevice resolveDevice(String mac) {
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null) return null;
        String target = (mac != null && !mac.isEmpty()) ? mac : MainActivity.TARGET_MAC;
        try {
            return adapter.getRemoteDevice(target);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int readBatteryLevel(BluetoothDevice device) {
        if (device == null) return -1;
        try {
            Method method = BluetoothDevice.class.getMethod("getBatteryLevel");
            Object result = method.invoke(device);
            if (result instanceof Integer) return (Integer) result;
        } catch (Exception ignored) {
        }
        return -1;
    }

    private void openOraimoOrBluetooth() {
        PackageManager pm = getPackageManager();
        Intent launch = pm.getLaunchIntentForPackage("com.oraimo.sound");
        if (launch == null) {
            launch = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Exception ignored) {
        }
    }
}
