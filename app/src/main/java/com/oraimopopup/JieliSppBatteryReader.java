package com.oraimopopup;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.SecureRandom;
import java.util.UUID;

/**
 * Verified live against oraimo FreePods 3C (08:E4:DF:A2:97:AB) over SPP/JL_SPP.
 * Performs the standard 6-step Jieli RCSP E1 auth handshake, sends CMD_ADV_GET_INFO (0xC0),
 * parses the live 0xC2 TWS packet for exact Left, Right, and Charging Case battery levels,
 * and closes the socket immediately (0% background service).
 */
public final class JieliSppBatteryReader {

    private static final UUID UUID_SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
    private static final UUID UUID_JL_SPP = UUID.fromString("fe010000-1234-5678-abcd-00805f9b34fb");

    private static final String PREFS = "oraimo_popup_prefs";
    public static final String KEY_LAST_CASE_BAT = "last_case_bat";
    public static final String KEY_LAST_CASE_TS = "last_case_ts";

    public interface Callback {
        void onBattery(int left, boolean leftCharging, int right, boolean rightCharging, int caseLevel, boolean caseCharging);
    }

    private static final int[] KS_TABLE = {
            0x64,0xac,0x28,0x5a,0xc9,0xb3,0x37,0xc5,0x0a,0x10,0xb7,0xa3,0xba,0xb1,0x97,0x46,
            0x3d,0x05,0xdc,0x66,0x6e,0xf6,0x9a,0xf8,0x0d,0x58,0x95,0x67,0xc6,0xaa,0xab,0xec,
            0xa0,0x68,0x9b,0x96,0xd4,0xeb,0xbf,0x43,0x49,0x36,0xe9,0x6a,0x89,0xd8,0xc3,0x8a,
            0x94,0x63,0x99,0xbc,0x7b,0xbe,0xc1,0x22,0xbb,0x5c,0x71,0xd5,0x1f,0x92,0x57,0x5d,
            0x8f,0x44,0x41,0x1d,0x51,0xe6,0x40,0x17,0xfb,0xfd,0x19,0x32,0x34,0xb8,0x61,0x2a,
            0xca,0x23,0x6f,0xda,0x39,0xf7,0xa2,0x01,0x7f,0xd6,0x31,0xe7,0xde,0x80,0x04,0xdd,
            0x2c,0x59,0x82,0xaf,0xa8,0xe0,0x0f,0xcd,0xa1,0x12,0x3e,0x30,0xd1,0x1c,0xd0,0x3a,
            0x33,0x72,0x2e,0x4f,0x90,0x02,0x13,0x06,0x75,0xce,0x87,0xc2,0xef,0xb2,0xad,0x7d,
            0x38,0x15,0xe1,0x52,0x9f,0x7a,0x6c,0x2f,0x27,0xc4,0xe2,0x81,0xa9,0xcf,0x8d,0xc0,
            0xd7,0xdf,0xff,0x60,0x76,0x14,0x8c,0x5e,0x55,0x09,0xe4,0x08,0xc7,0x42,0x20,0xfc,
            0xd2,0x50,0x91,0xd9,0x4c,0x62,0x9e,0xe8,0xb9,0xa6,0xf9,0x1a,0x00,0x21,0x0b,0xfa,
            0x35,0x9c,0x4e,0x4b,0x69,0x48,0xcb,0x0e,0xc8,0xa4,0x5b,0xea,0x84,0x07,0xb4,0x18,
            0xf4,0xae,0x6b,0xdb,0xa7,0xcc,0x3f,0x8b,0x4a,0x0c,0x3c,0x25,0xe5,0x54,0x4d,0x45,
            0x83,0xed,0x11,0xf0,0xb0,0x53,0x93,0xf2,0x74,0x26,0xb5,0x9d,0x6d,0x7c,0xf3,0x2d,
            0xf1,0x56,0x24,0x7e,0x47,0x1b,0x86,0xbd,0x70,0x8e,0x1e,0x3b,0x73,0x16,0x03,0xb6,
            0xac,0x28,0x5a,0xc9,0xb3,0x37,0xc5,0x0a,0x10,0xb7,0xa3,0xba,0xb1,0x97,0x46,0x88
    };

    private static final int[] SBOX = {
            0x01,0x2d,0xe2,0x93,0xbe,0x45,0x15,0xae,0x78,0x03,0x87,0xa4,0xb8,0x38,0xcf,0x3f,
            0x08,0x67,0x09,0x94,0xeb,0x26,0xa8,0x6b,0xbd,0x18,0x34,0x1b,0xbb,0xbf,0x72,0xf7,
            0x40,0x35,0x48,0x9c,0x51,0x2f,0x3b,0x55,0xe3,0xc0,0x9f,0xd8,0xd3,0xf3,0x8d,0xb1,
            0xff,0xa7,0x3e,0xdc,0x86,0x77,0xd7,0xa6,0x11,0xfb,0xf4,0xba,0x92,0x91,0x64,0x83,
            0xf1,0x33,0xef,0xda,0x2c,0xb5,0xb2,0x2b,0x88,0xd1,0x99,0xcb,0x8c,0x84,0x1d,0x14,
            0x81,0x97,0x71,0xca,0x5f,0xa3,0x8b,0x57,0x3c,0x82,0xc4,0x52,0x5c,0x1c,0xe8,0xa0,
            0x04,0xb4,0x85,0x4a,0xf6,0x13,0x54,0xb6,0xdf,0x0c,0x1a,0x8e,0xde,0xe0,0x39,0xfc,
            0x20,0x9b,0x24,0x4e,0xa9,0x98,0x9e,0xab,0xf2,0x60,0xd0,0x6c,0xea,0xfa,0xc7,0xd9,
            0x00,0xd4,0x1f,0x6e,0x43,0xbc,0xec,0x53,0x89,0xfe,0x7a,0x5d,0x49,0xc9,0x32,0xc2,
            0xf9,0x9a,0xf8,0x6d,0x16,0xdb,0x59,0x96,0x44,0xe9,0xcd,0xe6,0x46,0x42,0x8f,0x0a,
            0xc1,0xcc,0xb9,0x65,0xb0,0xd2,0xc6,0xac,0x1e,0x41,0x62,0x29,0x2e,0x0e,0x74,0x50,
            0x02,0x5a,0xc3,0x25,0x7b,0x8a,0x2a,0x5b,0xf0,0x06,0x0d,0x47,0x6f,0x70,0x9d,0x7e,
            0x10,0xce,0x12,0x27,0xd5,0x4c,0x4f,0xd6,0x79,0x30,0x68,0x36,0x75,0x7d,0xe4,0xed,
            0x80,0x6a,0x90,0x37,0xa2,0x5e,0x76,0xaa,0xc5,0x7f,0x3d,0xaf,0xa5,0xe5,0x19,0x61,
            0xfd,0x4d,0x7c,0xb7,0x0b,0xee,0xad,0x4b,0x22,0xf5,0xe7,0x73,0x23,0x21,0xc8,0x05,
            0xe1,0x66,0xdd,0xb3,0x58,0x69,0x63,0x56,0x0f,0xa1,0x31,0x95,0x17,0x07,0x3a,0x28
    };

    private static final int[] ISBOX = {
            0x80,0x00,0xb0,0x09,0x60,0xef,0xb9,0xfd,0x10,0x12,0x9f,0xe4,0x69,0xba,0xad,0xf8,
            0xc0,0x38,0xc2,0x65,0x4f,0x06,0x94,0xfc,0x19,0xde,0x6a,0x1b,0x5d,0x4e,0xa8,0x82,
            0x70,0xed,0xe8,0xec,0x72,0xb3,0x15,0xc3,0xff,0xab,0xb6,0x47,0x44,0x01,0xac,0x25,
            0xc9,0xfa,0x8e,0x41,0x1a,0x21,0xcb,0xd3,0x0d,0x6e,0xfe,0x26,0x58,0xda,0x32,0x0f,
            0x20,0xa9,0x9d,0x84,0x98,0x05,0x9c,0xbb,0x22,0x8c,0x63,0xe7,0xc5,0xe1,0x73,0xc6,
            0xaf,0x24,0x5b,0x87,0x66,0x27,0xf7,0x57,0xf4,0x96,0xb1,0xb7,0x5c,0x8b,0xd5,0x54,
            0x79,0xdf,0xaa,0xf6,0x3e,0xa3,0xf1,0x11,0xca,0xf5,0xd1,0x17,0x7b,0x93,0x83,0xbc,
            0xbd,0x52,0x1e,0xeb,0xae,0xcc,0xd6,0x35,0x08,0xc8,0x8a,0xb4,0xe2,0xcd,0xbf,0xd9,
            0xd0,0x50,0x59,0x3f,0x4d,0x62,0x34,0x0a,0x48,0x88,0xb5,0x56,0x4c,0x2e,0x6b,0x9e,
            0xd2,0x3d,0x3c,0x03,0x13,0xfb,0x97,0x51,0x75,0x4a,0x91,0x71,0x23,0xbe,0x76,0x2a,
            0x5f,0xf9,0xd4,0x55,0x0b,0xdc,0x37,0x31,0x16,0x74,0xd7,0x77,0xa7,0xe6,0x07,0xdb,
            0xa4,0x2f,0x46,0xf3,0x61,0x45,0x67,0xe3,0x0c,0xa2,0x3b,0x1c,0x85,0x18,0x04,0x1d,
            0x29,0xa0,0x8f,0xb2,0x5a,0xd8,0xa6,0x7e,0xee,0x8d,0x53,0x4b,0xa1,0x9a,0xc1,0x0e,
            0x7a,0x49,0xa5,0x2c,0x81,0xc4,0xc7,0x36,0x2b,0x7f,0x43,0x95,0x33,0xf2,0x6c,0x68,
            0x6d,0xf0,0x02,0x28,0xce,0xdd,0x9b,0xea,0x5e,0x99,0x7c,0x14,0x86,0xcf,0xe5,0x42,
            0xb8,0x40,0x78,0x2d,0x3a,0xe9,0x64,0x1f,0x92,0x90,0x7d,0x39,0x6f,0xe0,0x89,0x30
    };

    private static final int[] STATIC_KEY = {
            0x06,0x77,0x5f,0x87,0x91,0x8d,0xd4,0x23,
            0x00,0x5d,0xf1,0xd8,0xcf,0x0c,0x14,0x2b
    };
    private static final int[] MAGIC = {0x11,0x22,0x33,0x33,0x22,0x11};
    private static final int MASK = 0x9999;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled = false;
    private volatile BluetoothSocket activeSocket;

    public JieliSppBatteryReader(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void cancel() {
        cancelled = true;
        BluetoothSocket s = activeSocket;
        if (s != null) {
            try {
                s.close();
            } catch (Exception ignored) {
            }
            activeSocket = null;
        }
    }

    public void queryOnce(BluetoothDevice device, Callback callback) {
        if (device == null) return;
        cancelled = false;
        new Thread(() -> runQuery(device, callback), "jl-spp-bat").start();
    }

    private void runQuery(BluetoothDevice device, Callback callback) {
        BluetoothSocket socket = null;
        try {
            socket = connectSocket(device);
            if (socket == null || cancelled) return;
            activeSocket = socket;

            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();

            // Step 1: Send 0x00 + 16 random bytes
            byte[] step1 = new byte[17];
            step1[0] = 0x00;
            byte[] rand16 = new byte[16];
            new SecureRandom().nextBytes(rand16);
            System.arraycopy(rand16, 0, step1, 1, 16);
            out.write(step1);
            out.flush();

            // Step 2: Receive 17-byte device response (0x01 + enc16)
            byte[] step2 = readAvailable(in, 1200, 17);
            if (step2 == null || step2.length < 17 || cancelled) return;

            // Step 3: Send 0x02 + "pass"
            out.write(new byte[]{0x02, 0x70, 0x61, 0x73, 0x73});
            out.flush();

            // Step 4: Receive 17-byte device challenge (0x00 + challenge16)
            byte[] step4 = readAvailable(in, 1200, 17);
            if (step4 == null || step4.length < 17 || step4[0] != 0x00 || cancelled) return;

            // Step 5: Compute E1 on challenge16 and send 0x01 + enc16
            int[] challenge16 = new int[16];
            for (int i = 0; i < 16; i++) challenge16[i] = step4[i + 1] & 0xFF;
            int[] enc16 = computeE1(challenge16);
            byte[] step5 = new byte[17];
            step5[0] = 0x01;
            for (int i = 0; i < 16; i++) step5[i + 1] = (byte) enc16[i];
            out.write(step5);
            out.flush();

            // Step 6: Receive 0x02 + "pass"
            byte[] step6 = readAvailable(in, 1200, 5);
            if (step6 == null || step6.length < 5 || cancelled) return;

            // Query CMD_ADV_GET_INFO (0xC0) -> triggers FE DC BA 80 C2 00 13 ... with live L / R / Case!
            byte[] queryAdv = new byte[]{
                    (byte) 0xFE, (byte) 0xDC, (byte) 0xBA,
                    (byte) 0xC0, (byte) 0xC0, 0x00, 0x02, 0x02, (byte) 0xFF, (byte) 0xEF
            };
            out.write(queryAdv);
            out.flush();

            byte[] resp = readAvailable(in, 1500, 27);
            if (resp != null && !cancelled) {
                parseC2Packet(resp, callback);
            }
        } catch (Exception ignored) {
        } finally {
            activeSocket = null;
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private BluetoothSocket connectSocket(BluetoothDevice device) {
        UUID[] uuids = new UUID[]{UUID_SPP, UUID_JL_SPP};
        for (UUID uuid : uuids) {
            if (cancelled) return null;
            BluetoothSocket s = null;
            try {
                s = device.createInsecureRfcommSocketToServiceRecord(uuid);
                s.connect();
                return s;
            } catch (Exception e) {
                if (s != null) {
                    try {
                        s.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return null;
    }

    private byte[] readAvailable(InputStream in, long timeoutMs, int desiredMinBytes) {
        byte[] acc = new byte[512];
        int total = 0;
        long deadline = System.currentTimeMillis() + timeoutMs;
        try {
            while (!cancelled && System.currentTimeMillis() < deadline) {
                int avail = in.available();
                if (avail > 0) {
                    int toRead = Math.min(avail, acc.length - total);
                    int n = in.read(acc, total, toRead);
                    if (n > 0) total += n;
                    if (total >= desiredMinBytes) {
                        // Brief settle for any trailing bytes of the same frame
                        Thread.sleep(35);
                        int more = in.available();
                        if (more > 0 && total < acc.length) {
                            int n2 = in.read(acc, total, Math.min(more, acc.length - total));
                            if (n2 > 0) total += n2;
                        }
                        break;
                    }
                } else {
                    Thread.sleep(25);
                }
            }
        } catch (Exception ignored) {
        }
        if (total == 0) return null;
        byte[] out = new byte[total];
        System.arraycopy(acc, 0, out, 0, total);
        return out;
    }

    private void parseC2Packet(byte[] buf, Callback callback) {
        // Scan for FE DC BA [flag] C2 [lenHi] [lenLo] ... EF
        for (int i = 0; i + 26 < buf.length; i++) {
            if ((buf[i] & 0xFF) == 0xFE
                    && (buf[i + 1] & 0xFF) == 0xDC
                    && (buf[i + 2] & 0xFF) == 0xBA
                    && (buf[i + 4] & 0xFF) == 0xC2) {
                int len = ((buf[i + 5] & 0xFF) << 8) | (buf[i + 6] & 0xFF);
                if (len < 18 || i + 7 + len > buf.length) continue;

                // Verified live offsets inside 0xC2 payload (starts at i+7):
                // +0: seq, +1..2: VID (05 D6), +3..4: UID, +5..6: PID, +7: type,
                // +8..13: MAC (08 E4 DF A2 97 AB), +14: status,
                // +15: Left battery, +16: Right battery, +17: Case battery
                int p = i + 7;
                int rawL = buf[p + 15] & 0xFF;
                int rawR = buf[p + 16] & 0xFF;
                int rawC = buf[p + 17] & 0xFF;

                int left = rawL & 0x7F;
                boolean leftChg = (rawL & 0x80) != 0;
                int right = rawR & 0x7F;
                boolean rightChg = (rawR & 0x80) != 0;
                int caseBat = rawC & 0x7F;
                boolean caseChg = (rawC & 0x80) != 0;

                if (left > 100) left = 0;
                if (right > 100) right = 0;
                if (caseBat > 100) caseBat = 0;

                if (caseBat > 0) {
                    SharedPreferences prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                    prefs.edit()
                            .putInt(KEY_LAST_CASE_BAT, caseBat)
                            .putLong(KEY_LAST_CASE_TS, System.currentTimeMillis())
                            .apply();
                }

                int fL = left, fR = right, fC = caseBat;
                mainHandler.post(() -> callback.onBattery(fL, leftChg, fR, rightChg, fC, caseChg));
                return;
            }
        }
    }

    // ── Standard Jieli E1 (SAFER+) Auth Cipher ─────────────────────────────────

    private static int[] keySchedule(int[] data16) {
        int[] out = new int[272];
        System.arraycopy(data16, 0, out, 0, 16);
        int[] buf = new int[17];
        int cs = 0;
        for (int i = 0; i < 16; i++) {
            buf[i] = data16[i] & 0xFF;
            cs ^= buf[i];
        }
        buf[16] = cs & 0xFF;
        for (int rnd = 0; rnd < 16; rnd++) {
            for (int i = 0; i < 17; i++) {
                int b = buf[i];
                buf[i] = ((b << 3) | (b >>> 5)) & 0xFF;
            }
            int rp = (rnd + 1) % 17;
            for (int j = 0; j < 16; j++) {
                int tblIdx = 0xF + rnd * 16 - j;
                out[16 + rnd * 16 + j] = (KS_TABLE[tblIdx] + buf[rp]) & 0xFF;
                rp = (rp == 16) ? 0 : rp + 1;
            }
        }
        return out;
    }

    private static int[] fibonacciMix(int[] s) {
        long r16 = s[0], r17 = s[1], r3 = s[2], r4 = s[3],
                r5 = s[4], r6 = s[5], r7 = s[6], r19 = s[7],
                r20 = s[8], r21 = s[9], r22 = s[10], r23 = s[11],
                r24 = s[12], r25 = s[13], r26 = s[14], r27 = s[15], r28;
        final long M = 0xFFFFFFFFL;

        // Stage 1
        r28 = (r17 + r16 * 2) & M; r16 = (r17 + r16) & M;
        r17 = (r4 + r3 * 2) & M;   r3 = (r4 + r3) & M;
        r4 = (r6 + r5 * 2) & M;    r5 = (r6 + r5) & M;
        r6 = (r19 + r7 * 2) & M;   r7 = (r19 + r7) & M;
        r19 = (r21 + r20 * 2) & M; r20 = (r21 + r20) & M;
        r21 = (r23 + r22 * 2) & M; r22 = (r23 + r22) & M;
        r23 = (r25 + r24 * 2) & M; r24 = (r25 + r24) & M;
        r25 = (r27 + r26 * 2) & M; r26 = (r27 + r26) & M;

        // Stage 2
        r27 = (r22 + r19 * 2) & M; r19 = (r22 + r19) & M;
        r22 = (r26 + r23 * 2) & M; r23 = (r26 + r23) & M;
        r26 = (r16 + r17 * 2) & M; r16 = (r17 + r16) & M;
        r17 = (r5 + r6 * 2) & M;   r5 = (r6 + r5) & M;
        r6 = (r20 + r21 * 2) & M;  r20 = (r21 + r20) & M;
        r21 = (r24 + r25 * 2) & M; r24 = (r25 + r24) & M;
        r25 = (r7 + r28 * 2) & M;  r7 = (r7 + r28) & M;
        r28 = (r3 + r4 * 2) & M;   r3 = (r4 + r3) & M;

        // Stage 3
        r4 = (r24 + r6 * 2) & M;   r6 = (r24 + r6) & M;
        r24 = (r3 + r25 * 2) & M;  r3 = (r25 + r3) & M;
        r25 = (r19 + r22 * 2) & M; r19 = (r22 + r19) & M;
        r22 = (r16 + r17 * 2) & M; r16 = (r17 + r16) & M;
        r17 = (r20 + r21 * 2) & M; r20 = (r21 + r20) & M;
        r21 = (r7 + r28 * 2) & M;  r7 = (r7 + r28) & M;
        r28 = (r5 + r27 * 2) & M;  r5 = (r27 + r5) & M;
        r27 = (r23 + r26 * 2) & M; r23 = (r23 + r26) & M;

        // Stage 4
        r26 = (r7 + r17 * 2) & M;  r17 = (r17 + r7) & M;
        r7 = (r23 + r28 * 2) & M;  r23 = (r23 + r28) & M;
        r28 = (r6 + r24 * 2) & M;  r6 = (r6 + r24) & M;
        r24 = (r19 + r22 * 2) & M; r19 = (r19 + r22) & M;
        r22 = (r20 + r21 * 2) & M; r20 = (r20 + r21) & M;
        r21 = (r5 + r27 * 2) & M;  r5 = (r27 + r5) & M;
        r27 = (r16 + r4 * 2) & M;  r16 = (r4 + r16) & M;
        r4 = (r3 + r25 * 2) & M;   r3 = (r25 + r3) & M;

        return new int[]{
                (int)(r26 & 0xFF), (int)(r17 & 0xFF), (int)(r7 & 0xFF), (int)(r23 & 0xFF),
                (int)(r28 & 0xFF), (int)(r6 & 0xFF), (int)(r24 & 0xFF), (int)(r19 & 0xFF),
                (int)(r22 & 0xFF), (int)(r20 & 0xFF), (int)(r21 & 0xFF), (int)(r5 & 0xFF),
                (int)(r27 & 0xFF), (int)(r16 & 0xFF), (int)(r4 & 0xFF), (int)(r3 & 0xFF)
        };
    }

    private static int[] condMix(int[] state, int[] ek, int ekOff, int phase) {
        int[] res = new int[16];
        for (int i = 0; i < 16; i++) {
            boolean bitSet = ((1 << i) & MASK) != 0;
            int k = ek[ekOff + i];
            if (phase == 3) {
                res[i] = bitSet ? (state[i] ^ k) : ((k + state[i]) & 0xFF);
            } else {
                res[i] = bitSet ? ((k + state[i]) & 0xFF) : (state[i] ^ k);
            }
        }
        return res;
    }

    private static int[] sboxSub(int[] state) {
        int[] res = state.clone();
        int[] sPos = {0, 3, 4, 7, 8, 11, 12, 15};
        int[] iPos = {1, 2, 5, 6, 9, 10, 13, 14};
        for (int p : sPos) res[p] = SBOX[res[p] & 0xFF];
        for (int p : iPos) res[p] = ISBOX[res[p] & 0xFF];
        return res;
    }

    private static int[] blockCipher(int[] stateIn, int[] ek, int mode) {
        int[] s = stateIn.clone();
        s = condMix(sboxSub(condMix(s, ek, 0, 3)), ek, 16, 5);
        for (int x9 = 1; x9 <= 8; x9++) {
            s = fibonacciMix(s);
            int off = x9 * 32;
            if (x9 == 8) {
                s = condMix(s, ek, 256, 3);
                break;
            }
            if (mode != 0 && x9 == 2) {
                for (int i = 0; i < 16; i++) {
                    boolean bitSet = ((1 << i) & MASK) != 0;
                    s[i] = bitSet ? (s[i] ^ stateIn[i]) : ((stateIn[i] + s[i]) & 0xFF);
                }
            }
            s = condMix(sboxSub(condMix(s, ek, off, 3)), ek, off + 16, 5);
        }
        return s;
    }

    private static int[] computeE1(int[] input16) {
        int[] c = blockCipher(input16, keySchedule(STATIC_KEY), 0);
        for (int i = 0; i < 16; i++) {
            c[i] = (MAGIC[i % 6] + (c[i] ^ input16[i])) & 0xFF;
        }
        int[] obf = new int[]{
                (STATIC_KEY[0] - 0x17) & 0xFF, STATIC_KEY[1] ^ 0xE5,
                (STATIC_KEY[2] - 0x21) & 0xFF, STATIC_KEY[3] ^ 0xC1,
                (STATIC_KEY[4] - 0x4D) & 0xFF, STATIC_KEY[5] ^ 0xA7,
                (STATIC_KEY[6] - 0x6B) & 0xFF, STATIC_KEY[7] ^ 0x83,
                STATIC_KEY[8] ^ 0xE9, (STATIC_KEY[9] - 0x1B) & 0xFF,
                STATIC_KEY[10] ^ 0xDF, (STATIC_KEY[11] - 0x3F) & 0xFF,
                STATIC_KEY[12] ^ 0xB3, (STATIC_KEY[13] - 0x59) & 0xFF,
                STATIC_KEY[14] ^ 0x95, (STATIC_KEY[15] - 0x7D) & 0xFF
        };
        return blockCipher(c, keySchedule(obf), 1);
    }
}
