package com.example.resqmesh.geo;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.resqmesh.LoginActivity;
import com.example.resqmesh.R;
import com.example.resqmesh.ui.SafeZoneCompassView;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.List;
import java.util.Locale;

public class SafeZoneActivity extends AppCompatActivity implements SensorEventListener {

    private static final int LOCATION_PERMISSION_REQUEST = 1004;
    private static final float LOW_PASS_ALPHA = 0.15f;

    private SafeZoneCompassView compassView;
    private TextView tvSensorFusionBadge;
    private TextView tvSafeZoneDistance;
    private TextView tvSafeZoneBearing;
    private LinearLayout safeZoneListContainer;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private Sensor magnetometer;
    private boolean hasFullSensorFusion = false;

    private final float[] accelValues = new float[3];
    private final float[] magValues = new float[3];
    private boolean hasAccel = false;
    private boolean hasMag = false;
    private float currentAzimuthDeg = 0f;

    private FusedLocationProviderClient fusedLocationClient;
    private CancellationTokenSource locationToken;
    private double currentLat = 28.6132;
    private double currentLon = 77.2082;
    private boolean hasLiveGps = false;

    private List<GeoNavEngine.SafeZone> safeZones;
    private int selectedZoneIndex = 0;
    private AlertDialog activeDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            Intent intent = new Intent(this, LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        setContentView(R.layout.activity_safe_zone);

        compassView = findViewById(R.id.safeZoneCompassView);
        tvSensorFusionBadge = findViewById(R.id.tvSensorFusionBadge);
        tvSafeZoneDistance = findViewById(R.id.tvSafeZoneDistance);
        tvSafeZoneBearing = findViewById(R.id.tvSafeZoneBearing);
        safeZoneListContainer = findViewById(R.id.safeZoneListContainer);

        ImageButton btnBack = findViewById(R.id.btnSafeZoneBack);
        MaterialButton btnPin = findViewById(R.id.btnPinCurrentSafeZone);
        btnBack.setOnClickListener(v -> finish());
        btnPin.setOnClickListener(v -> showPinSafeZoneDialog());

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            hasFullSensorFusion = (accelerometer != null && magnetometer != null);
        }

        if (hasFullSensorFusion) {
            tvSensorFusionBadge.setText("COMPASS SENSOR FUSION ACTIVE");
        } else {
            tvSensorFusionBadge.setText("STATIC BEARING MODE (NO MAGNETOMETER)");
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        safeZones = GeoNavEngine.loadSafeZones(this);

        renderSafeZoneList();
        updateNavigationTelemetry();
        requestLocationIfPermitted();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasFullSensorFusion && sensorManager != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
            sensorManager.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        super.onPause();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            lowPass(event.values, accelValues);
            hasAccel = true;
        } else if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            lowPass(event.values, magValues);
            hasMag = true;
        }

        if (hasAccel && hasMag) {
            float[] r = new float[9];
            float[] i = new float[9];
            if (SensorManager.getRotationMatrix(r, i, accelValues, magValues)) {
                float[] orientation = new float[3];
                SensorManager.getOrientation(r, orientation);
                float azimuthRad = orientation[0];
                currentAzimuthDeg = (float) ((Math.toDegrees(azimuthRad) + 360.0) % 360.0);
                updateNavigationTelemetry();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // No-op
    }

    private void lowPass(float[] input, float[] output) {
        for (int i = 0; i < 3; i++) {
            output[i] = output[i] + LOW_PASS_ALPHA * (input[i] - output[i]);
        }
    }

    private void requestLocationIfPermitted() {
        boolean fine = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (fine || coarse) {
            fetchLocation();
        } else {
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
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            for (int r : grantResults) {
                if (r == PackageManager.PERMISSION_GRANTED) {
                    fetchLocation();
                    return;
                }
            }
        }
    }

    private void fetchLocation() {
        try {
            if (locationToken != null) {
                locationToken.cancel();
            }
            locationToken = new CancellationTokenSource();
            fusedLocationClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    locationToken.getToken()
            ).addOnCompleteListener(task -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Location loc = task.isSuccessful() ? task.getResult() : null;
                if (loc != null) {
                    applyLocation(loc);
                } else {
                    fetchLastLocation();
                }
            });
        } catch (SecurityException ignored) {
        }
    }

    private void fetchLastLocation() {
        try {
            fusedLocationClient.getLastLocation().addOnCompleteListener(task -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Location loc = task.isSuccessful() ? task.getResult() : null;
                if (loc != null) {
                    applyLocation(loc);
                }
            });
        } catch (SecurityException ignored) {
        }
    }

    private void applyLocation(Location loc) {
        currentLat = loc.getLatitude();
        currentLon = loc.getLongitude();
        hasLiveGps = true;
        renderSafeZoneList();
        updateNavigationTelemetry();
    }

    private void updateNavigationTelemetry() {
        if (safeZones == null || safeZones.isEmpty()) {
            return;
        }
        if (selectedZoneIndex >= safeZones.size()) {
            selectedZoneIndex = 0;
        }
        GeoNavEngine.SafeZone target = safeZones.get(selectedZoneIndex);
        double distM = GeoNavEngine.distanceMeters(currentLat, currentLon, target.latitude, target.longitude);
        double bearing = GeoNavEngine.initialBearingDegrees(currentLat, currentLon, target.latitude, target.longitude);

        tvSafeZoneDistance.setText(GeoNavEngine.formatDistance(distM));
        tvSafeZoneBearing.setText(String.format(
                Locale.US,
                "%s • %03.0f° %s%s",
                target.name.toUpperCase(Locale.ROOT),
                bearing,
                GeoNavEngine.cardinalDirection(bearing),
                hasLiveGps ? " (LIVE GPS)" : " (DEMO REF)"
        ));

        float effectiveAzimuth = hasFullSensorFusion ? currentAzimuthDeg : 0f;
        compassView.updateOrientation(effectiveAzimuth, (float) bearing);
    }

    private void renderSafeZoneList() {
        safeZoneListContainer.removeAllViews();
        for (int i = 0; i < safeZones.size(); i++) {
            final int index = i;
            GeoNavEngine.SafeZone zone = safeZones.get(i);
            boolean selected = (i == selectedZoneIndex);

            MaterialCardView card = new MaterialCardView(this);
            card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.bordeaux_surface));
            card.setRadius(dp(24));
            card.setCardElevation(0f);
            card.setStrokeColor(ContextCompat.getColor(
                    this, selected ? R.color.text_ivory : R.color.bordeaux_border));
            card.setStrokeWidth(dp(selected ? 2 : 1));
            card.setClickable(true);
            card.setFocusable(true);

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            cardParams.bottomMargin = dp(10);
            card.setLayoutParams(cardParams);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(18), dp(14), dp(18), dp(14));

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(this);
            tvName.setText(zone.name);
            tvName.setTextColor(ContextCompat.getColor(this, R.color.text_ivory));
            tvName.setTextSize(15f);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            textCol.addView(tvName);

            double dist = GeoNavEngine.distanceMeters(currentLat, currentLon, zone.latitude, zone.longitude);
            double brg = GeoNavEngine.initialBearingDegrees(currentLat, currentLon, zone.latitude, zone.longitude);

            TextView tvSub = new TextView(this);
            tvSub.setText(String.format(
                    Locale.US,
                    "%.4f, %.4f • %03.0f° %s",
                    zone.latitude,
                    zone.longitude,
                    brg,
                    GeoNavEngine.cardinalDirection(brg)
            ));
            tvSub.setTextColor(ContextCompat.getColor(this, R.color.text_taupe));
            tvSub.setTextSize(11f);
            tvSub.setTypeface(Typeface.MONOSPACE);
            textCol.addView(tvSub);
            row.addView(textCol);

            TextView pill = new TextView(this);
            pill.setText(GeoNavEngine.formatDistance(dist));
            pill.setTextColor(ContextCompat.getColor(
                    this, selected ? R.color.bordeaux_mid : R.color.accent_coral));
            pill.setTextSize(11f);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setBackgroundResource(selected ? R.drawable.bg_nav_active_circle : R.drawable.bg_pill_soft_coral);
            if (selected) {
                pill.setBackgroundResource(R.drawable.bg_pill_accent);
                pill.setTextColor(ContextCompat.getColor(this, R.color.text_ivory));
            }
            pill.setPadding(dp(12), dp(5), dp(12), dp(5));
            row.addView(pill);

            card.addView(row);
            card.setOnClickListener(v -> {
                selectedZoneIndex = index;
                renderSafeZoneList();
                updateNavigationTelemetry();
            });
            safeZoneListContainer.addView(card);
        }
    }

    private void showPinSafeZoneDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        dismissActiveDialog();

        EditText etName = new EditText(this);
        etName.setHint("Safe Zone Name (e.g. Library Entrance)");
        etName.setTextColor(ContextCompat.getColor(this, R.color.text_ivory));
        etName.setHintTextColor(ContextCompat.getColor(this, R.color.text_taupe));

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        layout.setPadding(pad, dp(8), pad, dp(4));
        layout.addView(etName);

        activeDialog = new AlertDialog.Builder(this)
                .setTitle("Pin Current Location")
                .setMessage(String.format(Locale.US, "Coordinates: %.5f, %.5f", currentLat, currentLon))
                .setView(layout)
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .setPositiveButton("Pin Zone", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = "Custom Safe Point";
                    }
                    safeZones = GeoNavEngine.pinCurrentLocation(this, name, currentLat, currentLon);
                    selectedZoneIndex = 0;
                    renderSafeZoneList();
                    updateNavigationTelemetry();
                    Toast.makeText(this, "Pinned '" + name + "' as Safe Zone.", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void dismissActiveDialog() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = null;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        if (locationToken != null) {
            locationToken.cancel();
        }
        dismissActiveDialog();
        super.onDestroy();
    }
}
