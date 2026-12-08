package com.example.resqmesh;

import com.example.resqmesh.data.Emergency;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Automated JVM unit tests for ResQMesh Emergency model, SOS JSON packet validation,
 * GPS bounds, packet size limits, and deterministic duplicate ID generation.
 */
public class ResQMeshUnitTest {

    private static final int MAX_PACKET_SIZE = 30000;
    private static final Set<String> VALID_TYPES = new HashSet<>(
            Arrays.asList("Medical", "Accident", "Fire", "Harassment", "Other")
    );

    @Test
    public void emergencyModel_preservesAllFieldsAndValidCoordinates() {
        long now = 1765217647000L;
        Emergency emergency = new Emergency(
                "evt-101",
                "uid-alpha",
                "Medical",
                "Sprained ankle near North Gate",
                37.421998,
                -122.084058,
                now,
                "ACTIVE",
                false,
                "ANDROID_APP"
        );

        assertEquals("evt-101", emergency.id);
        assertEquals("uid-alpha", emergency.userId);
        assertEquals("Medical", emergency.type);
        assertEquals("Sprained ankle near North Gate", emergency.message);
        assertNotNull(emergency.latitude);
        assertNotNull(emergency.longitude);
        assertEquals(37.421998, emergency.latitude, 1e-6);
        assertEquals(-122.084058, emergency.longitude, 1e-6);
        assertEquals(now, emergency.timestamp);
        assertEquals("ACTIVE", emergency.status);
        assertFalse(emergency.syncStatus);
        assertEquals("ANDROID_APP", emergency.source);
    }

    @Test
    public void emergencyModel_supportsNullCoordinatesAndResolvedSyncedState() {
        long now = System.currentTimeMillis();
        Emergency emergency = new Emergency(
                "evt-102",
                "uid-beta",
                "Fire",
                "Smoke detected in Lab 3",
                null,
                null,
                now,
                "RESOLVED",
                true,
                "NEARBY_RECEIVED"
        );

        assertNull(emergency.latitude);
        assertNull(emergency.longitude);
        assertEquals("RESOLVED", emergency.status);
        assertTrue(emergency.syncStatus);
        assertEquals("NEARBY_RECEIVED", emergency.source);
    }

    @Test
    public void sosJsonPacket_creationAndValidation_succeedsForAllValidTypes() {
        long now = System.currentTimeMillis();
        for (String type : VALID_TYPES) {
            Emergency emergency = new Emergency(
                    UUID.randomUUID().toString(),
                    "sender-1",
                    type,
                    "Assistance needed",
                    28.6139,
                    77.2090,
                    now,
                    "ACTIVE",
                    false,
                    "ANDROID_APP"
            );
            String json = buildSosJsonPacket(emergency, "ResQMesh-Pixel-ABCD");
            assertTrue(json.contains("\"app\":\"ResQMesh\""));
            assertTrue(json.contains("\"kind\":\"EMERGENCY_SOS\""));
            assertTrue(json.contains("\"type\":\"" + type + "\""));

            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            assertTrue(bytes.length <= MAX_PACKET_SIZE);
            assertTrue(validateIncomingPacket(parseFlatJson(json), bytes.length, now));
        }
    }

    @Test
    public void sosJsonPacket_rejectsInvalidType() {
        long now = System.currentTimeMillis();
        Emergency emergency = new Emergency(
                "evt-bad-type",
                "sender-1",
                "Earthquake",
                "Invalid category test",
                12.9716,
                77.5946,
                now,
                "ACTIVE",
                false,
                "ANDROID_APP"
        );
        String json = buildSosJsonPacket(emergency, "ResQMesh-Device");
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        assertFalse(validateIncomingPacket(parseFlatJson(json), bytes.length, now));
    }

    @Test
    public void sosJsonPacket_validatesGpsBoundsAndIncompleteCoordinates() {
        long now = System.currentTimeMillis();

        // Valid boundary coordinates (-90..90, -180..180)
        Emergency boundaryValid = new Emergency(
                "evt-bounds-ok", "sender-1", "Other", "Boundary check",
                -90.0, 180.0, now, "ACTIVE", false, "ANDROID_APP"
        );
        String validJson = buildSosJsonPacket(boundaryValid, "ResQMesh-Unit");
        assertTrue(validateIncomingPacket(
                parseFlatJson(validJson),
                validJson.getBytes(StandardCharsets.UTF_8).length,
                now
        ));

        // Null coordinates (both null) -> valid offline fallback
        Emergency nullBoth = new Emergency(
                "evt-null-ok", "sender-1", "Accident", "No GPS",
                null, null, now, "ACTIVE", false, "ANDROID_APP"
        );
        String nullJson = buildSosJsonPacket(nullBoth, "ResQMesh-Unit");
        assertTrue(validateIncomingPacket(
                parseFlatJson(nullJson),
                nullJson.getBytes(StandardCharsets.UTF_8).length,
                now
        ));

        // Out-of-range latitude (> 90)
        Emergency badLat = new Emergency(
                "evt-bad-lat", "sender-1", "Medical", "Bad lat",
                90.001, 10.0, now, "ACTIVE", false, "ANDROID_APP"
        );
        String badLatJson = buildSosJsonPacket(badLat, "ResQMesh-Unit");
        assertFalse(validateIncomingPacket(
                parseFlatJson(badLatJson),
                badLatJson.getBytes(StandardCharsets.UTF_8).length,
                now
        ));

        // Out-of-range longitude (< -180)
        Emergency badLon = new Emergency(
                "evt-bad-lon", "sender-1", "Medical", "Bad lon",
                10.0, -180.5, now, "ACTIVE", false, "ANDROID_APP"
        );
        String badLonJson = buildSosJsonPacket(badLon, "ResQMesh-Unit");
        assertFalse(validateIncomingPacket(
                parseFlatJson(badLonJson),
                badLonJson.getBytes(StandardCharsets.UTF_8).length,
                now
        ));

        // Incomplete coordinates (only latitude present, longitude null)
        Emergency incomplete = new Emergency(
                "evt-incomplete", "sender-1", "Harassment", "Half GPS",
                25.0, null, now, "ACTIVE", false, "ANDROID_APP"
        );
        String incJson = buildSosJsonPacket(incomplete, "ResQMesh-Unit");
        assertFalse(validateIncomingPacket(
                parseFlatJson(incJson),
                incJson.getBytes(StandardCharsets.UTF_8).length,
                now
        ));
    }

    @Test
    public void sosJsonPacket_rejectsOversizedPayloadOver30000Bytes() {
        long now = System.currentTimeMillis();
        StringBuilder oversizedMsg = new StringBuilder();
        for (int i = 0; i < 30500; i++) {
            oversizedMsg.append('A');
        }
        Emergency oversized = new Emergency(
                "evt-oversized", "sender-1", "Other", oversizedMsg.toString(),
                0.0, 0.0, now, "ACTIVE", false, "ANDROID_APP"
        );
        String json = buildSosJsonPacket(oversized, "ResQMesh-Unit");
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        assertTrue(bytes.length > MAX_PACKET_SIZE);
        assertFalse(validateIncomingPacket(parseFlatJson(json), bytes.length, now));
    }

    @Test
    public void deterministicDuplicateLocalId_matchesNearbyDeduplicationRule() {
        String senderUid = "user-sender-001";
        String eventId = "evt-9999-abcd";
        String receiverUid = "user-receiver-002";

        String first = computeLocalDuplicateId(senderUid, eventId, receiverUid);
        String second = computeLocalDuplicateId(senderUid, eventId, receiverUid);
        String differentReceiver = computeLocalDuplicateId(senderUid, eventId, "user-receiver-003");
        String differentEvent = computeLocalDuplicateId(senderUid, "evt-0000-wxyz", receiverUid);

        assertEquals(first, second);
        assertNotEquals(first, differentReceiver);
        assertNotEquals(first, differentEvent);
        assertEquals(36, first.length());
    }

    private static String computeLocalDuplicateId(String senderUid, String eventId, String receiverUid) {
        return UUID.nameUUIDFromBytes(
                (senderUid + "|" + eventId + "|" + receiverUid).getBytes(StandardCharsets.UTF_8)
        ).toString();
    }

    private static String buildSosJsonPacket(Emergency emergency, String senderDevice) {
        return "{"
                + "\"app\":\"ResQMesh\","
                + "\"kind\":\"EMERGENCY_SOS\","
                + "\"eventId\":\"" + escapeJson(emergency.id) + "\","
                + "\"senderUid\":\"" + escapeJson(emergency.userId) + "\","
                + "\"senderDevice\":\"" + escapeJson(senderDevice) + "\","
                + "\"type\":\"" + escapeJson(emergency.type) + "\","
                + "\"message\":\"" + escapeJson(emergency.message) + "\","
                + "\"latitude\":" + (emergency.latitude == null ? "null" : emergency.latitude) + ","
                + "\"longitude\":" + (emergency.longitude == null ? "null" : emergency.longitude) + ","
                + "\"timestamp\":" + emergency.timestamp
                + "}";
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static Map<String, String> parseFlatJson(String json) {
        Map<String, String> map = new HashMap<>();
        String body = json.trim();
        if (body.startsWith("{") && body.endsWith("}")) {
            body = body.substring(1, body.length() - 1);
        }
        String[] pairs = body.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
        for (String pair : pairs) {
            int colon = pair.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = stripQuotes(pair.substring(0, colon).trim());
            String val = stripQuotes(pair.substring(colon + 1).trim());
            map.put(key, val);
        }
        return map;
    }

    private static String stripQuotes(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }

    private static boolean validateIncomingPacket(Map<String, String> packet, int byteLength, long nowMs) {
        if (byteLength <= 0 || byteLength > MAX_PACKET_SIZE) {
            return false;
        }
        if (!"ResQMesh".equals(packet.get("app")) || !"EMERGENCY_SOS".equals(packet.get("kind"))) {
            return false;
        }
        String eventId = packet.get("eventId");
        String senderUid = packet.get("senderUid");
        String senderDevice = packet.get("senderDevice");
        String type = packet.get("type");
        String message = packet.get("message");
        String tsRaw = packet.get("timestamp");

        if (eventId == null || eventId.isEmpty() || eventId.length() > 128) {
            return false;
        }
        if (senderUid == null || senderUid.isEmpty() || senderUid.length() > 128) {
            return false;
        }
        if (senderDevice == null || senderDevice.isEmpty() || senderDevice.length() > 100) {
            return false;
        }
        if (type == null || !VALID_TYPES.contains(type)) {
            return false;
        }
        if (message == null || message.length() > 500) {
            return false;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(tsRaw);
        } catch (Exception e) {
            return false;
        }
        long sevenDaysMs = 7L * 24L * 60L * 60L * 1000L;
        if (timestamp <= 0 || timestamp > nowMs + 300000L || timestamp < nowMs - sevenDaysMs) {
            return false;
        }

        String latRaw = packet.get("latitude");
        String lonRaw = packet.get("longitude");
        boolean hasLat = latRaw != null && !"null".equals(latRaw);
        boolean hasLon = lonRaw != null && !"null".equals(lonRaw);

        if (hasLat && hasLon) {
            try {
                double lat = Double.parseDouble(latRaw);
                double lon = Double.parseDouble(lonRaw);
                if (!Double.isFinite(lat) || !Double.isFinite(lon)
                        || lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        } else if (hasLat || hasLon) {
            return false;
        }

        return true;
    }
}
