package com.example.resqmesh.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Local ICE Medical ID Vault backed by SharedPreferences.
 */
public final class MedicalProfileStore {

    private static final String PREFS_NAME = "resqmesh_medical_vault";
    private static final String KEY_FULL_NAME = "full_name";
    private static final String KEY_BLOOD_GROUP = "blood_group";
    private static final String KEY_ALLERGIES = "allergies";
    private static final String KEY_EMERGENCY_CONTACT = "emergency_contact";

    public static final class MedicalProfile {
        @NonNull
        public final String fullName;
        @NonNull
        public final String bloodGroup;
        @NonNull
        public final String allergies;
        @NonNull
        public final String emergencyContact;

        public MedicalProfile(
                @NonNull String fullName,
                @NonNull String bloodGroup,
                @NonNull String allergies,
                @NonNull String emergencyContact) {
            this.fullName = fullName;
            this.bloodGroup = bloodGroup;
            this.allergies = allergies;
            this.emergencyContact = emergencyContact;
        }

        public boolean isConfigured() {
            return !fullName.isEmpty() || !bloodGroup.isEmpty() || !emergencyContact.isEmpty();
        }

        @NonNull
        public String buildIceSummary() {
            StringBuilder sb = new StringBuilder();
            if (!bloodGroup.isEmpty()) {
                sb.append("Blood: ").append(bloodGroup);
            }
            if (!emergencyContact.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append(" | ");
                }
                sb.append("ICE: ").append(emergencyContact);
            }
            return sb.toString();
        }
    }

    private final SharedPreferences prefs;

    public MedicalProfileStore(@NonNull Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public void saveProfile(@NonNull MedicalProfile profile) {
        prefs.edit()
                .putString(KEY_FULL_NAME, profile.fullName.trim())
                .putString(KEY_BLOOD_GROUP, profile.bloodGroup.trim())
                .putString(KEY_ALLERGIES, profile.allergies.trim())
                .putString(KEY_EMERGENCY_CONTACT, profile.emergencyContact.trim())
                .apply();
    }

    @NonNull
    public MedicalProfile loadProfile() {
        return new MedicalProfile(
                safeGet(KEY_FULL_NAME),
                safeGet(KEY_BLOOD_GROUP),
                safeGet(KEY_ALLERGIES),
                safeGet(KEY_EMERGENCY_CONTACT)
        );
    }

    @NonNull
    private String safeGet(@NonNull String key) {
        String val = prefs.getString(key, "");
        return val != null ? val : "";
    }
}
