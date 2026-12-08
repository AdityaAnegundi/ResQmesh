package com.example.resqmesh.data;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.resqmesh.LoginActivity;
import com.example.resqmesh.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class MedicalProfileActivity extends AppCompatActivity {

    private TextInputEditText etMedicalName;
    private ChipGroup cgBloodGroup;
    private TextInputEditText etAllergies;
    private TextInputEditText etEmergencyPhone;
    private TextView tvMedicalVaultStatus;
    private MedicalProfileStore store;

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

        setContentView(R.layout.activity_medical_profile);

        store = new MedicalProfileStore(this);

        ImageButton btnMedicalBack = findViewById(R.id.btnMedicalBack);
        etMedicalName = findViewById(R.id.etMedicalName);
        cgBloodGroup = findViewById(R.id.cgBloodGroup);
        etAllergies = findViewById(R.id.etAllergies);
        etEmergencyPhone = findViewById(R.id.etEmergencyPhone);
        tvMedicalVaultStatus = findViewById(R.id.tvMedicalVaultStatus);
        MaterialButton btnSaveMedicalProfile = findViewById(R.id.btnSaveMedicalProfile);

        btnMedicalBack.setOnClickListener(v -> finish());
        btnSaveMedicalProfile.setOnClickListener(v -> saveProfile());

        loadSavedProfile();
    }

    private void loadSavedProfile() {
        MedicalProfileStore.MedicalProfile profile = store.loadProfile();
        etMedicalName.setText(profile.fullName);
        etAllergies.setText(profile.allergies);
        etEmergencyPhone.setText(profile.emergencyContact);
        selectBloodGroupChip(profile.bloodGroup);

        if (profile.isConfigured()) {
            tvMedicalVaultStatus.setText("ICE Active: " + profile.buildIceSummary());
        } else {
            tvMedicalVaultStatus.setText("No ICE details saved yet.");
        }
    }

    private void selectBloodGroupChip(String bloodGroup) {
        if (bloodGroup == null || bloodGroup.isEmpty()) {
            return;
        }
        switch (bloodGroup) {
            case "A+":
                cgBloodGroup.check(R.id.chipBloodAPos);
                break;
            case "A-":
                cgBloodGroup.check(R.id.chipBloodANeg);
                break;
            case "B+":
                cgBloodGroup.check(R.id.chipBloodBPos);
                break;
            case "B-":
                cgBloodGroup.check(R.id.chipBloodBNeg);
                break;
            case "O+":
                cgBloodGroup.check(R.id.chipBloodOPos);
                break;
            case "O-":
                cgBloodGroup.check(R.id.chipBloodONeg);
                break;
            case "AB+":
                cgBloodGroup.check(R.id.chipBloodABPos);
                break;
            case "AB-":
                cgBloodGroup.check(R.id.chipBloodABNeg);
                break;
            default:
                break;
        }
    }

    private void saveProfile() {
        String name = etMedicalName.getText() != null ? etMedicalName.getText().toString().trim() : "";
        String allergies = etAllergies.getText() != null ? etAllergies.getText().toString().trim() : "";
        String phone = etEmergencyPhone.getText() != null ? etEmergencyPhone.getText().toString().trim() : "";

        String bloodGroup = "";
        int checkedId = cgBloodGroup.getCheckedChipId();
        if (checkedId != -1) {
            Chip chip = findViewById(checkedId);
            if (chip != null && chip.getText() != null) {
                bloodGroup = chip.getText().toString().trim();
            }
        }

        MedicalProfileStore.MedicalProfile profile =
                new MedicalProfileStore.MedicalProfile(name, bloodGroup, allergies, phone);
        store.saveProfile(profile);

        tvMedicalVaultStatus.setText(
                profile.isConfigured()
                        ? "Saved locally • " + profile.buildIceSummary()
                        : "Saved empty profile"
        );
        Toast.makeText(this, "ICE Medical ID saved securely on device.", Toast.LENGTH_SHORT).show();
    }
}
