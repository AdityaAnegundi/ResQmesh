package com.example.resqmesh.emergency;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Hardware emergency suite controller for Morse SOS torch strobe,
 * alternating acoustic siren, and permission-free Offline SMS composer.
 */
public class HardwareAlertController {

    public static final class MorseStep {
        public final boolean torchOn;
        public final long durationMs;

        public MorseStep(boolean torchOn, long durationMs) {
            this.torchOn = torchOn;
            this.durationMs = durationMs;
        }
    }

    private static final long DOT_MS = 180L;
    private static final long DASH_MS = 540L;
    private static final long INTRA_GAP_MS = 180L;
    private static final long LETTER_GAP_MS = 360L;
    private static final long WORD_GAP_MS = 900L;

    private static final MorseStep[] MORSE_SOS_SEQUENCE = new MorseStep[]{
            // S (...)
            new MorseStep(true, DOT_MS), new MorseStep(false, INTRA_GAP_MS),
            new MorseStep(true, DOT_MS), new MorseStep(false, INTRA_GAP_MS),
            new MorseStep(true, DOT_MS), new MorseStep(false, LETTER_GAP_MS),
            // O (---)
            new MorseStep(true, DASH_MS), new MorseStep(false, INTRA_GAP_MS),
            new MorseStep(true, DASH_MS), new MorseStep(false, INTRA_GAP_MS),
            new MorseStep(true, DASH_MS), new MorseStep(false, LETTER_GAP_MS),
            // S (...)
            new MorseStep(true, DOT_MS), new MorseStep(false, INTRA_GAP_MS),
            new MorseStep(true, DOT_MS), new MorseStep(false, INTRA_GAP_MS),
            new MorseStep(true, DOT_MS), new MorseStep(false, WORD_GAP_MS)
    };

    private final Context appContext;
    private final CameraManager cameraManager;
    private String flashCameraId;

    private HandlerThread strobeThread;
    private Handler strobeHandler;
    private volatile boolean strobeRunning = false;
    private int strobeStepIndex = 0;

    private volatile boolean sirenRunning = false;
    private Thread sirenThread;
    private AudioTrack activeAudioTrack;

    public HardwareAlertController(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.cameraManager = (CameraManager) appContext.getSystemService(Context.CAMERA_SERVICE);
        this.flashCameraId = findFlashCameraId();
    }

    @NonNull
    public static MorseStep[] getMorseSosSequence() {
        return MORSE_SOS_SEQUENCE.clone();
    }

    @Nullable
    private String findFlashCameraId() {
        if (cameraManager == null) {
            return null;
        }
        try {
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Boolean hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer lensFacing = chars.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash)
                        && (lensFacing == null || lensFacing == CameraCharacteristics.LENS_FACING_BACK)) {
                    return id;
                }
            }
            for (String id : cameraManager.getCameraIdList()) {
                Boolean hasFlash = cameraManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(hasFlash)) {
                    return id;
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    public boolean isStrobeRunning() {
        return strobeRunning;
    }

    public boolean isSirenRunning() {
        return sirenRunning;
    }

    public boolean hasFlashUnit() {
        return flashCameraId != null;
    }

    /**
     * Starts flashing Morse SOS (... --- ...) via CameraManager.setTorchMode on a background Handler.
     * Returns false gracefully if no flash unit is available.
     */
    public synchronized boolean startStrobe() {
        if (flashCameraId == null) {
            flashCameraId = findFlashCameraId();
        }
        if (cameraManager == null || flashCameraId == null) {
            return false;
        }
        if (strobeRunning) {
            return true;
        }

        strobeThread = new HandlerThread("ResQMeshMorseStrobe");
        strobeThread.start();
        strobeHandler = new Handler(strobeThread.getLooper());
        strobeRunning = true;
        strobeStepIndex = 0;

        strobeHandler.post(strobeRunnable);
        return true;
    }

    private final Runnable strobeRunnable = new Runnable() {
        @Override
        public void run() {
            if (!strobeRunning || cameraManager == null || flashCameraId == null) {
                return;
            }
            MorseStep step = MORSE_SOS_SEQUENCE[strobeStepIndex];
            strobeStepIndex = (strobeStepIndex + 1) % MORSE_SOS_SEQUENCE.length;

            try {
                cameraManager.setTorchMode(flashCameraId, step.torchOn);
            } catch (Exception e) {
                stopStrobe();
                return;
            }

            Handler handler = strobeHandler;
            if (strobeRunning && handler != null) {
                handler.postDelayed(this, step.durationMs);
            }
        }
    };

    public synchronized void stopStrobe() {
        strobeRunning = false;
        if (strobeHandler != null) {
            strobeHandler.removeCallbacksAndMessages(null);
            strobeHandler = null;
        }
        if (strobeThread != null) {
            strobeThread.quitSafely();
            strobeThread = null;
        }
        if (cameraManager != null && flashCameraId != null) {
            try {
                cameraManager.setTorchMode(flashCameraId, false);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Plays an alternating high-visibility two-tone emergency siren using AudioTrack
     * until stopSiren() or release() is called.
     */
    public synchronized void startSiren() {
        if (sirenRunning) {
            return;
        }
        sirenRunning = true;
        sirenThread = new Thread(() -> {
            final int sampleRate = 22050;
            final int toneSamples = sampleRate / 4; // 250ms per tone step
            short[] buffer = new short[toneSamples * 2];

            // Generate alternating 920Hz / 660Hz smooth emergency tone pair
            for (int i = 0; i < toneSamples; i++) {
                double angle = 2.0 * Math.PI * i * 920.0 / sampleRate;
                buffer[i] = (short) (Math.sin(angle) * 24000);
            }
            for (int i = 0; i < toneSamples; i++) {
                double angle = 2.0 * Math.PI * i * 660.0 / sampleRate;
                buffer[toneSamples + i] = (short) (Math.sin(angle) * 24000);
            }

            int minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
            );
            int bufBytes = Math.max(minBuf, buffer.length * 2);

            AudioTrack track = null;
            try {
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setBufferSizeInBytes(bufBytes)
                        .build();

                synchronized (HardwareAlertController.this) {
                    if (!sirenRunning) {
                        track.release();
                        return;
                    }
                    activeAudioTrack = track;
                }

                track.play();
                while (sirenRunning) {
                    int written = track.write(buffer, 0, buffer.length);
                    if (written < 0) {
                        break;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (track != null) {
                    try {
                        track.pause();
                        track.flush();
                        track.release();
                    } catch (Exception ignored) {
                    }
                }
                synchronized (HardwareAlertController.this) {
                    if (activeAudioTrack == track) {
                        activeAudioTrack = null;
                    }
                }
            }
        }, "ResQMeshSiren");
        sirenThread.start();
    }

    public synchronized void stopSiren() {
        sirenRunning = false;
        if (activeAudioTrack != null) {
            try {
                activeAudioTrack.pause();
                activeAudioTrack.flush();
            } catch (Exception ignored) {
            }
        }
        if (sirenThread != null) {
            sirenThread.interrupt();
            sirenThread = null;
        }
    }

    public void release() {
        stopStrobe();
        stopSiren();
    }

    @NonNull
    public static String buildOfflineSmsBody(
            @NonNull String type,
            @NonNull String shortSignature,
            @Nullable Double latitude,
            @Nullable Double longitude,
            @Nullable String bloodGroup) {
        StringBuilder body = new StringBuilder();
        body.append("[ResQMesh SOS] ").append(type.toUpperCase(Locale.ROOT));
        body.append(" | ID: ").append(shortSignature);
        if (bloodGroup != null && !bloodGroup.isEmpty()) {
            body.append(" | Blood: ").append(bloodGroup);
        }
        if (latitude != null && longitude != null) {
            body.append(String.format(
                    Locale.US,
                    " | Location: https://maps.google.com/?q=%.6f,%.6f",
                    latitude,
                    longitude
            ));
        } else {
            body.append(" | GPS: Unavailable");
        }
        return body.toString();
    }

    public static boolean openOfflineSmsComposer(
            @NonNull Context context,
            @Nullable String icePhone,
            @NonNull String smsBody) {
        String target = icePhone != null ? icePhone.trim() : "";
        Uri smsUri = Uri.parse("smsto:" + Uri.encode(target));
        Intent intent = new Intent(Intent.ACTION_SENDTO, smsUri);
        intent.putExtra("sms_body", smsBody);
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}
