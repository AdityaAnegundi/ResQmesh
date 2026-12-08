package com.example.resqmesh.security;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import com.example.resqmesh.data.Emergency;
import com.example.resqmesh.data.MedicalProfileStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Generates formal A4 forensic emergency PDF reports using Android's built-in PdfDocument API
 * and shares them securely via FileProvider.
 */
public final class IncidentPdfExporter {

    private static final int PAGE_WIDTH = 595;
    private static final int PAGE_HEIGHT = 842;

    private IncidentPdfExporter() {
    }

    public static void exportAndShare(
            @NonNull Context context,
            @NonNull Emergency emergency,
            @NonNull MedicalProfileStore.MedicalProfile medicalProfile,
            @NonNull String sha256Hash) throws IOException {

        File reportFile = generatePdfFile(context, emergency, medicalProfile, sha256Hash);
        String authority = context.getPackageName() + ".fileprovider";
        Uri contentUri = FileProvider.getUriForFile(context, authority, reportFile);

        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("application/pdf");
        shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, "ResQMesh Forensic Report — " + emergency.type);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        Intent chooser = Intent.createChooser(shareIntent, "Export Forensic PDF");
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(chooser);
    }

    @NonNull
    public static File generatePdfFile(
            @NonNull Context context,
            @NonNull Emergency emergency,
            @NonNull MedicalProfileStore.MedicalProfile medicalProfile,
            @NonNull String sha256Hash) throws IOException {

        File reportsDir = new File(context.getCacheDir(), "reports");
        if (!reportsDir.exists() && !reportsDir.mkdirs()) {
            throw new IOException("Unable to create cache/reports directory");
        }

        String shortId = PacketCryptoEngine.shortSignature(sha256Hash);
        File pdfFile = new File(reportsDir, "resqmesh_forensic_" + shortId + ".pdf");

        PdfDocument document = new PdfDocument();
        PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create();
        PdfDocument.Page page = document.startPage(pageInfo);
        Canvas canvas = page.getCanvas();

        renderReportPage(canvas, emergency, medicalProfile, sha256Hash);

        document.finishPage(page);
        try (FileOutputStream fos = new FileOutputStream(pdfFile)) {
            document.writeTo(fos);
        } finally {
            document.close();
        }
        return pdfFile;
    }

    private static void renderReportPage(
            Canvas canvas,
            Emergency emergency,
            MedicalProfileStore.MedicalProfile medicalProfile,
            String sha256Hash) {

        Paint headerBg = new Paint();
        headerBg.setColor(Color.parseColor("#20060E"));

        Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.parseColor("#FAF3F0"));
        titlePaint.setTextSize(17f);
        titlePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        Paint subHeaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        subHeaderPaint.setColor(Color.parseColor("#E8C5A5"));
        subHeaderPaint.setTextSize(10f);
        subHeaderPaint.setTypeface(Typeface.MONOSPACE);

        Paint sectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        sectionPaint.setColor(Color.parseColor("#340D19"));
        sectionPaint.setTextSize(12f);
        sectionPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        labelPaint.setColor(Color.parseColor("#4B5563"));
        labelPaint.setTextSize(10.5f);
        labelPaint.setTypeface(Typeface.MONOSPACE);

        Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        valuePaint.setColor(Color.parseColor("#111827"));
        valuePaint.setTextSize(11f);
        valuePaint.setTypeface(Typeface.SANS_SERIF);

        Paint dividerPaint = new Paint();
        dividerPaint.setColor(Color.parseColor("#D1D5DB"));
        dividerPaint.setStrokeWidth(1f);

        // Header banner
        canvas.drawRect(0, 0, PAGE_WIDTH, 96, headerBg);
        canvas.drawText("RESQMESH FORENSIC EMERGENCY REPORT", 40, 44, titlePaint);
        String generatedAt = new SimpleDateFormat("dd MMM yyyy • HH:mm:ss z", Locale.US).format(new Date());
        canvas.drawText("PROTOCOL: " + PacketCryptoEngine.PROTOCOL_VERSION + "   |   GENERATED: " + generatedAt, 40, 68, subHeaderPaint);

        int y = 132;

        // Section 1: Incident Details
        canvas.drawText("1. INCIDENT TELEMETRY & GEOLOCATION", 40, y, sectionPaint);
        y += 10;
        canvas.drawLine(40, y, PAGE_WIDTH - 40, y, dividerPaint);
        y += 22;

        String timestampStr = new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.US)
                .format(new Date(emergency.timestamp));
        String gpsCoords = (emergency.latitude != null && emergency.longitude != null)
                ? String.format(Locale.US, "%.6f, %.6f", emergency.latitude, emergency.longitude)
                : "Unavailable";
        String mapsUrl = (emergency.latitude != null && emergency.longitude != null)
                ? String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", emergency.latitude, emergency.longitude)
                : "N/A";

        y = drawField(canvas, labelPaint, valuePaint, 40, y, "INCIDENT ID", emergency.id);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "CATEGORY", emergency.type);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "STATUS", emergency.status + " (" + (emergency.syncStatus ? "SYNCED" : "PENDING") + ")");
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "SOURCE", emergency.source);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "TIMESTAMP", timestampStr);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "GPS COORDS", gpsCoords);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "MAPS URL", mapsUrl);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "MESSAGE", emergency.message);

        y += 14;

        // Section 2: ICE Medical Profile
        canvas.drawText("2. ATTACHED ICE MEDICAL PROFILE", 40, y, sectionPaint);
        y += 10;
        canvas.drawLine(40, y, PAGE_WIDTH - 40, y, dividerPaint);
        y += 22;

        y = drawField(canvas, labelPaint, valuePaint, 40, y, "FULL NAME",
                medicalProfile.fullName.isEmpty() ? "Not configured" : medicalProfile.fullName);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "BLOOD GROUP",
                medicalProfile.bloodGroup.isEmpty() ? "Not configured" : medicalProfile.bloodGroup);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "ALLERGIES",
                medicalProfile.allergies.isEmpty() ? "None specified" : medicalProfile.allergies);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "ICE CONTACT",
                medicalProfile.emergencyContact.isEmpty() ? "Not configured" : medicalProfile.emergencyContact);

        y += 14;

        // Section 3: Cryptographic Integrity
        canvas.drawText("3. CRYPTOGRAPHIC INTEGRITY VERIFICATION", 40, y, sectionPaint);
        y += 10;
        canvas.drawLine(40, y, PAGE_WIDTH - 40, y, dividerPaint);
        y += 22;

        boolean verified = PacketCryptoEngine.verifySignature(emergency, sha256Hash);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "PROTOCOL", PacketCryptoEngine.PROTOCOL_VERSION);
        y = drawField(canvas, labelPaint, valuePaint, 40, y, "VERIFICATION", verified ? "SIGNATURE VERIFIED" : "SIGNATURE MISMATCH");

        canvas.drawText("SHA-256 DIGEST:", 40, y, labelPaint);
        y += 16;
        Paint hashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        hashPaint.setColor(Color.parseColor("#111827"));
        hashPaint.setTextSize(9.5f);
        hashPaint.setTypeface(Typeface.MONOSPACE);
        canvas.drawText(sha256Hash, 40, y, hashPaint);
    }

    private static int drawField(
            Canvas canvas,
            Paint labelPaint,
            Paint valuePaint,
            int x,
            int y,
            String label,
            String value) {
        canvas.drawText(label + ":", x, y, labelPaint);
        String safeVal = value != null ? value : "";
        if (safeVal.length() > 62) {
            safeVal = safeVal.substring(0, 61) + "...";
        }
        canvas.drawText(safeVal, x + 115, y, valuePaint);
        return y + 20;
    }
}
