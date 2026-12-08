package com.example.resqmesh.emergency;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.example.resqmesh.LoginActivity;
import com.example.resqmesh.R;
import com.example.resqmesh.data.Emergency;
import com.example.resqmesh.data.EmergencyRepository;
import com.example.resqmesh.data.MedicalProfileStore;
import com.example.resqmesh.security.PacketCryptoEngine;
import com.example.resqmesh.ui.SignalWaveformView;
import com.example.resqmesh.ui.SosCircleTriggerView;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class SOSActivity extends AppCompatActivity {

    public static final String EXTRA_CATEGORY = "extra_emergency_category";
    public static final String EXTRA_SAFE_WALK_TIMEOUT = "extra_safe_walk_timeout";
    private static final int LOCATION_PERMISSION_REQUEST = 1001;

    private ChipGroup cgEmergencyType;
    private EditText etEmergencyMessage;
    private SosCircleTriggerView btnSosCircleTrigger;
    private TextView tvSosTimer;
    private TextView tvLocationStatus;
    private TextView tvTriggerHint;
    private TextView btnToggleStrobe;
    private TextView btnToggleSiren;
    private TextView btnOfflineSms;
    private SignalWaveformView waveformSos;

    private EmergencyRepository repository;
    private FusedLocationProviderClient fusedLocationClient;
    private FirebaseAuth auth;
    private CancellationTokenSource locationCancellationToken;
    private HardwareAlertController hardwareAlertController;
    private MedicalProfileStore medicalProfileStore;

    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private long activeStartMs = 0L;
    private boolean isSubmitting = false;
    private boolean isCancelledByUser = false;

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isSubmitting) {
                return;
            }
            long elapsedSec = Math.max(0L, (System.currentTimeMillis() - activeStartMs) / 1000L);
            long mins = elapsedSec / 60L;
            long secs = elapsedSec % 60L;
            tvSosTimer.setText(String.format(Locale.US, "%02d:%02d", mins, secs));
            timerHandler.postDelayed(this, 250L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        auth = FirebaseAuth.getInstance();

        FirebaseUser user = auth.getCurrentUser();

        if (user == null || !user.isEmailVerified()) {
            openLogin();
            return;
        }

        setContentView(R.layout.activity_sos);

        repository = new EmergencyRepository(this);
        hardwareAlertController = new HardwareAlertController(this);
        medicalProfileStore = new MedicalProfileStore(this);

        fusedLocationClient =
                LocationServices.getFusedLocationProviderClient(this);

        ImageButton btnSosBack = findViewById(R.id.btnSosBack);
        cgEmergencyType = findViewById(R.id.cgEmergencyType);
        etEmergencyMessage = findViewById(R.id.etEmergencyMessage);
        btnSosCircleTrigger = findViewById(R.id.btnSosCircleTrigger);
        tvSosTimer = findViewById(R.id.tvSosTimer);
        tvLocationStatus = findViewById(R.id.tvLocationStatus);
        tvTriggerHint = findViewById(R.id.tvTriggerHint);
        btnToggleStrobe = findViewById(R.id.btnToggleStrobe);
        btnToggleSiren = findViewById(R.id.btnToggleSiren);
        btnOfflineSms = findViewById(R.id.btnOfflineSms);
        waveformSos = findViewById(R.id.waveformSos);

        waveformSos.setCompactMode(false);
        waveformSos.setActive(true);

        applyPreselectedCategory(getIntent());
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_SAFE_WALK_TIMEOUT, false)) {
            tvSosTimer.setText("TIMEOUT");
            tvLocationStatus.setText("SAFE WALK ESCORT EXPIRED — TAP TRIGGER TO SEND SOS");
            if (etEmergencyMessage.getText() == null || etEmergencyMessage.getText().toString().trim().isEmpty()) {
                etEmergencyMessage.setText("SAFE_WALK_TIMEOUT: Escort countdown reached 00:00 without PIN cancellation.");
            }
            waveformSos.setEmergencyColor(true);
        }

        btnSosBack.setOnClickListener(v -> finish());
        btnSosCircleTrigger.setOnClickListener(v -> toggleSosDispatch());
        btnToggleStrobe.setOnClickListener(v -> toggleStrobe());
        btnToggleSiren.setOnClickListener(v -> toggleSiren());
        btnOfflineSms.setOnClickListener(v -> triggerOfflineSms());
    }

    private void toggleStrobe() {
        if (hardwareAlertController.isStrobeRunning()) {
            hardwareAlertController.stopStrobe();
            updateHardwarePillState(btnToggleStrobe, false, "SOS Strobe");
        } else {
            boolean started = hardwareAlertController.startStrobe();
            if (started) {
                updateHardwarePillState(btnToggleStrobe, true, "Strobe ON");
            } else {
                updateHardwarePillState(btnToggleStrobe, false, "SOS Strobe");
                Toast.makeText(this, "Camera flash unit unavailable on this device.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void toggleSiren() {
        if (hardwareAlertController.isSirenRunning()) {
            hardwareAlertController.stopSiren();
            updateHardwarePillState(btnToggleSiren, false, "Acoustic Siren");
        } else {
            hardwareAlertController.startSiren();
            updateHardwarePillState(btnToggleSiren, true, "Siren ON");
        }
    }

    private void updateHardwarePillState(TextView pill, boolean active, String label) {
        pill.setText(label);
        if (active) {
            pill.setBackgroundResource(R.drawable.bg_pill_accent);
            pill.setTextColor(ContextCompat.getColor(this, R.color.text_ivory));
        } else {
            pill.setBackgroundResource(R.drawable.bg_pill_neutral_bordeaux);
            pill.setTextColor(ContextCompat.getColor(this, R.color.text_taupe));
        }
    }

    private void triggerOfflineSms() {
        String type = getSelectedCategory();
        MedicalProfileStore.MedicalProfile ice = medicalProfileStore.loadProfile();
        String tempId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();

        boolean hasLocPerm = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (!hasLocPerm) {
            launchSmsWithCoords(type, tempId, now, null, null, ice);
            return;
        }

        try {
            fusedLocationClient.getLastLocation().addOnCompleteListener(task -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Location loc = task.isSuccessful() ? task.getResult() : null;
                Double lat = loc != null ? loc.getLatitude() : null;
                Double lon = loc != null ? loc.getLongitude() : null;
                launchSmsWithCoords(type, tempId, now, lat, lon, ice);
            });
        } catch (SecurityException e) {
            launchSmsWithCoords(type, tempId, now, null, null, ice);
        }
    }

    private void launchSmsWithCoords(
            String type,
            String eventId,
            long timestamp,
            Double lat,
            Double lon,
            MedicalProfileStore.MedicalProfile ice) {
        String fullHash = PacketCryptoEngine.computeSignature(eventId, type, lat, lon, timestamp);
        String shortSig = PacketCryptoEngine.shortSignature(fullHash);
        String body = HardwareAlertController.buildOfflineSmsBody(
                type, shortSig, lat, lon, ice.bloodGroup);

        boolean opened = HardwareAlertController.openOfflineSmsComposer(this, ice.emergencyContact, body);
        if (!opened) {
            Toast.makeText(this, "No SMS app available on this device.", Toast.LENGTH_SHORT).show();
        }
    }

    private void applyPreselectedCategory(Intent intent) {
        if (intent == null) {
            return;
        }
        String category = intent.getStringExtra(EXTRA_CATEGORY);
        if (category == null) {
            return;
        }
        switch (category) {
            case "Medical":
                cgEmergencyType.check(R.id.chipMedical);
                break;
            case "Accident":
                cgEmergencyType.check(R.id.chipAccident);
                break;
            case "Fire":
                cgEmergencyType.check(R.id.chipFire);
                break;
            case "Harassment":
                cgEmergencyType.check(R.id.chipHarassment);
                break;
            case "Other":
                cgEmergencyType.check(R.id.chipOther);
                break;
            default:
                break;
        }
    }

    private String getSelectedCategory() {
        int selectedId = cgEmergencyType.getCheckedChipId();
        Chip selectedChip = findViewById(selectedId);
        return selectedChip != null ? selectedChip.getText().toString() : "Other";
    }

    private void toggleSosDispatch() {
        if (isSubmitting) {
            cancelActiveDispatch();
        } else {
            requestLocation();
        }
    }

    private void cancelActiveDispatch() {
        isCancelledByUser = true;
        isSubmitting = false;
        if (locationCancellationToken != null) {
            locationCancellationToken.cancel();
        }
        timerHandler.removeCallbacks(timerRunnable);
        btnSosCircleTrigger.setActive(false);
        waveformSos.setEmergencyColor(false);
        tvSosTimer.setText("READY");
        tvLocationStatus.setText("GPS: DISPATCH CANCELLED");
        tvTriggerHint.setText("Tap once to send Emergency SOS");
    }

    private void requestLocation() {
        isCancelledByUser = false;
        isSubmitting = true;
        activeStartMs = System.currentTimeMillis();
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.post(timerRunnable);

        btnSosCircleTrigger.setActive(true);
        waveformSos.setEmergencyColor(true);
        tvTriggerHint.setText("Dispatching SOS... Tap to cancel");

        boolean fine = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;

        boolean coarse = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;

        if (fine || coarse) {
            getCurrentLocation();
        } else {
            tvLocationStatus.setText("GPS: REQUESTING PERMISSION...");

            requestPermissions(
                    new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    },
                    LOCATION_PERMISSION_REQUEST
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            if (isCancelledByUser) {
                return;
            }

            boolean granted = false;

            for (int result : grantResults) {
                if (result == PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }

            if (granted) {
                getCurrentLocation();
            } else {
                tvLocationStatus.setText("GPS: DENIED (SAVING WITHOUT COORDINATES)");
                saveEmergency(null, null);
            }
        }
    }

    private void getCurrentLocation() {

        tvLocationStatus.setText("GPS: ACQUIRING HIGH-ACCURACY FIX...");

        try {
            if (locationCancellationToken != null) {
                locationCancellationToken.cancel();
            }
            locationCancellationToken = new CancellationTokenSource();

            fusedLocationClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    locationCancellationToken.getToken()
            ).addOnCompleteListener(task -> {
                if (isFinishing() || isDestroyed() || isCancelledByUser) {
                    return;
                }

                Location location = null;

                if (task.isSuccessful()) {
                    location = task.getResult();
                }

                if (location != null) {
                    tvLocationStatus.setText(String.format(
                            Locale.US,
                            "GPS: %.5f, %.5f",
                            location.getLatitude(),
                            location.getLongitude()
                    ));
                    saveEmergency(
                            location.getLatitude(),
                            location.getLongitude()
                    );
                } else {
                    getLastKnownLocation();
                }
            });

        } catch (SecurityException e) {
            tvLocationStatus.setText("GPS: UNAVAILABLE (SAVING WITHOUT COORDINATES)");
            saveEmergency(null, null);
        }
    }

    private void getLastKnownLocation() {

        try {
            fusedLocationClient.getLastLocation()
                    .addOnCompleteListener(task -> {
                        if (isFinishing() || isDestroyed() || isCancelledByUser) {
                            return;
                        }

                        Location location = null;

                        if (task.isSuccessful()) {
                            location = task.getResult();
                        }

                        if (location != null) {
                            tvLocationStatus.setText(String.format(
                                    Locale.US,
                                    "GPS: %.5f, %.5f (CACHED)",
                                    location.getLatitude(),
                                    location.getLongitude()
                            ));
                            saveEmergency(
                                    location.getLatitude(),
                                    location.getLongitude()
                            );
                        } else {
                            tvLocationStatus.setText("GPS: UNAVAILABLE (SAVING WITHOUT COORDINATES)");
                            saveEmergency(null, null);
                        }
                    });

        } catch (SecurityException e) {
            saveEmergency(null, null);
        }
    }

    private void saveEmergency(Double latitude, Double longitude) {
        if (isCancelledByUser) {
            return;
        }

        FirebaseUser user = auth.getCurrentUser();

        if (user == null || !user.isEmailVerified()) {
            isSubmitting = false;
            timerHandler.removeCallbacks(timerRunnable);
            openLogin();
            return;
        }

        String type = getSelectedCategory();

        String rawMessage = etEmergencyMessage.getText() != null
                ? etEmergencyMessage.getText().toString().trim()
                : "";

        if (rawMessage.isEmpty()) {
            rawMessage = "Emergency assistance requested.";
        }

        MedicalProfileStore.MedicalProfile ice = medicalProfileStore.loadProfile();
        String iceSummary = ice.buildIceSummary();
        String message = iceSummary.isEmpty()
                ? rawMessage
                : rawMessage + " [" + iceSummary + "]";
        if (message.length() > 500) {
            message = message.substring(0, 500);
        }

        Emergency emergency = new Emergency(
                UUID.randomUUID().toString(),
                user.getUid(),
                type,
                message,
                latitude,
                longitude,
                System.currentTimeMillis(),
                "ACTIVE",
                false,
                "ANDROID_APP"
        );

        tvLocationStatus.setText(
                latitude != null && longitude != null
                        ? String.format(Locale.US, "GPS: %.5f, %.5f • SAVING...", latitude, longitude)
                        : "SAVING EMERGENCY LOCALLY..."
        );

        repository.insertEmergency(emergency,
                new EmergencyRepository.Callback<Void>() {

                    @Override
                    public void onSuccess(Void result) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        scheduleSynchronization(user.getUid());

                        isSubmitting = false;
                        timerHandler.removeCallbacks(timerRunnable);
                        btnSosCircleTrigger.setActive(false);
                        waveformSos.setEmergencyColor(false);

                        String shortSig = PacketCryptoEngine.shortSignature(
                                PacketCryptoEngine.computeSignature(emergency));
                        tvSosTimer.setText("SENT");
                        tvTriggerHint.setText("Saved locally • SHA-256: " + shortSig);
                        tvLocationStatus.setText(
                                latitude != null && longitude != null
                                        ? String.format(Locale.US, "GPS LOCKED: %.5f, %.5f", latitude, longitude)
                                        : "EMERGENCY RECORDED OFFLINE"
                        );

                        Toast.makeText(
                                SOSActivity.this,
                                "Emergency record created successfully.",
                                Toast.LENGTH_LONG
                        ).show();

                        new AlertDialog.Builder(SOSActivity.this)
                                .setTitle("SOS Recorded")
                                .setMessage(
                                        "Your signed emergency record (" + shortSig
                                                + ") has been saved on this device. Cloud synchronization is queued."
                                )
                                .setPositiveButton("OK", (dialog, which) ->
                                        finish())
                                .show();
                    }

                    @Override
                    public void onError(Exception error) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        isSubmitting = false;
                        timerHandler.removeCallbacks(timerRunnable);
                        btnSosCircleTrigger.setActive(false);
                        waveformSos.setEmergencyColor(false);
                        tvSosTimer.setText("READY");
                        tvTriggerHint.setText("Tap once to retry Emergency SOS");

                        Toast.makeText(
                                SOSActivity.this,
                                "Could not save emergency: " +
                                        error.getMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }

    private void scheduleSynchronization(String userId) {

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        Data input = new Data.Builder()
                .putString(EmergencySyncWorker.KEY_USER_ID, userId)
                .build();

        OneTimeWorkRequest syncRequest =
                new OneTimeWorkRequest.Builder(
                        EmergencySyncWorker.class)
                        .setConstraints(constraints)
                        .setInputData(input)
                        .setBackoffCriteria(
                                androidx.work.BackoffPolicy.EXPONENTIAL,
                                OneTimeWorkRequest.MIN_BACKOFF_MILLIS,
                                TimeUnit.MILLISECONDS)
                        .build();

        WorkManager.getInstance(this).enqueueUniqueWork(
                "resqmesh_emergency_sync_" + userId,
                ExistingWorkPolicy.REPLACE,
                syncRequest
        );
    }

    @Override
    protected void onPause() {
        if (hardwareAlertController != null) {
            hardwareAlertController.release();
        }
        if (btnToggleStrobe != null) {
            updateHardwarePillState(btnToggleStrobe, false, "SOS Strobe");
        }
        if (btnToggleSiren != null) {
            updateHardwarePillState(btnToggleSiren, false, "Acoustic Siren");
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        timerHandler.removeCallbacksAndMessages(null);
        if (locationCancellationToken != null) {
            locationCancellationToken.cancel();
        }
        if (hardwareAlertController != null) {
            hardwareAlertController.release();
        }
        super.onDestroy();
    }

    private void openLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
