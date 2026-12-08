package com.example.resqmesh.security;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.resqmesh.data.Emergency;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Pure Java 11 cryptographic telemetry & SOS packet enrichment engine.
 * Computes SHA-256 payload signatures and attaches live battery/network/mesh routing headers.
 */
public final class PacketCryptoEngine {

    public static final String PROTOCOL_VERSION = "RESQMESH-V2";
    public static final int DEFAULT_TTL = 3;
    public static final int INITIAL_HOP_COUNT = 0;

    public static final class TelemetrySnapshot {
        public final int batteryPercent;
        public final boolean isCharging;
        public final String networkTransport;
        public final int ttl;
        public final int hopCount;
        public final String protocol;

        public TelemetrySnapshot(
                int batteryPercent,
                boolean isCharging,
                @NonNull String networkTransport,
                int ttl,
                int hopCount,
                @NonNull String protocol) {
            this.batteryPercent = batteryPercent;
            this.isCharging = isCharging;
            this.networkTransport = networkTransport;
            this.ttl = ttl;
            this.hopCount = hopCount;
            this.protocol = protocol;
        }
    }

    private PacketCryptoEngine() {
    }

    /**
     * Computes a deterministic 64-character lowercase SHA-256 hex signature over
     * canonical emergency fields (emergencyId + type + lat + lng + timestamp).
     */
    @NonNull
    public static String computeSignature(
            @NonNull String emergencyId,
            @NonNull String type,
            @Nullable Double latitude,
            @Nullable Double longitude,
            long timestamp) {

        String canonical = buildCanonicalString(emergencyId, type, latitude, longitude, timestamp);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable on JVM", e);
        }
    }

    @NonNull
    public static String computeSignature(@NonNull Emergency emergency) {
        String id = emergency.id != null ? emergency.id : "";
        String type = emergency.type != null ? emergency.type : "";
        return computeSignature(id, type, emergency.latitude, emergency.longitude, emergency.timestamp);
    }

    public static boolean verifySignature(@NonNull Emergency emergency, @Nullable String expectedHash) {
        if (expectedHash == null || expectedHash.length() != 64) {
            return false;
        }
        String recomputed = computeSignature(emergency);
        return MessageDigest.isEqual(
                recomputed.getBytes(StandardCharsets.UTF_8),
                expectedHash.toLowerCase(Locale.US).getBytes(StandardCharsets.UTF_8)
        );
    }

    @NonNull
    public static String shortSignature(@NonNull String fullHash) {
        if (fullHash.length() <= 12) {
            return fullHash.toUpperCase(Locale.US);
        }
        return fullHash.substring(0, 12).toUpperCase(Locale.US);
    }

    @NonNull
    public static String buildCanonicalString(
            @NonNull String emergencyId,
            @NonNull String type,
            @Nullable Double latitude,
            @Nullable Double longitude,
            long timestamp) {
        String latStr = latitude != null ? String.format(Locale.US, "%.6f", latitude) : "null";
        String lngStr = longitude != null ? String.format(Locale.US, "%.6f", longitude) : "null";
        return emergencyId + "|" + type + "|" + latStr + "|" + lngStr + "|" + timestamp;
    }

    @NonNull
    public static TelemetrySnapshot captureTelemetry(@NonNull Context context) {
        int batteryPct = readBatteryPercent(context);
        boolean charging = isDeviceCharging(context);
        String transport = readNetworkTransport(context);
        return new TelemetrySnapshot(
                batteryPct,
                charging,
                transport,
                DEFAULT_TTL,
                INITIAL_HOP_COUNT,
                PROTOCOL_VERSION
        );
    }

    public static int readBatteryPercent(@NonNull Context context) {
        BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        if (bm != null) {
            int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (cap >= 0 && cap <= 100) {
                return cap;
            }
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent status = context.registerReceiver(null, filter);
        if (status != null) {
            int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
                return (int) ((level * 100f) / scale);
            }
        }
        return -1;
    }

    public static boolean isDeviceCharging(@NonNull Context context) {
        Intent status = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (status == null) {
            return false;
        }
        int plug = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        return plug == BatteryManager.BATTERY_STATUS_CHARGING
                || plug == BatteryManager.BATTERY_STATUS_FULL;
    }

    @NonNull
    public static String readNetworkTransport(@NonNull Context context) {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return "Offline";
        }
        try {
            Network active = cm.getActiveNetwork();
            if (active == null) {
                return "Offline";
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            if (caps == null) {
                return "Offline";
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return "Wi-Fi";
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return "Cellular";
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                return "Ethernet";
            }
        } catch (SecurityException ignored) {
            return "Restricted";
        }
        return "Offline";
    }

    /**
     * Builds an enriched, signed JSONObject telemetry packet for audit inspection or mesh relay.
     */
    @NonNull
    public static JSONObject buildTelemetryPacket(
            @NonNull Context context,
            @NonNull Emergency emergency,
            @Nullable String bloodGroup,
            @Nullable String emergencyContact) throws JSONException {

        TelemetrySnapshot snapshot = captureTelemetry(context);
        String signature = computeSignature(emergency);

        JSONObject root = new JSONObject();
        root.put("protocol", snapshot.protocol);
        root.put("ttl", snapshot.ttl);
        root.put("hopCount", snapshot.hopCount);
        root.put("emergencyId", emergency.id);
        root.put("userId", emergency.userId);
        root.put("type", emergency.type);
        root.put("message", emergency.message);
        root.put("latitude", emergency.latitude != null ? emergency.latitude : JSONObject.NULL);
        root.put("longitude", emergency.longitude != null ? emergency.longitude : JSONObject.NULL);
        root.put("timestamp", emergency.timestamp);
        root.put("status", emergency.status);
        root.put("source", emergency.source);
        root.put("syncStatus", emergency.syncStatus);

        JSONObject deviceTelemetry = new JSONObject();
        deviceTelemetry.put("batteryPercent", snapshot.batteryPercent);
        deviceTelemetry.put("charging", snapshot.isCharging);
        deviceTelemetry.put("networkTransport", snapshot.networkTransport);
        root.put("deviceTelemetry", deviceTelemetry);

        JSONObject ice = new JSONObject();
        ice.put("bloodGroup", bloodGroup != null && !bloodGroup.isEmpty() ? bloodGroup : "UNSET");
        ice.put("emergencyContact", emergencyContact != null && !emergencyContact.isEmpty() ? emergencyContact : "UNSET");
        root.put("iceMedicalId", ice);

        root.put("sha256Signature", signature);
        return root;
    }
}
