package com.example.resqmesh.emergency;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Local Safe Walk Escort PIN configuration & verification store backed by SharedPreferences.
 */
public final class SafeWalkStore {

    public enum PinResult {
        SAFE_PIN,
        DURESS_PIN,
        INVALID_PIN
    }

    public static final String DEFAULT_SAFE_PIN = "1234";
    public static final String DEFAULT_DURESS_PIN = "9999";

    private static final String PREFS_NAME = "resqmesh_safe_walk_store";
    private static final String KEY_SAFE_PIN = "safe_pin";
    private static final String KEY_DURESS_PIN = "duress_pin";

    private final SharedPreferences prefs;

    public SafeWalkStore(@NonNull Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public String getSafePin() {
        String pin = prefs.getString(KEY_SAFE_PIN, DEFAULT_SAFE_PIN);
        return isValidFourDigitPin(pin) ? pin : DEFAULT_SAFE_PIN;
    }

    @NonNull
    public String getDuressPin() {
        String pin = prefs.getString(KEY_DURESS_PIN, DEFAULT_DURESS_PIN);
        return isValidFourDigitPin(pin) ? pin : DEFAULT_DURESS_PIN;
    }

    public boolean savePins(@NonNull String safePin, @NonNull String duressPin) {
        if (!isValidFourDigitPin(safePin) || !isValidFourDigitPin(duressPin)) {
            return false;
        }
        if (safePin.equals(duressPin)) {
            return false;
        }
        prefs.edit()
                .putString(KEY_SAFE_PIN, safePin)
                .putString(KEY_DURESS_PIN, duressPin)
                .apply();
        return true;
    }

    @NonNull
    public PinResult verifyPin(@Nullable String enteredPin) {
        return evaluatePin(enteredPin, getSafePin(), getDuressPin());
    }

    /**
     * Pure JVM-testable PIN evaluation distinguishing Safe PIN, Duress PIN, and invalid entries.
     */
    @NonNull
    public static PinResult evaluatePin(
            @Nullable String enteredPin,
            @Nullable String safePin,
            @Nullable String duressPin) {
        if (!isValidFourDigitPin(enteredPin)) {
            return PinResult.INVALID_PIN;
        }
        if (safePin != null && enteredPin.equals(safePin)) {
            return PinResult.SAFE_PIN;
        }
        if (duressPin != null && enteredPin.equals(duressPin)) {
            return PinResult.DURESS_PIN;
        }
        return PinResult.INVALID_PIN;
    }

    public static boolean isValidFourDigitPin(@Nullable String pin) {
        if (pin == null || pin.length() != 4) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            if (!Character.isDigit(pin.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
