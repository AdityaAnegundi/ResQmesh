package com.example.resqmesh;

import com.example.resqmesh.data.Emergency;
import com.example.resqmesh.emergency.HardwareAlertController;
import com.example.resqmesh.emergency.SafeWalkStore;
import com.example.resqmesh.geo.GeoNavEngine;
import com.example.resqmesh.security.PacketCryptoEngine;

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
 * PacketCryptoEngine SHA-256 determinism & tamper detection, and Morse SOS timing sequence.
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
    public void packetCryptoEngine_sha256IsDeterministicAndVerifies() {
        Emergency emergency = new Emergency(
                "evt-sha-001",
                "uid-001",
                "Medical",
                "Urgent triage",
                28.613900,
                77.209000,
                1765218000000L,
                "ACTIVE",
                false,
                "ANDROID_APP"
        );

        String sig1 = PacketCryptoEngine.computeSignature(emergency);
        String sig2 = PacketCryptoEngine.computeSignature(
                "evt-sha-001", "Medical", 28.613900, 77.209000, 1765218000000L);

        assertNotNull(sig1);
        assertEquals(64, sig1.length());
        assertEquals(sig1, sig2);
        assertTrue(PacketCryptoEngine.verifySignature(emergency, sig1));
        assertEquals(12, PacketCryptoEngine.shortSignature(sig1).length());
    }

    @Test
    public void packetCryptoEngine_detectsCoordinateAndFieldTampering() {
        long ts = 1765218000000L;
        Emergency original = new Emergency(
                "evt-tamper-1",
                "uid-1",
                "Fire",
                "Fire alarm",
                12.971600,
                77.594600,
                ts,
                "ACTIVE",
                false,
                "ANDROID_APP"
        );
        String originalHash = PacketCryptoEngine.computeSignature(original);

        // Tamper latitude slightly
        Emergency tamperedLat = new Emergency(
                "evt-tamper-1", "uid-1", "Fire", "Fire alarm",
                12.971605, 77.594600, ts, "ACTIVE", false, "ANDROID_APP"
        );
        assertFalse(PacketCryptoEngine.verifySignature(tamperedLat, originalHash));

        // Tamper type
        Emergency tamperedType = new Emergency(
                "evt-tamper-1", "uid-1", "Other", "Fire alarm",
                12.971600, 77.594600, ts, "ACTIVE", false, "ANDROID_APP"
        );
        assertFalse(PacketCryptoEngine.verifySignature(tamperedType, originalHash));

        // Tamper timestamp
        Emergency tamperedTs = new Emergency(
                "evt-tamper-1", "uid-1", "Fire", "Fire alarm",
                12.971600, 77.594600, ts + 1L, "ACTIVE", false, "ANDROID_APP"
        );
        assertFalse(PacketCryptoEngine.verifySignature(tamperedTs, originalHash));
    }

    @Test
    public void morseSosSequence_matchesStandardDotsDashesAndTiming() {
        HardwareAlertController.MorseStep[] steps = HardwareAlertController.getMorseSosSequence();
        assertEquals(18, steps.length); // 9 ON pulses + 9 OFF gaps

        int[] onPulses = new int[9];
        int pulseIdx = 0;
        for (int i = 0; i < steps.length; i++) {
            assertTrue("Step duration must be positive", steps[i].durationMs > 0);
            boolean expectedTorchOn = (i % 2 == 0);
            assertEquals("Steps must alternate ON and OFF", expectedTorchOn, steps[i].torchOn);
            if (steps[i].torchOn) {
                onPulses[pulseIdx++] = (int) steps[i].durationMs;
            }
        }
        assertEquals(9, pulseIdx);

        // First 3 pulses (S): short dots
        assertTrue(onPulses[0] == onPulses[1] && onPulses[1] == onPulses[2]);
        // Middle 3 pulses (O): long dashes (> 2x dot duration)
        assertTrue(onPulses[3] == onPulses[4] && onPulses[4] == onPulses[5]);
        assertTrue(onPulses[3] >= onPulses[0] * 3);
        // Last 3 pulses (S): short dots matching first 3
        assertTrue(onPulses[6] == onPulses[0] && onPulses[7] == onPulses[0] && onPulses[8] == onPulses[0]);
    }

    @Test
    public void offlineSmsBody_containsTypeSignatureGpsLinkAndBloodGroup() {
        String body = HardwareAlertController.buildOfflineSmsBody(
                "Medical", "A1B2C3D4E5F6", 28.613900, 77.209000, "O+");
        assertTrue(body.contains("MEDICAL"));
        assertTrue(body.contains("A1B2C3D4E5F6"));
        assertTrue(body.contains("Blood: O+"));
        assertTrue(body.contains("https://maps.google.com/?q=28.613900,77.209000"));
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

    @Test
    public void geoNavEngine_haversineDistance_isAccurate() {
        assertEquals(0.0, GeoNavEngine.distanceMeters(28.6139, 77.2090, 28.6139, 77.2090), 0.001);

        // 1 degree along a meridian at R = 6,371,000 m is ~111,194.93 m
        double oneDegLatMeters = GeoNavEngine.distanceMeters(0.0, 0.0, 1.0, 0.0);
        assertEquals(111194.93, oneDegLatMeters, 5.0);

        // New York (40.7128, -74.0060) to Los Angeles (34.0522, -118.2437) ~ 3,935.7 km on spherical Earth
        double nycToLa = GeoNavEngine.distanceMeters(40.7128, -74.0060, 34.0522, -118.2437);
        assertTrue(nycToLa > 3_920_000.0 && nycToLa < 3_955_000.0);
    }

    @Test
    public void geoNavEngine_initialBearing_isBoundedAndAccurate() {
        double north = GeoNavEngine.initialBearingDegrees(0.0, 0.0, 1.0, 0.0);
        double east = GeoNavEngine.initialBearingDegrees(0.0, 0.0, 0.0, 1.0);
        double south = GeoNavEngine.initialBearingDegrees(1.0, 0.0, 0.0, 0.0);
        double west = GeoNavEngine.initialBearingDegrees(0.0, 1.0, 0.0, 0.0);

        assertEquals(0.0, north, 0.1);
        assertEquals(90.0, east, 0.1);
        assertEquals(180.0, south, 0.1);
        assertEquals(270.0, west, 0.1);

        for (double bearing : new double[]{north, east, south, west}) {
            assertTrue(bearing >= 0.0 && bearing < 360.0);
        }
        assertEquals("N", GeoNavEngine.cardinalDirection(north));
        assertEquals("E", GeoNavEngine.cardinalDirection(east));
        assertEquals("S", GeoNavEngine.cardinalDirection(south));
        assertEquals("W", GeoNavEngine.cardinalDirection(west));
    }

    @Test
    public void safeWalkStore_pinEvaluation_distinguishesSafeDuressAndInvalid() {
        assertEquals(
                SafeWalkStore.PinResult.SAFE_PIN,
                SafeWalkStore.evaluatePin("1234", "1234", "9999")
        );
        assertEquals(
                SafeWalkStore.PinResult.DURESS_PIN,
                SafeWalkStore.evaluatePin("9999", "1234", "9999")
        );
        assertEquals(
                SafeWalkStore.PinResult.INVALID_PIN,
                SafeWalkStore.evaluatePin("0000", "1234", "9999")
        );
        assertEquals(
                SafeWalkStore.PinResult.INVALID_PIN,
                SafeWalkStore.evaluatePin("123", "1234", "9999")
        );
        assertEquals(
                SafeWalkStore.PinResult.INVALID_PIN,
                SafeWalkStore.evaluatePin("", "1234", "9999")
        );
        assertEquals(
                SafeWalkStore.PinResult.INVALID_PIN,
                SafeWalkStore.evaluatePin(null, "1234", "9999")
        );
        assertTrue(SafeWalkStore.isValidFourDigitPin("1234"));
        assertFalse(SafeWalkStore.isValidFourDigitPin("12a4"));
        assertFalse(SafeWalkStore.isValidFourDigitPin("12345"));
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
