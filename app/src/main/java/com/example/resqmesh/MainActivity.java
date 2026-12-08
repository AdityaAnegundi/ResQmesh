package com.example.resqmesh;

import android.content.Intent;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.resqmesh.emergency.EmergencyHistoryActivity;
import com.example.resqmesh.emergency.SOSActivity;
import com.example.resqmesh.nearby.NearbyActivity;
import com.example.resqmesh.ui.MeshBackgroundView;
import com.example.resqmesh.ui.SosReactorButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class MainActivity extends AppCompatActivity {

    private FirebaseAuth auth;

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

        SosReactorButton btnSos = findViewById(R.id.btnSos);
        LinearLayout btnLocation = findViewById(R.id.btnLocation);
        LinearLayout btnNearby = findViewById(R.id.btnNearby);
        LinearLayout btnHistory = findViewById(R.id.btnHistory);
        LinearLayout btnProfile = findViewById(R.id.btnProfile);
        Switch switchGhostMode = findViewById(R.id.switchGhostMode);
        MeshBackgroundView meshBackground = findViewById(R.id.meshBackground);
        View ghostModeOverlay = findViewById(R.id.ghostModeOverlay);
        View ghostTriggerView = findViewById(R.id.ghostTriggerView);

        btnSos.setOnTriggerListener(() -> 
                startActivity(new Intent(MainActivity.this, SOSActivity.class)));

        btnNearby.setOnClickListener(v ->
                startActivity(new Intent(this, NearbyActivity.class)));

        btnHistory.setOnClickListener(v ->
                startActivity(new Intent(this, EmergencyHistoryActivity.class)));

        btnLocation.setOnClickListener(v ->
                showMessage("Location screen coming next."));

        btnProfile.setOnClickListener(v -> showProfile());

        switchGhostMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            meshBackground.setGhostMode(isChecked);
            ghostModeOverlay.setVisibility(isChecked ? View.VISIBLE : View.GONE);
        });

        // Triple tap gesture for ghost mode trigger
        GestureDetector gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private int tapCount = 0;
            private long lastTapTime = 0;

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastTapTime > 500) {
                    tapCount = 0;
                }
                tapCount++;
                lastTapTime = currentTime;

                if (tapCount == 3) {
                    tapCount = 0;
                    startActivity(new Intent(MainActivity.this, SOSActivity.class));
                    switchGhostMode.setChecked(false); // Disable ghost mode after triggering
                }
                return true;
            }
        });

        ghostTriggerView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return true;
        });
    }

    private void showProfile() {

        FirebaseUser user = auth.getCurrentUser();

        if (user == null) {
            openLogin();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("My Profile")
                .setMessage(
                        "Email: " + user.getEmail() +
                                "\nEmail verified: " + user.isEmailVerified() +
                                "\n\nDo you want to sign out?"
                )
                .setNegativeButton("Cancel", (dialog, which) ->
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
