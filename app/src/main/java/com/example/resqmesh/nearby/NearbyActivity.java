package com.example.resqmesh.nearby;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.location.LocationManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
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
import com.example.resqmesh.data.MedicalProfileStore;
import com.example.resqmesh.emergency.EmergencySyncWorker;
import com.example.resqmesh.security.PacketCryptoEngine;
import com.example.resqmesh.ui.MeshTopologyView;
import com.example.resqmesh.ui.SignalWaveformView;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionOptions;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionType;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class NearbyActivity extends AppCompatActivity {

    private static final String TAG = "ResQMeshNearby";
    private static final int PERMISSION_REQUEST = 2001;
    private static final String SERVICE_ID = "com.example.resqmesh";
    private static final int MAX_PACKET_SIZE = 30000;
    private static final long RADIO_SETTLE_DELAY_MS = 400L;
    private static final long RADIO_RETRY_DELAY_MS = 1500L;

    private ConnectionsClient connectionsClient;
    private EmergencyRepository repository;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView tvStatus;
    private TextView tvReceived;
    private LinearLayout deviceContainer;
    private Button btnSend;
    private SignalWaveformView waveformNearby;
    private MeshTopologyView meshTopologyView;
    private TextView tabLiveWaveform;
    private TextView tabMeshTopology;

    private static final class PeerCard {
        final MaterialCardView card;
        final TextView statusPill;

        PeerCard(MaterialCardView card, TextView statusPill) {
            this.card = card;
            this.statusPill = statusPill;
        }
    }

    private final Map<String, PeerCard> discoveredDevices = new HashMap<>();
    private final Map<String, String> endpointNames = new HashMap<>();
    private final Set<String> connectedEndpoints = new HashSet<>();
    private final Set<String> pendingOutgoingEvents = new HashSet<>();

    private String localEndpointName;
    private String connectingEndpointId;
    private Runnable pendingAction;
    private AlertDialog activeDialog;

    private final ConnectionLifecycleCallback connectionCallback =
            new ConnectionLifecycleCallback() {

                @Override
                public void onConnectionInitiated(
                        @NonNull String endpointId, @NonNull ConnectionInfo info) {

                    final String peerName = info.getEndpointName();
                    final String authDigits = info.getAuthenticationDigits();

                    Log.d(TAG, "CONNECTION INITIATED: " + endpointId + " (" + peerName + ")");

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        endpointNames.put(endpointId, peerName);

                        tvStatus.setText("Connection request from " + peerName +
                                " (Code: " + authDigits + ")");

                        dismissActiveDialog();

                        activeDialog = new AlertDialog.Builder(NearbyActivity.this)
                                .setTitle("Connection Request")
                                .setMessage(
                                        peerName +
                                                " wants to connect.\n\nAuthentication code: " +
                                                authDigits +
                                                "\n\nTap Accept on BOTH phones."
                                )
                                .setNegativeButton("Reject", (dialog, which) -> {
                                    Log.d(TAG, "Connection rejected: " + endpointId);
                                    if (endpointId.equals(connectingEndpointId)) {
                                        connectingEndpointId = null;
                                    }
                                    resetDeviceButton(endpointId);
                                    connectionsClient.rejectConnection(endpointId);
                                    tvStatus.setText("Connection rejected.");
                                })
                                .setPositiveButton("Accept", (dialog, which) -> {
                                    Log.d(TAG, "Connection accepted: " + endpointId);
                                    tvStatus.setText("Accepting connection with " + peerName + "...");
                                    connectionsClient.acceptConnection(endpointId, payloadCallback)
                                            .addOnFailureListener(error -> {
                                                Log.e(TAG, "ACCEPT CONNECTION FAILED", error);
                                                if (endpointId.equals(connectingEndpointId)) {
                                                    connectingEndpointId = null;
                                                }
                                                resetDeviceButton(endpointId);
                                                displayApiError("Accept connection", error);
                                            });
                                })
                                .setCancelable(false)
                                .show();
                    });
                }

                @Override
                public void onConnectionResult(
                        @NonNull String endpointId, @NonNull ConnectionResolution resolution) {

                    final int statusCode = resolution.getStatus().getStatusCode();
                    final String codeName = ConnectionsStatusCodes.getStatusCodeString(statusCode);

                    Log.d(TAG, "CONNECTION RESULT: " + endpointId + " -> " +
                            statusCode + " (" + codeName + ")");

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (endpointId.equals(connectingEndpointId)) {
                            connectingEndpointId = null;
                        }

                        final String peerName =
                                endpointNames.getOrDefault(endpointId, "Device");

                        if (resolution.getStatus().isSuccess()) {
                            connectedEndpoints.add(endpointId);
                            updateConnectedUI();

                            PeerCard peerCard = discoveredDevices.get(endpointId);
                            if (peerCard != null) {
                                peerCard.card.setEnabled(false);
                                peerCard.card.setStrokeColor(ContextCompat.getColor(NearbyActivity.this, R.color.accent_success));
                                peerCard.statusPill.setText("CONNECTED");
                                peerCard.statusPill.setTextColor(ContextCompat.getColor(NearbyActivity.this, R.color.accent_success));
                                peerCard.statusPill.setBackgroundResource(R.drawable.bg_pill_emerald_bordeaux);
                            }

                            tvStatus.setText("CONNECTED TO " + peerName +
                                    " (Connected: " + connectedEndpoints.size() + ")");
                            showMessage("Connected to " + peerName);

                        } else {
                            connectedEndpoints.remove(endpointId);
                            updateConnectedUI();
                            resetDeviceButton(endpointId);

                            tvStatus.setText("Connection failed (" + statusCode + " " +
                                    codeName + ")");
                            showMessage("Connection failed: " + statusCode + " (" + codeName + ")");
                        }
                    });
                }

                @Override
                public void onDisconnected(@NonNull String endpointId) {

                    Log.d(TAG, "DISCONNECTED: " + endpointId);

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (endpointId.equals(connectingEndpointId)) {
                            connectingEndpointId = null;
                        }
                        connectedEndpoints.remove(endpointId);
                        resetDeviceButton(endpointId);
                        updateConnectedUI();
                        tvStatus.setText("Disconnected. Connected devices: " +
                                connectedEndpoints.size());
                        showMessage("Nearby device disconnected.");
                    });
                }
            };

    private final EndpointDiscoveryCallback discoveryCallback =
            new EndpointDiscoveryCallback() {

                @Override
                public void onEndpointFound(
                        @NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {

                    final String foundName = info.getEndpointName();
                    Log.d(TAG, "DEVICE FOUND: " + foundName + " / " + endpointId);

                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (discoveredDevices.containsKey(endpointId)) {
                            return;
                        }

                        endpointNames.put(endpointId, foundName);

                        PeerCard peerCard = createPeerCard(endpointId, foundName);
                        discoveredDevices.put(endpointId, peerCard);
                        deviceContainer.addView(peerCard.card);
                    });
                }

                @Override
                public void onEndpointLost(@NonNull String endpointId) {

                    Log.d(TAG, "DEVICE LOST: " + endpointId);

                    runOnUiThread(() -> {
                        if (connectedEndpoints.contains(endpointId) ||
                                endpointId.equals(connectingEndpointId)) {
                            return;
                        }

                        PeerCard peerCard = discoveredDevices.remove(endpointId);
                        endpointNames.remove(endpointId);

                        if (peerCard != null) {
                            deviceContainer.removeView(peerCard.card);
                        }
                    });
                }
            };

    private final PayloadCallback payloadCallback =
            new PayloadCallback() {

                @Override
                public void onPayloadReceived(
                        @NonNull String endpointId, @NonNull Payload payload) {

                    if (payload.getType() != Payload.Type.BYTES) {
                        return;
                    }

                    byte[] bytes = payload.asBytes();

                    if (bytes == null || bytes.length > MAX_PACKET_SIZE) {
                        runOnUiThread(() -> showMessage("Invalid packet rejected."));
                        return;
                    }

                    final String message = new String(bytes, StandardCharsets.UTF_8);

                    runOnUiThread(() -> handleIncomingPacket(endpointId, message));
                }

                @Override
                public void onPayloadTransferUpdate(
                        @NonNull String endpointId, @NonNull PayloadTransferUpdate update) {

                    Log.d(TAG, "PAYLOAD TRANSFER STATUS: " + update.getStatus());
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || !user.isEmailVerified()) {
            openLogin();
            return;
        }

        setContentView(R.layout.activity_nearby);

        repository = new EmergencyRepository(this);
        connectionsClient = Nearby.getConnectionsClient(this);

        String shortTag = UUID.randomUUID().toString()
                .substring(0, 4).toUpperCase(Locale.US);
        localEndpointName = "ResQMesh-" + Build.MODEL + "-" + shortTag;

        tvStatus = findViewById(R.id.tvNearbyStatus);
        tvReceived = findViewById(R.id.tvReceivedMessage);
        deviceContainer = findViewById(R.id.deviceContainer);
        waveformNearby = findViewById(R.id.waveformNearby);
        meshTopologyView = findViewById(R.id.meshTopologyView);
        tabLiveWaveform = findViewById(R.id.tabLiveWaveform);
        tabMeshTopology = findViewById(R.id.tabMeshTopology);
        TextView btnSimulateRelay = findViewById(R.id.btnSimulateRelay);

        if (waveformNearby != null) {
            waveformNearby.setCompactMode(false);
            waveformNearby.setActive(false);
        }

        tabLiveWaveform.setOnClickListener(v -> showTelemetryTab(false));
        tabMeshTopology.setOnClickListener(v -> showTelemetryTab(true));
        btnSimulateRelay.setOnClickListener(v -> runMeshRelaySimulation());

        Button btnAdvertise = findViewById(R.id.btnAdvertise);
        Button btnDiscover = findViewById(R.id.btnDiscover);
        btnSend = findViewById(R.id.btnSendTestPacket);
        Button btnStop = findViewById(R.id.btnStopNearby);
        ImageButton btnBack = findViewById(R.id.btnNearbyBack);

        btnAdvertise.setOnClickListener(v -> runWithPermissions(this::startAdvertising));
        btnDiscover.setOnClickListener(v -> runWithPermissions(this::startDiscovery));
        btnSend.setOnClickListener(v -> sendLatestEmergency());
        btnStop.setOnClickListener(v -> stopNearby());
        btnBack.setOnClickListener(v -> finish());

        updateConnectedUI();
        tvStatus.setText("Status: Disconnected (" + localEndpointName + ")");
    }

    private void runWithPermissions(Runnable action) {
        ArrayList<String> required = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= 31) {
            required.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            required.add(Manifest.permission.BLUETOOTH_CONNECT);
            required.add(Manifest.permission.BLUETOOTH_SCAN);
        }

        // Android 11 and 12 (API 30-32) require Location permission for Nearby Wi-Fi/BT
        if (Build.VERSION.SDK_INT <= 32) {
            required.add(Manifest.permission.ACCESS_FINE_LOCATION);
            required.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= 33) {
            required.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        }

        if (Build.VERSION.SDK_INT >= 37) {
            required.add("android.permission.ACCESS_LOCAL_NETWORK");
        }

        ArrayList<String> missing = new ArrayList<>();

        for (String permission : required) {
            if (ContextCompat.checkSelfPermission(this, permission)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(permission);
            }
        }

        if (missing.isEmpty()) {
            if (checkRadiosReady()) {
                action.run();
            }
        } else {
            pendingAction = action;
            ActivityCompat.requestPermissions(
                    this,
                    missing.toArray(new String[0]),
                    PERMISSION_REQUEST);
        }
    }

    private boolean checkRadiosReady() {
        BluetoothManager btManager =
                (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter btAdapter = btManager != null ? btManager.getAdapter() : null;

        if (btAdapter == null || !btAdapter.isEnabled()) {
            tvStatus.setText("Turn ON Bluetooth on this phone, then try again.");
            showMessage("Bluetooth is OFF. Please turn ON Bluetooth.");
            return false;
        }

        WifiManager wifiManager = (WifiManager) getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        if (wifiManager == null || !wifiManager.isWifiEnabled()) {
            tvStatus.setText("Turn ON Wi-Fi on this phone, then try again.");
            showMessage("Wi-Fi is OFF. Please turn ON Wi-Fi.");
            return false;
        }

        LocationManager locationManager =
                (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null || !locationManager.isLocationEnabled()) {
            tvStatus.setText("Turn ON Location (GPS) on this phone, then try again.");
            showMessage("Location service is OFF. Please turn ON Location.");
            return false;
        }

        return true;
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults) {

        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == PERMISSION_REQUEST) {
            boolean granted = grantResults.length > 0;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                    break;
                }
            }

            Runnable action = pendingAction;
            pendingAction = null;

            if (granted && action != null) {
                if (checkRadiosReady()) {
                    action.run();
                }
            } else {
                tvStatus.setText("Nearby permissions denied. Enable them in App Settings.");
                showMessage("Nearby permissions were not granted.");
            }
        }
    }

    private String getDeviceName() {
        return localEndpointName;
    }

    private void startAdvertising() {
        tvStatus.setText("Resetting radio and starting advertising...");
        mainHandler.removeCallbacksAndMessages(null);
        connectingEndpointId = null;

        connectionsClient.stopDiscovery();
        connectionsClient.stopAdvertising();

        mainHandler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            AdvertisingOptions options = new AdvertisingOptions.Builder()
                    .setStrategy(Strategy.P2P_CLUSTER)
                    .setConnectionType(ConnectionType.NON_DISRUPTIVE)
                    .build();

            connectionsClient.startAdvertising(
                    getDeviceName(),
                    SERVICE_ID,
                    connectionCallback,
                    options
            ).addOnSuccessListener(unused -> {
                Log.d(TAG, "ADVERTISING STARTED as " + getDeviceName());
                if (waveformNearby != null) {
                    waveformNearby.setActive(true);
                }
                tvStatus.setText("Advertising as " + getDeviceName() +
                        "\nWaiting for another phone to connect...");
            }).addOnFailureListener(error -> {
                Log.e(TAG, "ADVERTISING ERROR", error);
                if (waveformNearby != null) {
                    waveformNearby.setActive(false);
                }
                displayApiError("Advertising", error);
            });
        }, RADIO_SETTLE_DELAY_MS);
    }

    private void startDiscovery() {
        tvStatus.setText("Resetting radio and starting discovery...");
        mainHandler.removeCallbacksAndMessages(null);
        connectingEndpointId = null;

        connectionsClient.stopAdvertising();
        connectionsClient.stopDiscovery();

        discoveredDevices.clear();
        endpointNames.clear();
        deviceContainer.removeAllViews();

        mainHandler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            DiscoveryOptions options = new DiscoveryOptions.Builder()
                    .setStrategy(Strategy.P2P_CLUSTER)
                    .build();

            connectionsClient.startDiscovery(
                    SERVICE_ID,
                    discoveryCallback,
                    options
            ).addOnSuccessListener(unused -> {
                Log.d(TAG, "DISCOVERY STARTED");
                if (waveformNearby != null) {
                    waveformNearby.setActive(true);
                }
                tvStatus.setText("Searching for ResQMesh devices...");
            }).addOnFailureListener(error -> {
                Log.e(TAG, "DISCOVERY ERROR", error);
                if (waveformNearby != null) {
                    waveformNearby.setActive(false);
                }
                displayApiError("Discovery", error);
            });
        }, RADIO_SETTLE_DELAY_MS);
    }

    private void requestConnection(final String endpointId) {
        if (!checkRadiosReady()) {
            return;
        }

        if (connectedEndpoints.contains(endpointId)) {
            showMessage("Already connected to this device.");
            return;
        }

        if (connectingEndpointId != null) {
            showMessage("A connection attempt is already in progress.");
            return;
        }

        final String targetName = endpointNames.getOrDefault(endpointId, "Unknown device");
        connectingEndpointId = endpointId;

        PeerCard peerCard = discoveredDevices.get(endpointId);
        if (peerCard != null) {
            peerCard.card.setEnabled(false);
            peerCard.statusPill.setText("CONNECTING...");
            peerCard.statusPill.setTextColor(ContextCompat.getColor(this, R.color.accent_amber));
            peerCard.statusPill.setBackgroundResource(R.drawable.bg_pill_amber_bordeaux);
        }

        tvStatus.setText("Stopping scan and connecting to " + targetName + "...");
        showMessage("Connecting to " + targetName + "...");

        // Stop discovery/advertising BEFORE requestConnection to avoid 8007 STATUS_RADIO_ERROR
        connectionsClient.stopDiscovery();
        connectionsClient.stopAdvertising();

        mainHandler.postDelayed(
                () -> executeConnectionRequest(endpointId, targetName, 1),
                RADIO_SETTLE_DELAY_MS);
    }

    private void executeConnectionRequest(
            final String endpointId, final String targetName, final int attempt) {

        if (isFinishing() || isDestroyed()) {
            return;
        }

        Log.d(TAG, "REQUESTING CONNECTION (attempt " + attempt + "): " +
                endpointId + " (" + targetName + ")");

        ConnectionOptions connectionOptions = new ConnectionOptions.Builder()
                .setConnectionType(ConnectionType.NON_DISRUPTIVE)
                .build();

        connectionsClient.requestConnection(
                getDeviceName(),
                endpointId,
                connectionCallback,
                connectionOptions
        ).addOnSuccessListener(unused -> {
            Log.d(TAG, "REQUEST TASK ACCEPTED: " + endpointId);
            tvStatus.setText("Request sent to " + targetName +
                    ". Waiting for Accept popup on both phones...");
        }).addOnFailureListener(error -> {
            Log.e(TAG, "REQUEST CONNECTION FAILED (attempt " + attempt + ")", error);

            int statusCode = (error instanceof ApiException)
                    ? ((ApiException) error).getStatusCode()
                    : -1;

            if (statusCode == ConnectionsStatusCodes.STATUS_RADIO_ERROR && attempt == 1) {
                tvStatus.setText("Radio busy (8007). Waiting to retry connection to " +
                        targetName + "...");
                connectionsClient.stopDiscovery();
                connectionsClient.stopAdvertising();

                mainHandler.postDelayed(
                        () -> executeConnectionRequest(endpointId, targetName, 2),
                        RADIO_RETRY_DELAY_MS);
                return;
            }

            if (endpointId.equals(connectingEndpointId)) {
                connectingEndpointId = null;
            }
            resetDeviceButton(endpointId);
            displayApiError("Connection request", error);
        });
    }

    private PeerCard createPeerCard(String endpointId, String foundName) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.bordeaux_surface));
        card.setRadius(dp(24));
        card.setCardElevation(0f);
        card.setStrokeColor(ContextCompat.getColor(this, R.color.bordeaux_border));
        card.setStrokeWidth(dp(1));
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
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        FrameLayout badge = new FrameLayout(this);
        badge.setBackgroundResource(R.drawable.bg_badge_champagne);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        badge.setLayoutParams(badgeParams);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_radar);
        icon.setColorFilter(ContextCompat.getColor(this, R.color.accent_champagne));
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(20), dp(20));
        iconParams.gravity = Gravity.CENTER;
        badge.addView(icon, iconParams);
        row.addView(badge);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
        );
        textParams.setMarginStart(dp(12));
        textParams.setMarginEnd(dp(8));
        textCol.setLayoutParams(textParams);

        TextView tvName = new TextView(this);
        tvName.setText(foundName);
        tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvName.setTextSize(14f);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setMaxLines(1);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvName);

        TextView tvSub = new TextView(this);
        tvSub.setText("Tap to connect over P2P mesh");
        tvSub.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvSub.setTextSize(12f);
        textCol.addView(tvSub);
        row.addView(textCol);

        TextView statusPill = new TextView(this);
        statusPill.setText("CONNECT");
        statusPill.setTextColor(ContextCompat.getColor(this, R.color.accent_coral));
        statusPill.setTextSize(11f);
        statusPill.setTypeface(Typeface.DEFAULT_BOLD);
        statusPill.setBackgroundResource(R.drawable.bg_pill_soft_coral);
        statusPill.setPadding(dp(12), dp(5), dp(12), dp(5));
        row.addView(statusPill);

        card.addView(row);
        card.setOnClickListener(v -> {
            Log.d(TAG, "CONNECT CARD CLICKED: " + endpointId);
            requestConnection(endpointId);
        });

        return new PeerCard(card, statusPill);
    }

    private void resetDeviceButton(String endpointId) {
        PeerCard peerCard = discoveredDevices.get(endpointId);
        if (peerCard != null) {
            peerCard.card.setEnabled(true);
            peerCard.card.setStrokeColor(ContextCompat.getColor(this, R.color.bordeaux_border));
            peerCard.statusPill.setText("CONNECT");
            peerCard.statusPill.setTextColor(ContextCompat.getColor(this, R.color.accent_coral));
            peerCard.statusPill.setBackgroundResource(R.drawable.bg_pill_soft_coral);
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void displayApiError(String operation, Exception error) {
        String details = error.getLocalizedMessage();

        if (error instanceof ApiException) {
            ApiException apiError = (ApiException) error;
            int code = apiError.getStatusCode();
            String codeName = ConnectionsStatusCodes.getStatusCodeString(code);
            details = "API status code: " + code + " (" + codeName + ")";
        }

        final String finalDetails = details != null ? details : error.toString();

        runOnUiThread(() -> {
            tvStatus.setText(operation + " failed: " + finalDetails);
            showMessage(operation + " failed: " + finalDetails);
        });
    }

    private void showTelemetryTab(boolean showTopology) {
        if (waveformNearby != null) {
            waveformNearby.setVisibility(showTopology ? View.GONE : View.VISIBLE);
        }
        if (meshTopologyView != null) {
            meshTopologyView.setVisibility(showTopology ? View.VISIBLE : View.GONE);
            meshTopologyView.setRealPeerCount(connectedEndpoints.size());
        }
        if (tabLiveWaveform != null && tabMeshTopology != null) {
            tabLiveWaveform.setBackgroundResource(
                    showTopology ? R.drawable.bg_pill_neutral_bordeaux : R.drawable.bg_pill_accent);
            tabLiveWaveform.setTextColor(ContextCompat.getColor(
                    this, showTopology ? R.color.text_taupe : R.color.text_ivory));

            tabMeshTopology.setBackgroundResource(
                    showTopology ? R.drawable.bg_pill_accent : R.drawable.bg_pill_neutral_bordeaux);
            tabMeshTopology.setTextColor(ContextCompat.getColor(
                    this, showTopology ? R.color.text_ivory : R.color.text_taupe));
        }
    }

    private void runMeshRelaySimulation() {
        showTelemetryTab(true);
        if (meshTopologyView == null) {
            return;
        }
        meshTopologyView.setRealPeerCount(connectedEndpoints.size());
        tvStatus.setText("Simulating multi-hop RESQMESH-V2 packet relay...");
        meshTopologyView.startRelaySimulation((totalHops, simulatedLatencyMs) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            String simReport = String.format(
                    Locale.US,
                    "MESH RELAY SIMULATION COMPLETE\nRoute: Local Device -> Relay Node B -> Security Hub\nHops: %d | Protocol: %s | Est. Latency: %d ms",
                    totalHops,
                    PacketCryptoEngine.PROTOCOL_VERSION,
                    simulatedLatencyMs
            );
            tvReceived.setText(simReport);
            tvStatus.setText("Relay simulation complete (" + simulatedLatencyMs + " ms)");
        });
    }

    private void updateConnectedUI() {
        btnSend.setEnabled(!connectedEndpoints.isEmpty());
        if (meshTopologyView != null) {
            meshTopologyView.setRealPeerCount(connectedEndpoints.size());
        }
    }

    private void sendLatestEmergency() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || !user.isEmailVerified()) {
            openLogin();
            return;
        }

        if (connectedEndpoints.isEmpty()) {
            showMessage("Connect to a device first.");
            return;
        }

        btnSend.setEnabled(false);
        btnSend.setText("LOADING SOS...");

        repository.getLatestEmergency(
                user.getUid(),
                new EmergencyRepository.Callback<Emergency>() {

                    @Override
                    public void onSuccess(Emergency emergency) {
                        btnSend.setEnabled(!connectedEndpoints.isEmpty());
                        btnSend.setText("SEND LATEST SOS");

                        if (emergency == null || !"ACTIVE".equals(emergency.status)) {
                            showMessage("No active emergency found.");
                            return;
                        }

                        sendEmergencyConfirmation(emergency, user);
                    }

                    @Override
                    public void onError(Exception error) {
                        btnSend.setEnabled(!connectedEndpoints.isEmpty());
                        btnSend.setText("SEND LATEST SOS");
                        showMessage("Unable to load SOS record.");
                    }
                });
    }

    private void sendEmergencyConfirmation(Emergency emergency, FirebaseUser user) {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        dismissActiveDialog();
        activeDialog = new AlertDialog.Builder(this)
                .setTitle("Send Emergency SOS?")
                .setMessage(
                        "Type: " + emergency.type +
                                "\nMessage: " + emergency.message +
                                "\n\nConnected devices: " + connectedEndpoints.size())
                .setNegativeButton("Cancel", null)
                .setPositiveButton("SEND SOS", (dialog, which) ->
                        transmitEmergency(emergency, user))
                .show();
    }

    private void transmitEmergency(Emergency emergency, FirebaseUser user) {
        try {
            JSONObject packet = new JSONObject();

            packet.put("app", "ResQMesh");
            packet.put("kind", "EMERGENCY_SOS");
            packet.put("eventId", emergency.id);
            packet.put("senderUid", user.getUid());
            packet.put("senderDevice", getDeviceName());
            packet.put("type", emergency.type);
            packet.put("message", emergency.message);
            packet.put("latitude", emergency.latitude == null ? JSONObject.NULL : emergency.latitude);
            packet.put("longitude", emergency.longitude == null ? JSONObject.NULL : emergency.longitude);
            packet.put("timestamp", emergency.timestamp);

            PacketCryptoEngine.TelemetrySnapshot snapshot = PacketCryptoEngine.captureTelemetry(this);
            MedicalProfileStore.MedicalProfile ice = new MedicalProfileStore(this).loadProfile();
            packet.put("protocol", snapshot.protocol);
            packet.put("ttl", snapshot.ttl);
            packet.put("hopCount", snapshot.hopCount);
            packet.put("batteryPercent", snapshot.batteryPercent);
            packet.put("networkTransport", snapshot.networkTransport);
            packet.put("sha256Signature", PacketCryptoEngine.computeSignature(emergency));
            packet.put("bloodGroup", ice.bloodGroup);
            packet.put("emergencyContact", ice.emergencyContact);

            byte[] bytes = packet.toString().getBytes(StandardCharsets.UTF_8);

            if (bytes.length > MAX_PACKET_SIZE) {
                showMessage("Packet too large.");
                return;
            }

            for (String endpointId : new HashSet<>(connectedEndpoints)) {
                connectionsClient.sendPayload(endpointId, Payload.fromBytes(bytes))
                        .addOnSuccessListener(unused -> Log.d(TAG, "SOS PAYLOAD ACCEPTED"))
                        .addOnFailureListener(error -> displayApiError("SOS transfer", error));
            }

            pendingOutgoingEvents.add(emergency.id);

            tvReceived.setText("Outgoing SOS: " + emergency.type +
                    "\nAwaiting recipient acknowledgement.");
            tvStatus.setText("SOS transmission initiated.");

        } catch (Exception e) {
            showMessage("Could not prepare SOS.");
        }
    }

    private void handleIncomingPacket(String endpointId, String rawMessage) {
        try {
            JSONObject packet = new JSONObject(rawMessage);

            if (!"ResQMesh".equals(packet.optString("app"))) {
                return;
            }

            if ("SOS_ACK".equals(packet.optString("kind"))) {
                String eventId = packet.optString("eventId");

                if (pendingOutgoingEvents.remove(eventId)) {
                    String device = packet.optString("receiverDevice");
                    tvReceived.setText("SOS ACKNOWLEDGED\nReceived by: " + device);
                    showMessage("SOS delivery acknowledged.");
                }
                return;
            }

            if (!"EMERGENCY_SOS".equals(packet.optString("kind"))) {
                return;
            }

            receiveEmergency(endpointId, packet);

        } catch (Exception e) {
            showMessage("Invalid incoming packet.");
        }
    }

    private void receiveEmergency(String endpointId, JSONObject packet) throws Exception {
        FirebaseUser receiver = FirebaseAuth.getInstance().getCurrentUser();

        if (receiver == null || !receiver.isEmailVerified()) {
            openLogin();
            return;
        }

        final String eventId = packet.getString("eventId");
        final String senderUid = packet.getString("senderUid");
        final String senderDevice = packet.getString("senderDevice");
        final String type = packet.getString("type");
        final String message = packet.getString("message");
        final long timestamp = packet.getLong("timestamp");

        long now = System.currentTimeMillis();

        if (eventId.isEmpty() || eventId.length() > 128 ||
                senderUid.isEmpty() || senderUid.length() > 128 ||
                senderDevice.isEmpty() || senderDevice.length() > 100 ||
                message.length() > 500 ||
                timestamp <= 0 ||
                timestamp > now + 300000 ||
                timestamp < now - TimeUnit.DAYS.toMillis(7)) {
            showMessage("Invalid or expired emergency rejected.");
            return;
        }

        if (senderUid.equals(receiver.getUid())) {
            showMessage("Same-account SOS ignored.");
            return;
        }

        if (!Arrays.asList("Medical", "Accident", "Fire", "Harassment", "Other")
                .contains(type)) {
            showMessage("Invalid emergency type.");
            return;
        }

        final Double latitude;
        final Double longitude;

        if (!packet.isNull("latitude") && !packet.isNull("longitude")) {
            double lat = packet.getDouble("latitude");
            double lon = packet.getDouble("longitude");

            if (!Double.isFinite(lat) || !Double.isFinite(lon) ||
                    lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                showMessage("Invalid coordinates.");
                return;
            }

            latitude = lat;
            longitude = lon;

        } else if (!packet.isNull("latitude") || !packet.isNull("longitude")) {
            showMessage("Incomplete coordinates.");
            return;
        } else {
            latitude = null;
            longitude = null;
        }

        final String localId = UUID.nameUUIDFromBytes(
                (senderUid + "|" + eventId + "|" + receiver.getUid())
                        .getBytes(StandardCharsets.UTF_8)
        ).toString();

        repository.getEmergencyById(
                localId,
                new EmergencyRepository.Callback<Emergency>() {

                    @Override
                    public void onSuccess(Emergency existing) {
                        if (existing != null) {
                            sendAcknowledgement(endpointId, eventId);
                            showMessage("Duplicate SOS already recorded.");
                            return;
                        }

                        Emergency emergency = new Emergency(
                                localId,
                                receiver.getUid(),
                                type,
                                message,
                                latitude,
                                longitude,
                                timestamp,
                                "ACTIVE",
                                false,
                                "NEARBY_RECEIVED"
                        );

                        repository.insertEmergency(
                                emergency,
                                new EmergencyRepository.Callback<Void>() {

                                    @Override
                                    public void onSuccess(Void result) {
                                        tvReceived.setText(
                                                "INCOMING SOS SAVED\n\n" +
                                                        "From: " + senderDevice +
                                                        "\nType: " + type +
                                                        "\nMessage: " + message);

                                        scheduleSynchronization(receiver.getUid());
                                        sendAcknowledgement(endpointId, eventId);

                                        if (!isFinishing() && !isDestroyed()) {
                                            dismissActiveDialog();
                                            activeDialog = new AlertDialog.Builder(NearbyActivity.this)
                                                    .setTitle("Incoming Emergency SOS")
                                                    .setMessage(
                                                            "From: " + senderDevice +
                                                                    "\nType: " + type +
                                                                    "\nMessage: " + message)
                                                    .setPositiveButton("ACKNOWLEDGE", null)
                                                    .show();
                                        }
                                    }

                                    @Override
                                    public void onError(Exception error) {
                                        showMessage("Could not save incoming SOS.");
                                    }
                                });
                    }

                    @Override
                    public void onError(Exception error) {
                        showMessage("Could not check duplicate SOS.");
                    }
                });
    }

    private void sendAcknowledgement(String endpointId, String eventId) {
        try {
            JSONObject ack = new JSONObject();
            ack.put("app", "ResQMesh");
            ack.put("kind", "SOS_ACK");
            ack.put("eventId", eventId);
            ack.put("receiverDevice", getDeviceName());

            connectionsClient.sendPayload(
                    endpointId,
                    Payload.fromBytes(ack.toString().getBytes(StandardCharsets.UTF_8))
            ).addOnFailureListener(error -> Log.e(TAG, "ACK SEND FAILED", error));

        } catch (Exception e) {
            Log.e(TAG, "ACK CREATION FAILED", e);
        }
    }

    private void scheduleSynchronization(String userId) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        Data input = new Data.Builder()
                .putString(EmergencySyncWorker.KEY_USER_ID, userId)
                .build();

        OneTimeWorkRequest request =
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
                request);
    }

    private void stopNearby() {
        mainHandler.removeCallbacksAndMessages(null);
        dismissActiveDialog();
        connectingEndpointId = null;

        connectionsClient.stopAdvertising();
        connectionsClient.stopDiscovery();
        connectionsClient.stopAllEndpoints();

        connectedEndpoints.clear();
        discoveredDevices.clear();
        endpointNames.clear();
        pendingOutgoingEvents.clear();

        deviceContainer.removeAllViews();
        if (waveformNearby != null) {
            waveformNearby.setActive(false);
        }
        updateConnectedUI();

        tvStatus.setText("Status: Disconnected (" + localEndpointName + ")");
        tvReceived.setText("Communication stopped.");
        showMessage("Nearby communication stopped.");
    }

    private void dismissActiveDialog() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = null;
    }

    private void openLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        dismissActiveDialog();

        if (connectionsClient != null) {
            connectionsClient.stopAdvertising();
            connectionsClient.stopDiscovery();
            connectionsClient.stopAllEndpoints();
        }

        super.onDestroy();
    }
}