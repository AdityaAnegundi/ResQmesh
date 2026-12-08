package com.example.resqmesh.emergency;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.InputFilter;
import android.text.InputType;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.work.BackoffPolicy;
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
import com.example.resqmesh.ui.SafeWalkRingView;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class SafeWalkActivity extends AppCompatActivity {

    private SafeWalkRingView ringView;
    private TextView tvSafeWalkStatusPill;
    private TextView tvPinInfoSummary;
    private ChipGroup cgDuration;
    private MaterialButton btnStartSafeWalk;
    private MaterialButton btnImSafeCancel;

    private SafeWalkStore store;
    private EmergencyRepository repository;
    private FusedLocationProviderClient fusedLocationClient;
    private FirebaseAuth auth;

    private CountDownTimer countDownTimer;
    private AlertDialog activeDialog;
    private long selectedDurationMs = 15_000L;
    private boolean isEscortActive = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        auth = FirebaseAuth.getInstance();
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            openLogin();
            return;
        }

        setContentView(R.layout.activity_safe_walk);

        store = new SafeWalkStore(this);
        repository = new EmergencyRepository(this);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        ImageButton btnBack = findViewById(R.id.btnSafeWalkBack);
        TextView btnConfigurePins = findViewById(R.id.btnConfigurePins);
        ringView = findViewById(R.id.safeWalkRingView);
        tvSafeWalkStatusPill = findViewById(R.id.tvSafeWalkStatusPill);
        tvPinInfoSummary = findViewById(R.id.tvPinInfoSummary);
        cgDuration = findViewById(R.id.cgSafeWalkDuration);
        btnStartSafeWalk = findViewById(R.id.btnStartSafeWalk);
        btnImSafeCancel = findViewById(R.id.btnImSafeCancel);

        btnBack.setOnClickListener(v -> finish());
        btnConfigurePins.setOnClickListener(v -> showConfigurePinsDialog());
        btnStartSafeWalk.setOnClickListener(v -> startEscortTimer());
        btnImSafeCancel.setOnClickListener(v -> showVerifyPinDialog());

        cgDuration.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!isEscortActive) {
                selectedDurationMs = readSelectedDurationMs();
                ringView.setState(1f, formatMmSs(selectedDurationMs), "READY", false);
            }
        });

        selectedDurationMs = readSelectedDurationMs();
        ringView.setState(1f, formatMmSs(selectedDurationMs), "READY", false);
        refreshPinHint();
    }

    private long readSelectedDurationMs() {
        int id = cgDuration.getCheckedChipId();
        if (id == R.id.chip5Min) {
            return 5 * 60_000L;
        }
        if (id == R.id.chip15Min) {
            return 15 * 60_000L;
        }
        if (id == R.id.chip30Min) {
            return 30 * 60_000L;
        }
        return 15_000L;
    }

    private void refreshPinHint() {
        tvPinInfoSummary.setText(String.format(
                Locale.US,
                "Safe PIN (%s) cancels normally. Duress PIN (%s) displays 'Safe' as a decoy and silently dispatches SOS.",
                store.getSafePin(),
                store.getDuressPin()
        ));
    }

    private void startEscortTimer() {
        cancelTimerOnly();
        selectedDurationMs = readSelectedDurationMs();
        isEscortActive = true;

        setChipsEnabled(false);
        btnStartSafeWalk.setVisibility(View.GONE);
        btnImSafeCancel.setVisibility(View.VISIBLE);
        tvSafeWalkStatusPill.setText("ESCORT ACTIVE");
        tvSafeWalkStatusPill.setBackgroundResource(R.drawable.bg_pill_soft_coral);
        tvSafeWalkStatusPill.setTextColor(ContextCompat.getColor(this, R.color.accent_coral));

        countDownTimer = new CountDownTimer(selectedDurationMs, 200L) {
            @Override
            public void onTick(long millisUntilFinished) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                float ratio = selectedDurationMs > 0
                        ? (millisUntilFinished / (float) selectedDurationMs)
                        : 0f;
                boolean urgent = millisUntilFinished <= 5000L;
                ringView.setState(ratio, formatMmSs(millisUntilFinished), "ESCORT ACTIVE", urgent);
            }

            @Override
            public void onFinish() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                isEscortActive = false;
                dismissActiveDialog();
                ringView.setState(0f, "00:00", "TIMEOUT SOS", true);
                if (ringView != null) {
                    ringView.performHapticFeedback(
                            HapticFeedbackConstants.LONG_PRESS,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                    );
                }
                Intent intent = new Intent(SafeWalkActivity.this, SOSActivity.class);
                intent.putExtra(SOSActivity.EXTRA_SAFE_WALK_TIMEOUT, true);
                startActivity(intent);
                finish();
            }
        };
        countDownTimer.start();
    }

    private void showVerifyPinDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        dismissActiveDialog();

        EditText pinInput = createPinEditText("Enter 4-digit PIN");
        LinearLayout container = wrapDialogInput(pinInput);

        activeDialog = new AlertDialog.Builder(this)
                .setTitle("Verify Safe Walk PIN")
                .setMessage("Enter your 4-digit Safe PIN or Duress PIN to stop the escort timer.")
                .setView(container)
                .setNegativeButton("Back", (d, w) -> d.dismiss())
                .setPositiveButton("Confirm", (d, w) -> handlePinEntry(pinInput.getText().toString().trim()))
                .show();
    }

    private void handlePinEntry(String enteredPin) {
        SafeWalkStore.PinResult result = store.verifyPin(enteredPin);
        if (result == SafeWalkStore.PinResult.SAFE_PIN) {
            stopEscortAsSafe(false);
        } else if (result == SafeWalkStore.PinResult.DURESS_PIN) {
            stopEscortAsSafe(true);
            dispatchSilentDuressSos();
        } else {
            Toast.makeText(this, "Invalid PIN. Escort timer remains active.", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopEscortAsSafe(boolean isDecoy) {
        cancelTimerOnly();
        isEscortActive = false;
        setChipsEnabled(true);
        btnImSafeCancel.setVisibility(View.GONE);
        btnStartSafeWalk.setVisibility(View.VISIBLE);

        tvSafeWalkStatusPill.setText("TIMER CANCELLED — SAFE");
        tvSafeWalkStatusPill.setBackgroundResource(R.drawable.bg_pill_emerald_bordeaux);
        tvSafeWalkStatusPill.setTextColor(ContextCompat.getColor(this, R.color.accent_success));
        ringView.setState(1f, formatMmSs(selectedDurationMs), "SAFE", false);

        Toast.makeText(
                this,
                "Timer Cancelled — Safe",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void dispatchSilentDuressSos() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || !user.isEmailVerified()) {
            return;
        }

        boolean hasLocPerm = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (!hasLocPerm) {
            persistSilentDuressRecord(user.getUid(), null, null);
            return;
        }

        try {
            fusedLocationClient.getLastLocation().addOnCompleteListener(task -> {
                Location loc = task.isSuccessful() ? task.getResult() : null;
                Double lat = loc != null ? loc.getLatitude() : null;
                Double lon = loc != null ? loc.getLongitude() : null;
                persistSilentDuressRecord(user.getUid(), lat, lon);
            });
        } catch (SecurityException e) {
            persistSilentDuressRecord(user.getUid(), null, null);
        }
    }

    private void persistSilentDuressRecord(String uid, Double lat, Double lon) {
        Emergency duressSos = new Emergency(
                UUID.randomUUID().toString(),
                uid,
                "Harassment",
                "DURESS_PIN_SILENT_TRIGGER",
                lat,
                lon,
                System.currentTimeMillis(),
                "ACTIVE",
                false,
                "ANDROID_APP"
        );

        repository.insertEmergency(duressSos, new EmergencyRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                scheduleSynchronization(uid);
            }

            @Override
            public void onError(Exception error) {
                // Silent decoy: do not expose error toast to potential coercer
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
                new OneTimeWorkRequest.Builder(EmergencySyncWorker.class)
                        .setConstraints(constraints)
                        .setInputData(input)
                        .setBackoffCriteria(
                                BackoffPolicy.EXPONENTIAL,
                                OneTimeWorkRequest.MIN_BACKOFF_MILLIS,
                                TimeUnit.MILLISECONDS)
                        .build();

        WorkManager.getInstance(this).enqueueUniqueWork(
                "resqmesh_emergency_sync_" + userId,
                ExistingWorkPolicy.REPLACE,
                syncRequest
        );
    }

    private void showConfigurePinsDialog() {
        if (isEscortActive) {
            Toast.makeText(this, "Cancel active escort timer before editing PINs.", Toast.LENGTH_SHORT).show();
            return;
        }
        dismissActiveDialog();

        EditText etSafe = createPinEditText("Safe PIN (4 digits)");
        etSafe.setText(store.getSafePin());

        EditText etDuress = createPinEditText("Duress PIN (4 digits)");
        etDuress.setText(store.getDuressPin());

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        layout.setPadding(pad, dp(10), pad, dp(4));
        layout.addView(etSafe);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = dp(12);
        etDuress.setLayoutParams(lp);
        layout.addView(etDuress);

        activeDialog = new AlertDialog.Builder(this)
                .setTitle("Configure 4-Digit PINs")
                .setMessage("Safe PIN and Duress PIN must be distinct 4-digit numbers.")
                .setView(layout)
                .setNegativeButton("Cancel", (d, w) -> d.dismiss())
                .setPositiveButton("Save", (d, w) -> {
                    String safe = etSafe.getText().toString().trim();
                    String duress = etDuress.getText().toString().trim();
                    if (store.savePins(safe, duress)) {
                        refreshPinHint();
                        Toast.makeText(this, "Safe Walk PINs updated.", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "PINs must be distinct 4-digit numbers.", Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    private EditText createPinEditText(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        et.setTextColor(ContextCompat.getColor(this, R.color.text_ivory));
        et.setHintTextColor(ContextCompat.getColor(this, R.color.text_taupe));
        return et;
    }

    private LinearLayout wrapDialogInput(EditText editText) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        layout.setPadding(pad, dp(8), pad, dp(4));
        layout.addView(editText);
        return layout;
    }

    private void setChipsEnabled(boolean enabled) {
        for (int i = 0; i < cgDuration.getChildCount(); i++) {
            cgDuration.getChildAt(i).setEnabled(enabled);
        }
    }

    private String formatMmSs(long millis) {
        long totalSeconds = Math.max(0L, (millis + 999L) / 1000L);
        long mins = totalSeconds / 60L;
        long secs = totalSeconds % 60L;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    private void cancelTimerOnly() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }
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
        cancelTimerOnly();
        dismissActiveDialog();
        super.onDestroy();
    }

    private void openLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
