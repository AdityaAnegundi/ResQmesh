package com.example.resqmesh;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.example.resqmesh.data.EmergencyRepository;
import com.example.resqmesh.data.MedicalProfileActivity;
import com.example.resqmesh.data.MedicalProfileStore;
import com.example.resqmesh.emergency.EmergencyHistoryActivity;
import com.example.resqmesh.emergency.SOSActivity;
import com.example.resqmesh.emergency.SafeWalkActivity;
import com.example.resqmesh.geo.SafeZoneActivity;
import com.example.resqmesh.nearby.NearbyActivity;
import com.example.resqmesh.security.PacketCryptoEngine;
import com.example.resqmesh.ui.SignalWaveformView;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private static final int LOCATION_PERMISSION_REQUEST = 1002;
    private static final float SHAKE_THRESHOLD_G = 2.4f;
    private static final long SHAKE_WINDOW_MS = 1500L;
    private static final long SHAKE_DEBOUNCE_MS = 220L;

    private FirebaseAuth auth;
    private EmergencyRepository repository;
    private FusedLocationProviderClient fusedLocationClient;
    private CancellationTokenSource locationCancellationToken;
    private AlertDialog activeLocationDialog;
    private BottomSheetDialog sosBottomSheet;
    private BottomSheetDialog diagnosticsSheet;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private boolean shakeSosEnabled = false;
    private int shakeCount = 0;
    private long firstShakeTimeMs = 0L;
    private long lastShakeTimeMs = 0L;

    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private TextView tvGhostClock;
    private TextView tvGhostDate;
    private TextView tvDashboardGpsBadge;
    private TextView tvDashboardGpsStatus;
    private ImageView ivHeroSosOrb;
    private ObjectAnimator heroBreathAnimator;
    private View ghostModeOverlay;
    private boolean isGhostMode = false;

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateGhostClock();
            clockHandler.postDelayed(this, 15000L);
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

        setContentView(R.layout.activity_main);

        repository = new EmergencyRepository(this);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }

        TextView tvGreeting = findViewById(R.id.tvGreeting);
        ImageButton btnProfile = findViewById(R.id.btnProfile);
        ImageButton btnGhostMode = findViewById(R.id.btnGhostMode);
        ivHeroSosOrb = findViewById(R.id.ivHeroSosOrb);
        View cardMeshSignal = findViewById(R.id.cardMeshSignal);
        View cardNearbyGps = findViewById(R.id.cardNearbyGps);
        SignalWaveformView waveformDashboard = findViewById(R.id.waveformDashboard);
        tvDashboardGpsBadge = findViewById(R.id.tvDashboardGpsBadge);
        tvDashboardGpsStatus = findViewById(R.id.tvDashboardGpsStatus);

        View btnQuickSafeWalk = findViewById(R.id.btnQuickSafeWalk);
        View btnQuickSafeZone = findViewById(R.id.btnQuickSafeZone);
        View btnQuickMedicalVault = findViewById(R.id.btnQuickMedicalVault);
        View btnQuickDiagnostics = findViewById(R.id.btnQuickDiagnostics);
        MaterialSwitch switchShakeSos = findViewById(R.id.switchShakeSos);

        View navNearby = findViewById(R.id.navNearby);
        View navHistory = findViewById(R.id.navHistory);
        View navSos = findViewById(R.id.navSos);

        ghostModeOverlay = findViewById(R.id.ghostModeOverlay);
        View ghostTriggerView = findViewById(R.id.ghostTriggerView);
        tvGhostClock = findViewById(R.id.tvGhostClock);
        tvGhostDate = findViewById(R.id.tvGhostDate);

        String displayUser = user.getDisplayName() != null && !user.getDisplayName().isEmpty()
                ? user.getDisplayName()
                : (user.getEmail() != null ? user.getEmail() : "Responder");
        tvGreeting.setText("Hi, " + displayUser + "!");

        waveformDashboard.setCompactMode(true);
        waveformDashboard.setActive(true);

        startHeroBreathingAnimation();

        ivHeroSosOrb.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            v.animate()
                    .scaleX(0.93f)
                    .scaleY(0.93f)
                    .setDuration(80L)
                    .withEndAction(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120L).start();
                            showSosBottomSheet();
                        }
                    })
                    .start();
        });

        cardMeshSignal.setOnClickListener(v ->
                startActivity(new Intent(this, NearbyActivity.class)));

        cardNearbyGps.setOnClickListener(v -> openLocationTelemetry());

        btnQuickSafeWalk.setOnClickListener(v ->
                startActivity(new Intent(this, SafeWalkActivity.class)));

        btnQuickSafeZone.setOnClickListener(v ->
                startActivity(new Intent(this, SafeZoneActivity.class)));

        btnQuickMedicalVault.setOnClickListener(v ->
                startActivity(new Intent(this, MedicalProfileActivity.class)));

        btnQuickDiagnostics.setOnClickListener(v -> showDiagnosticsSheet());

        switchShakeSos.setOnCheckedChangeListener((buttonView, isChecked) -> {
            shakeSosEnabled = isChecked;
            if (isChecked) {
                if (accelerometer == null) {
                    buttonView.setChecked(false);
                    shakeSosEnabled = false;
                    showMessage("Accelerometer sensor unavailable on this device.");
                    return;
                }
                registerShakeListener();
                showMessage("Shake-to-SOS armed (3 strong shakes within 1.5s).");
            } else {
                unregisterShakeListener();
            }
        });

        navNearby.setOnClickListener(v ->
                startActivity(new Intent(this, NearbyActivity.class)));

        navHistory.setOnClickListener(v ->
                startActivity(new Intent(this, EmergencyHistoryActivity.class)));

        navSos.setOnClickListener(v ->
                startActivity(new Intent(this, SOSActivity.class)));

        btnProfile.setOnClickListener(v -> showProfile());

        btnGhostMode.setOnClickListener(v -> setGhostModeEnabled(true));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isGhostMode) {
                    setGhostModeEnabled(false);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });

        // Triple tap gesture anywhere on the ghost decoy silently triggers SOS with haptic feedback
        GestureDetector gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private int tapCount = 0;
            private long lastTapTime = 0;

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastTapTime > 650) {
                    tapCount = 0;
                }
                tapCount++;
                lastTapTime = currentTime;

                if (tapCount >= 3) {
                    tapCount = 0;
                    ghostTriggerView.performHapticFeedback(
                            HapticFeedbackConstants.LONG_PRESS,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                    );
                    setGhostModeEnabled(false);
                    startActivity(new Intent(MainActivity.this, SOSActivity.class));
                }
                return true;
            }
        });

        ghostTriggerView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return true;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (shakeSosEnabled) {
            registerShakeListener();
        }
    }

    @Override
    protected void onPause() {
        unregisterShakeListener();
        super.onPause();
    }

    private void registerShakeListener() {
        if (sensorManager != null && accelerometer != null) {
            sensorManager.unregisterListener(this);
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    private void unregisterShakeListener() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        shakeCount = 0;
        firstShakeTimeMs = 0L;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!shakeSosEnabled || event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) {
            return;
        }
        float gx = event.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = event.values[1] / SensorManager.GRAVITY_EARTH;
        float gz = event.values[2] / SensorManager.GRAVITY_EARTH;
        float gForce = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);

        if (gForce < SHAKE_THRESHOLD_G) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastShakeTimeMs < SHAKE_DEBOUNCE_MS) {
            return;
        }
        lastShakeTimeMs = now;

        if (shakeCount == 0 || (now - firstShakeTimeMs) > SHAKE_WINDOW_MS) {
            shakeCount = 1;
            firstShakeTimeMs = now;
            return;
        }

        shakeCount++;
        if (shakeCount >= 3) {
            shakeCount = 0;
            firstShakeTimeMs = 0L;
            if (ivHeroSosOrb != null) {
                ivHeroSosOrb.performHapticFeedback(
                        HapticFeedbackConstants.LONG_PRESS,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                );
            }
            if (isGhostMode) {
                setGhostModeEnabled(false);
                startActivity(new Intent(MainActivity.this, SOSActivity.class));
            } else {
                showSosBottomSheet();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // No-op
    }

    private void startHeroBreathingAnimation() {
        if (ivHeroSosOrb == null) {
            return;
        }
        heroBreathAnimator = ObjectAnimator.ofPropertyValuesHolder(
                ivHeroSosOrb,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1.0f, 1.045f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1.0f, 1.045f)
        );
        heroBreathAnimator.setDuration(1800L);
        heroBreathAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        heroBreathAnimator.setRepeatMode(ValueAnimator.REVERSE);
        heroBreathAnimator.setRepeatCount(ValueAnimator.INFINITE);
        heroBreathAnimator.start();
    }

    private void showSosBottomSheet() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (sosBottomSheet != null && sosBottomSheet.isShowing()) {
            return;
        }

        sosBottomSheet = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_sos_trigger, null);
        sosBottomSheet.setContentView(sheetView);

        ChipGroup cgQuickSosCategory = sheetView.findViewById(R.id.cgQuickSosCategory);
        MaterialButton btnOpenSosScreen = sheetView.findViewById(R.id.btnOpenSosScreen);
        MaterialButton btnCancelBottomSheet = sheetView.findViewById(R.id.btnCancelBottomSheet);

        btnOpenSosScreen.setOnClickListener(v -> {
            int checkedId = cgQuickSosCategory.getCheckedChipId();
            Chip selectedChip = sheetView.findViewById(checkedId);
            String category = selectedChip != null ? selectedChip.getText().toString() : "Medical";

            sosBottomSheet.dismiss();
            Intent intent = new Intent(MainActivity.this, SOSActivity.class);
            intent.putExtra(SOSActivity.EXTRA_CATEGORY, category);
            startActivity(intent);
        });

        btnCancelBottomSheet.setOnClickListener(v -> sosBottomSheet.dismiss());
        sosBottomSheet.show();
    }

    private void showDiagnosticsSheet() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (diagnosticsSheet != null && diagnosticsSheet.isShowing()) {
            diagnosticsSheet.dismiss();
        }

        diagnosticsSheet = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_diagnostics, null);
        diagnosticsSheet.setContentView(sheetView);

        TextView tvDiagReport = sheetView.findViewById(R.id.tvDiagReport);
        MaterialButton btnCloseDiagnostics = sheetView.findViewById(R.id.btnCloseDiagnostics);
        btnCloseDiagnostics.setOnClickListener(v -> diagnosticsSheet.dismiss());

        FirebaseUser user = auth.getCurrentUser();
        String uid = user != null ? user.getUid() : "";
        String authStatus = (user != null && user.isEmailVerified())
                ? "VERIFIED (" + (user.getEmail() != null ? user.getEmail() : uid) + ")"
                : "UNVERIFIED";

        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean gpsProviderOn = lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        boolean finePerm = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        String gpsSummary = (gpsProviderOn ? "ENABLED" : "OFF")
                + " | Perm: " + (finePerm ? "GRANTED" : "MISSING");

        String accelSummary = accelerometer != null
                ? "READY (" + accelerometer.getName() + ")"
                : "UNAVAILABLE";

        PacketCryptoEngine.TelemetrySnapshot telemetry = PacketCryptoEngine.captureTelemetry(this);
        String batterySummary = (telemetry.batteryPercent >= 0 ? telemetry.batteryPercent + "%" : "N/A")
                + (telemetry.isCharging ? " (Charging)" : "")
                + " | Net: " + telemetry.networkTransport;

        MedicalProfileStore.MedicalProfile ice = new MedicalProfileStore(this).loadProfile();
        String iceSummary = ice.isConfigured() ? ice.buildIceSummary() : "NOT CONFIGURED";

        renderDiagnosticsText(tvDiagReport, authStatus, "Querying...", "Checking...",
                gpsSummary, accelSummary, batterySummary, iceSummary);

        if (repository != null && !uid.isEmpty()) {
            repository.getEmergencyCount(uid, new EmergencyRepository.Callback<Integer>() {
                @Override
                public void onSuccess(Integer count) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    String syncQueueState = checkWorkManagerState(uid);
                    renderDiagnosticsText(
                            tvDiagReport,
                            authStatus,
                            count + " local records",
                            syncQueueState,
                            gpsSummary,
                            accelSummary,
                            batterySummary,
                            iceSummary
                    );
                }

                @Override
                public void onError(Exception error) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    renderDiagnosticsText(
                            tvDiagReport,
                            authStatus,
                            "Error reading Room DB",
                            checkWorkManagerState(uid),
                            gpsSummary,
                            accelSummary,
                            batterySummary,
                            iceSummary
                    );
                }
            });
        }

        diagnosticsSheet.show();
    }

    private String checkWorkManagerState(String uid) {
        try {
            List<WorkInfo> infos = WorkManager.getInstance(this)
                    .getWorkInfosForUniqueWork("resqmesh_emergency_sync_" + uid)
                    .get();
            if (infos == null || infos.isEmpty()) {
                return "IDLE (No pending work)";
            }
            WorkInfo latest = infos.get(0);
            return latest.getState().name();
        } catch (Exception e) {
            return "READY";
        }
    }

    private void renderDiagnosticsText(
            TextView tv,
            String authStatus,
            String roomCount,
            String workState,
            String gpsSummary,
            String accelSummary,
            String batterySummary,
            String iceSummary) {
        tv.setText(String.format(
                Locale.US,
                "FIREBASE AUTH : %s\n"
                        + "ROOM DATABASE : %s\n"
                        + "SYNC WORKER   : %s\n"
                        + "GPS PROVIDER  : %s\n"
                        + "ACCELEROMETER : %s\n"
                        + "BATTERY & NET : %s\n"
                        + "ICE MEDICAL   : %s\n"
                        + "PROTOCOL      : %s",
                authStatus,
                roomCount,
                workState,
                gpsSummary,
                accelSummary,
                batterySummary,
                iceSummary,
                PacketCryptoEngine.PROTOCOL_VERSION
        ));
    }

    private void setGhostModeEnabled(boolean enabled) {
        isGhostMode = enabled;
        if (ghostModeOverlay != null) {
            ghostModeOverlay.setVisibility(enabled ? View.VISIBLE : View.GONE);
        }
        setScreenDimmed(enabled);
        if (enabled) {
            updateGhostClock();
            clockHandler.removeCallbacks(clockTicker);
            clockHandler.postDelayed(clockTicker, 15000L);
        } else {
            clockHandler.removeCallbacks(clockTicker);
        }
    }

    private void openLocationTelemetry() {
        boolean fine = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;

        boolean coarse = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;

        if (!fine && !coarse) {
            requestPermissions(
                    new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    },
                    LOCATION_PERMISSION_REQUEST
            );
            return;
        }

        showLocationDialogAndFetch();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            boolean granted = false;
            for (int result : grantResults) {
                if (result == PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }

            if (granted) {
                showLocationDialogAndFetch();
            } else {
                showMessage("Location permission denied. Enable it in Settings to view GPS coordinates.");
            }
        }
    }

    private void showLocationDialogAndFetch() {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        dismissLocationDialog();

        activeLocationDialog = new AlertDialog.Builder(this)
                .setTitle("Live GPS Location")
                .setMessage("Status    : Acquiring high-accuracy fix...\nLatitude  : --\nLongitude : --")
                .setNegativeButton("Close", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("Refresh", null)
                .show();

        activeLocationDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> fetchCurrentCoordinates());

        fetchCurrentCoordinates();
    }

    private void fetchCurrentCoordinates() {
        LocationManager locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean gpsEnabled = locationManager != null && locationManager.isLocationEnabled();

        if (locationCancellationToken != null) {
            locationCancellationToken.cancel();
        }
        locationCancellationToken = new CancellationTokenSource();

        if (activeLocationDialog != null && activeLocationDialog.isShowing()) {
            activeLocationDialog.setMessage(
                    gpsEnabled
                            ? "Status    : Acquiring high-accuracy fix...\nLatitude  : --\nLongitude : --"
                            : "Status    : Device GPS off (checking cache)...\nLatitude  : --\nLongitude : --"
            );
        }

        try {
            fusedLocationClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    locationCancellationToken.getToken()
            ).addOnCompleteListener(task -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Location location = task.isSuccessful() ? task.getResult() : null;
                if (location != null) {
                    updateLocationDialog(location, "High-accuracy lock");
                } else {
                    fetchLastKnownCoordinates(gpsEnabled);
                }
            });
        } catch (SecurityException e) {
            updateLocationDialogError("Location permission required");
        }
    }

    private void fetchLastKnownCoordinates(boolean gpsEnabled) {
        try {
            fusedLocationClient.getLastLocation().addOnCompleteListener(task -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Location location = task.isSuccessful() ? task.getResult() : null;
                if (location != null) {
                    updateLocationDialog(location, "Last known fix");
                } else {
                    updateLocationDialogError(
                            gpsEnabled
                                    ? "No satellite fix available yet"
                                    : "Device location service is off"
                    );
                }
            });
        } catch (SecurityException e) {
            updateLocationDialogError("Location permission required");
        }
    }

    private void updateLocationDialog(Location location, String status) {
        if (tvDashboardGpsBadge != null && tvDashboardGpsStatus != null) {
            tvDashboardGpsBadge.setText("Locked");
            tvDashboardGpsStatus.setText(String.format(
                    Locale.US,
                    "%.4f, %.4f",
                    location.getLatitude(),
                    location.getLongitude()
            ));
        }

        if (activeLocationDialog == null || !activeLocationDialog.isShowing()) {
            return;
        }
        String fixTime = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(new Date(location.getTime()));
        String accuracy = location.hasAccuracy()
                ? String.format(Locale.US, "±%.1f m", location.getAccuracy())
                : "N/A";
        String altitude = location.hasAltitude()
                ? String.format(Locale.US, "%.1f m", location.getAltitude())
                : "N/A";

        activeLocationDialog.setMessage(String.format(
                Locale.US,
                "Status    : %s\nLatitude  : %.6f\nLongitude : %.6f\nAccuracy  : %s\nAltitude  : %s\nFix Time  : %s",
                status,
                location.getLatitude(),
                location.getLongitude(),
                accuracy,
                altitude,
                fixTime
        ));
    }

    private void updateLocationDialogError(String status) {
        if (activeLocationDialog != null && activeLocationDialog.isShowing()) {
            activeLocationDialog.setMessage(
                    "Status    : " + status + "\nLatitude  : Unavailable\nLongitude : Unavailable"
            );
        }
    }

    private void dismissLocationDialog() {
        if (activeLocationDialog != null && activeLocationDialog.isShowing()) {
            activeLocationDialog.dismiss();
        }
        activeLocationDialog = null;
    }

    private void updateGhostClock() {
        Date now = new Date();
        if (tvGhostClock != null) {
            tvGhostClock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
        }
        if (tvGhostDate != null) {
            tvGhostDate.setText(new SimpleDateFormat("EEE, dd MMM", Locale.US)
                    .format(now).toUpperCase(Locale.US));
        }
    }

    private void setScreenDimmed(boolean dimmed) {
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.screenBrightness = dimmed ? 0.02f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(params);
    }

    @Override
    protected void onDestroy() {
        unregisterShakeListener();
        clockHandler.removeCallbacksAndMessages(null);
        if (heroBreathAnimator != null) {
            heroBreathAnimator.cancel();
            heroBreathAnimator = null;
        }
        if (ivHeroSosOrb != null) {
            ivHeroSosOrb.animate().cancel();
        }
        if (locationCancellationToken != null) {
            locationCancellationToken.cancel();
        }
        if (sosBottomSheet != null && sosBottomSheet.isShowing()) {
            sosBottomSheet.dismiss();
        }
        if (diagnosticsSheet != null && diagnosticsSheet.isShowing()) {
            diagnosticsSheet.dismiss();
        }
        dismissLocationDialog();
        super.onDestroy();
    }

    private void showProfile() {

        FirebaseUser user = auth.getCurrentUser();

        if (user == null) {
            openLogin();
            return;
        }

        String email = user.getEmail() != null ? user.getEmail() : "Unknown";
        MedicalProfileStore.MedicalProfile ice = new MedicalProfileStore(this).loadProfile();
        String iceLine = ice.isConfigured() ? "\nICE Vault: " + ice.buildIceSummary() : "\nICE Vault: Not configured";

        new AlertDialog.Builder(this)
                .setTitle("Responder Profile")
                .setMessage(
                        "Email: " + email +
                                "\nEmail verified: " + user.isEmailVerified() +
                                iceLine
                )
                .setNeutralButton("ICE Medical ID", (dialog, which) ->
                        startActivity(new Intent(this, MedicalProfileActivity.class)))
                .setNegativeButton("Close", (dialog, which) ->
                        dialog.dismiss())
                .setPositiveButton("Log Out", (dialog, which) -> {
                    auth.signOut();
                    openLogin();
                })
                .show();
    }

    private void openLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
