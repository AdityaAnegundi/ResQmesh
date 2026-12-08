package com.example.resqmesh.emergency;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import com.example.resqmesh.LoginActivity;
import com.example.resqmesh.R;
import com.example.resqmesh.data.Emergency;
import com.example.resqmesh.data.EmergencyRepository;
import com.example.resqmesh.data.MedicalProfileStore;
import com.example.resqmesh.security.IncidentPdfExporter;
import com.example.resqmesh.security.PacketCryptoEngine;
import com.example.resqmesh.ui.SignalBarsView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class EmergencyHistoryActivity extends AppCompatActivity {

    private LinearLayout historyContainer;
    private TextView tvHistoryCount;
    private TextView tvActiveCount;
    private TextView tvSyncSummary;
    private View tvEmptyHistoryCard;
    private SignalBarsView signalBarsHistory;
    private EmergencyRepository repository;
    private LiveData<List<Emergency>> historyLiveData;
    private BottomSheetDialog telemetrySheet;

    private final Observer<List<Emergency>> historyObserver =
            this::displayHistory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || !user.isEmailVerified()) {
            openLogin();
            return;
        }

        setContentView(R.layout.activity_history);

        ImageButton btnBack = findViewById(R.id.btnHistoryBack);
        TextView bannerHistoryAction = findViewById(R.id.bannerHistoryAction);
        historyContainer = findViewById(R.id.historyContainer);
        tvHistoryCount = findViewById(R.id.tvHistoryCount);
        tvActiveCount = findViewById(R.id.tvActiveCount);
        tvSyncSummary = findViewById(R.id.tvSyncSummary);
        tvEmptyHistoryCard = findViewById(R.id.tvEmptyHistoryCard);
        signalBarsHistory = findViewById(R.id.signalBarsHistory);

        btnBack.setOnClickListener(v -> finish());
        bannerHistoryAction.setOnClickListener(v -> finish());

        repository = new EmergencyRepository(this);
        historyLiveData = repository.observeEmergencies(user.getUid());
        historyLiveData.observe(this, historyObserver);
    }

    private void displayHistory(List<Emergency> emergencies) {

        historyContainer.removeAllViews();

        if (emergencies == null || emergencies.isEmpty()) {
            tvHistoryCount.setText("0");
            tvActiveCount.setText("0");
            tvSyncSummary.setText("No Logs");
            tvSyncSummary.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvEmptyHistoryCard.setVisibility(View.VISIBLE);
            signalBarsHistory.setValues(new float[]{0.15f, 0.20f, 0.15f, 0.25f, 0.18f, 0.22f, 0.15f, 0.20f});
            return;
        }

        tvEmptyHistoryCard.setVisibility(View.GONE);
        tvHistoryCount.setText(String.valueOf(emergencies.size()));

        int activeCount = 0;
        int pendingCount = 0;
        float[] barValues = new float[10];
        for (int i = 0; i < emergencies.size(); i++) {
            Emergency e = emergencies.get(i);
            if ("ACTIVE".equalsIgnoreCase(e.status)) {
                activeCount++;
            }
            if (!e.syncStatus) {
                pendingCount++;
            }
            historyContainer.addView(createAlertCard(e));
        }

        for (int i = 0; i < barValues.length; i++) {
            if (i < emergencies.size()) {
                Emergency item = emergencies.get(i);
                barValues[i] = "ACTIVE".equalsIgnoreCase(item.status) ? 0.92f : 0.56f;
            } else {
                barValues[i] = 0.22f;
            }
        }
        signalBarsHistory.setValues(barValues);

        tvActiveCount.setText(String.valueOf(activeCount));
        if (pendingCount == 0) {
            tvSyncSummary.setText("All Synced");
            tvSyncSummary.setTextColor(ContextCompat.getColor(this, R.color.accent_success));
        } else {
            tvSyncSummary.setText(pendingCount + " Pending");
            tvSyncSummary.setTextColor(ContextCompat.getColor(this, R.color.accent_amber));
        }
    }

    private LinearLayout createAlertCard(Emergency emergency) {

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_bordeaux_24);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(12);
        card.setLayoutParams(cardParams);

        String typeLabel = emergency.type != null ? emergency.type : "Emergency";
        TextView title = new TextView(this);
        title.setText(typeLabel);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        String formattedDate = new SimpleDateFormat(
                "dd MMM yyyy • hh:mm a",
                Locale.getDefault()
        ).format(new Date(emergency.timestamp));

        TextView date = new TextView(this);
        date.setText(formattedDate);
        date.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        date.setTextSize(12);
        date.setPadding(0, dp(2), 0, 0);
        card.addView(date);

        ChipGroup chipGroup = new ChipGroup(this);
        chipGroup.setChipSpacingHorizontal(dp(6));
        chipGroup.setChipSpacingVertical(dp(4));
        LinearLayout.LayoutParams cgParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cgParams.topMargin = dp(10);
        chipGroup.setLayoutParams(cgParams);

        String statusLabel = emergency.status != null
                ? emergency.status.toUpperCase(Locale.ROOT)
                : "UNKNOWN";
        boolean isActive = "ACTIVE".equals(statusLabel);
        chipGroup.addView(createStatusChip(
                statusLabel,
                isActive ? R.color.accent_ruby_tint : R.color.accent_success_tint,
                isActive ? R.color.accent_ruby : R.color.accent_success
        ));

        if ("NEARBY_RECEIVED".equals(emergency.source)) {
            chipGroup.addView(createStatusChip(
                    "NEARBY_RECEIVED",
                    R.color.accent_champagne_tint,
                    R.color.accent_champagne
            ));
        }

        chipGroup.addView(createStatusChip(
                emergency.syncStatus ? "SYNCED" : "PENDING SYNC",
                emergency.syncStatus ? R.color.accent_success_tint : R.color.accent_amber_tint,
                emergency.syncStatus ? R.color.accent_success : R.color.accent_amber
        ));

        card.addView(chipGroup);

        TextView message = new TextView(this);
        message.setText(emergency.message != null ? emergency.message : "");
        message.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        message.setTextSize(14);
        message.setPadding(0, dp(10), 0, dp(6));
        card.addView(message);

        TextView location = new TextView(this);
        if (emergency.latitude != null && emergency.longitude != null) {
            location.setText(String.format(
                    Locale.US,
                    "GPS: %.5f, %.5f",
                    emergency.latitude,
                    emergency.longitude
            ));
            location.setTextColor(ContextCompat.getColor(this, R.color.accent_signal));
        } else {
            location.setText("GPS: Coordinates unavailable");
            location.setTextColor(ContextCompat.getColor(this, R.color.text_hint));
        }
        location.setTextSize(12);
        location.setTypeface(Typeface.MONOSPACE);
        card.addView(location);

        TextView btnInspect = new TextView(this);
        btnInspect.setText("Inspect Telemetry Packet");
        btnInspect.setTextColor(ContextCompat.getColor(this, R.color.accent_champagne));
        btnInspect.setTextSize(12);
        btnInspect.setTypeface(Typeface.DEFAULT_BOLD);
        btnInspect.setGravity(Gravity.CENTER);
        btnInspect.setBackgroundResource(R.drawable.bg_pill_soft_coral);
        btnInspect.setPadding(dp(14), dp(8), dp(14), dp(8));
        btnInspect.setClickable(true);
        btnInspect.setFocusable(true);
        LinearLayout.LayoutParams inspectParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        inspectParams.topMargin = dp(12);
        btnInspect.setLayoutParams(inspectParams);
        btnInspect.setOnClickListener(v -> showTelemetryPacketSheet(emergency));
        card.addView(btnInspect);

        return card;
    }

    private void showTelemetryPacketSheet(Emergency emergency) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (telemetrySheet != null && telemetrySheet.isShowing()) {
            telemetrySheet.dismiss();
        }

        telemetrySheet = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_telemetry_packet, null);
        telemetrySheet.setContentView(sheetView);

        TextView tvSignatureBadge = sheetView.findViewById(R.id.tvSignatureBadge);
        TextView tvHopMeta = sheetView.findViewById(R.id.tvHopMeta);
        TextView tvTelemetryJson = sheetView.findViewById(R.id.tvTelemetryJson);
        MaterialButton btnExportForensicPdf = sheetView.findViewById(R.id.btnExportForensicPdf);
        MaterialButton btnShareAuditLog = sheetView.findViewById(R.id.btnShareAuditLog);
        MaterialButton btnClosePacketSheet = sheetView.findViewById(R.id.btnClosePacketSheet);

        MedicalProfileStore.MedicalProfile ice = new MedicalProfileStore(this).loadProfile();
        String formattedJson;
        String computedSig = PacketCryptoEngine.computeSignature(emergency);
        boolean verified = false;
        try {
            JSONObject packet = PacketCryptoEngine.buildTelemetryPacket(
                    this, emergency, ice.bloodGroup, ice.emergencyContact);
            String sig = packet.optString("sha256Signature", "");
            if (!sig.isEmpty()) {
                computedSig = sig;
            }
            verified = PacketCryptoEngine.verifySignature(emergency, computedSig);
            formattedJson = packet.toString(2);
            tvHopMeta.setText(String.format(
                    Locale.US,
                    "%s • TTL %d • HOP %d",
                    packet.optString("protocol"),
                    packet.optInt("ttl"),
                    packet.optInt("hopCount")
            ));
        } catch (Exception e) {
            formattedJson = "{\"error\":\"Unable to serialize packet\"}";
        }

        if (verified) {
            tvSignatureBadge.setText("SIGNATURE VERIFIED");
            tvSignatureBadge.setBackgroundResource(R.drawable.bg_pill_emerald_bordeaux);
            tvSignatureBadge.setTextColor(ContextCompat.getColor(this, R.color.accent_success));
        } else {
            tvSignatureBadge.setText("SIGNATURE INVALID");
            tvSignatureBadge.setBackgroundResource(R.drawable.bg_pill_amber_bordeaux);
            tvSignatureBadge.setTextColor(ContextCompat.getColor(this, R.color.accent_amber));
        }

        tvTelemetryJson.setText(formattedJson);

        final String finalSignature = computedSig;
        btnExportForensicPdf.setOnClickListener(v -> {
            try {
                IncidentPdfExporter.exportAndShare(this, emergency, ice, finalSignature);
            } catch (Exception e) {
                Toast.makeText(this, "PDF export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        final String auditShareBody = formattedJson;
        btnShareAuditLog.setOnClickListener(v -> {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "ResQMesh Telemetry Audit Log");
            shareIntent.putExtra(Intent.EXTRA_TEXT, auditShareBody);
            startActivity(Intent.createChooser(shareIntent, "Share Audit Log"));
        });

        btnClosePacketSheet.setOnClickListener(v -> telemetrySheet.dismiss());
        telemetrySheet.show();
    }

    private Chip createStatusChip(String label, int bgColorRes, int textColorRes) {
        Chip chip = new Chip(this);
        chip.setText(label);
        chip.setTextColor(ContextCompat.getColor(this, textColorRes));
        chip.setTextSize(10);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setChipBackgroundColor(ColorStateList.valueOf(ContextCompat.getColor(this, bgColorRes)));
        chip.setChipStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this, textColorRes)));
        chip.setChipStrokeWidth(dp(1));
        chip.setChipCornerRadius(dp(16));
        chip.setChipMinHeight(dp(26));
        chip.setEnsureMinTouchTargetSize(false);
        chip.setClickable(false);
        chip.setFocusable(false);
        return chip;
    }

    private int dp(float value) {
        return (int) (value *
                getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        if (telemetrySheet != null && telemetrySheet.isShowing()) {
            telemetrySheet.dismiss();
        }
        super.onDestroy();
    }

    private void openLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
