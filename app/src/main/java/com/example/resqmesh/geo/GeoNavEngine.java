package com.example.resqmesh.geo;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java 11 Haversine geospatial engine & local Safe Zone SharedPreferences store.
 */
public final class GeoNavEngine {

    private static final double EARTH_RADIUS_METERS = 6371000.0;
    private static final String PREFS_NAME = "resqmesh_safe_zones";
    private static final String KEY_ZONES_JSON = "safe_zones_json";

    public static final class SafeZone {
        @NonNull
        public final String id;
        @NonNull
        public final String name;
        public final double latitude;
        public final double longitude;

        public SafeZone(@NonNull String id, @NonNull String name, double latitude, double longitude) {
            this.id = id;
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    private GeoNavEngine() {
    }

    /**
     * Haversine great-circle distance in meters between two WGS84 coordinates.
     */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);

        double sinHalfLat = Math.sin(dLat / 2.0);
        double sinHalfLon = Math.sin(dLon / 2.0);
        double a = sinHalfLat * sinHalfLat
                + Math.cos(rLat1) * Math.cos(rLat2) * sinHalfLon * sinHalfLon;
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_METERS * c;
    }

    /**
     * Initial forward azimuth / bearing in degrees [0, 360) from point 1 to point 2.
     */
    public static double initialBearingDegrees(double lat1, double lon1, double lat2, double lon2) {
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);
        double dLon = Math.toRadians(lon2 - lon1);

        double y = Math.sin(dLon) * Math.cos(rLat2);
        double x = Math.cos(rLat1) * Math.sin(rLat2)
                - Math.sin(rLat1) * Math.cos(rLat2) * Math.cos(dLon);
        double bearing = Math.toDegrees(Math.atan2(y, x));
        double normalized = (bearing + 360.0) % 360.0;
        return normalized >= 360.0 ? 0.0 : normalized;
    }

    @NonNull
    public static String formatDistance(double meters) {
        if (meters < 1000.0) {
            return String.format(Locale.US, "%d m", Math.round(meters));
        }
        return String.format(Locale.US, "%.2f km", meters / 1000.0);
    }

    @NonNull
    public static String cardinalDirection(double degrees) {
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int idx = (int) Math.round(((degrees % 360.0 + 360.0) % 360.0) / 45.0) % 8;
        return dirs[idx];
    }

    @NonNull
    public static List<SafeZone> loadSafeZones(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_ZONES_JSON, null);
        if (raw == null || raw.isEmpty()) {
            List<SafeZone> defaults = createDefaultCampusSafeZones();
            saveSafeZones(context, defaults);
            return defaults;
        }

        List<SafeZone> zones = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                zones.add(new SafeZone(
                        obj.getString("id"),
                        obj.getString("name"),
                        obj.getDouble("latitude"),
                        obj.getDouble("longitude")
                ));
            }
        } catch (Exception ignored) {
        }

        if (zones.isEmpty()) {
            zones = createDefaultCampusSafeZones();
            saveSafeZones(context, zones);
        }
        return zones;
    }

    public static void saveSafeZones(@NonNull Context context, @NonNull List<SafeZone> zones) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        JSONArray array = new JSONArray();
        try {
            for (SafeZone zone : zones) {
                JSONObject obj = new JSONObject();
                obj.put("id", zone.id);
                obj.put("name", zone.name);
                obj.put("latitude", zone.latitude);
                obj.put("longitude", zone.longitude);
                array.put(obj);
            }
        } catch (Exception ignored) {
        }
        prefs.edit().putString(KEY_ZONES_JSON, array.toString()).apply();
    }

    @NonNull
    public static List<SafeZone> pinCurrentLocation(
            @NonNull Context context,
            @NonNull String zoneName,
            double latitude,
            double longitude) {
        List<SafeZone> zones = loadSafeZones(context);
        String id = "pinned-" + System.currentTimeMillis();
        zones.add(0, new SafeZone(id, zoneName, latitude, longitude));
        saveSafeZones(context, zones);
        return zones;
    }

    @NonNull
    private static List<SafeZone> createDefaultCampusSafeZones() {
        List<SafeZone> defaults = new ArrayList<>();
        defaults.add(new SafeZone("gate", "Main Security Gate", 28.6139, 77.2090));
        defaults.add(new SafeZone("medical", "Campus Medical Center", 28.6152, 77.2114));
        defaults.add(new SafeZone("admin", "Admin Help Desk", 28.6125, 77.2072));
        return defaults;
    }
}
