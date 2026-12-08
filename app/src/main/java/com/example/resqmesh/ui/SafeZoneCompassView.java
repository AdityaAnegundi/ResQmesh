package com.example.resqmesh.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Deep Bordeaux Canvas Safe-Zone compass with champagne-gold degree ticks,
 * ivory N/E/S/W markers, and a luminous #FF7A59 directional arrow.
 */
public class SafeZoneCompassView extends View {

    private final Paint dialPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardinalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerIvoryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrowPath = new Path();

    private float deviceAzimuthDeg = 0f;
    private float targetBearingDeg = 0f;
    private float centerX;
    private float centerY;
    private float radius;

    public SafeZoneCompassView(Context context) {
        super(context);
        init();
    }

    public SafeZoneCompassView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SafeZoneCompassView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        dialPaint.setColor(Color.parseColor("#340D19"));
        dialPaint.setStyle(Paint.Style.FILL);

        rimPaint.setColor(Color.parseColor("#542031"));
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dp(2f));

        innerRingPaint.setColor(Color.parseColor("#4A1C2B"));
        innerRingPaint.setStyle(Paint.Style.STROKE);
        innerRingPaint.setStrokeWidth(dp(1f));

        tickPaint.setColor(Color.parseColor("#E8C5A5"));
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);

        cardinalPaint.setColor(Color.parseColor("#FAF3F0"));
        cardinalPaint.setTextSize(sp(13f));
        cardinalPaint.setTextAlign(Paint.Align.CENTER);
        cardinalPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        arrowGlowPaint.setColor(Color.parseColor("#55FF7A59"));
        arrowGlowPaint.setStyle(Paint.Style.FILL);

        arrowPaint.setColor(Color.parseColor("#FF7A59"));
        arrowPaint.setStyle(Paint.Style.FILL);

        centerIvoryPaint.setColor(Color.parseColor("#FAF3F0"));
        centerIvoryPaint.setStyle(Paint.Style.FILL);
    }

    public void updateOrientation(float deviceAzimuthDeg, float targetBearingDeg) {
        this.deviceAzimuthDeg = deviceAzimuthDeg;
        this.targetBearingDeg = targetBearingDeg;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultSize = (int) dp(232f);
        int size = Math.min(
                resolveSize(defaultSize, widthMeasureSpec),
                resolveSize(defaultSize, heightMeasureSpec)
        );
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        centerX = w / 2f;
        centerY = h / 2f;
        radius = Math.max(1f, Math.min(centerX, centerY) - dp(8f));

        arrowPath.reset();
        float tipY = centerY - radius * 0.56f;
        float tailY = centerY + radius * 0.30f;
        float wingW = dp(13f);
        arrowPath.moveTo(centerX, tipY);
        arrowPath.lineTo(centerX + wingW, centerY + dp(14f));
        arrowPath.lineTo(centerX, tailY - dp(12f));
        arrowPath.lineTo(centerX - wingW, centerY + dp(14f));
        arrowPath.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (radius <= 0f) {
            return;
        }

        // Fixed outer Bordeaux dial
        canvas.drawCircle(centerX, centerY, radius, dialPaint);
        canvas.drawCircle(centerX, centerY, radius, rimPaint);
        canvas.drawCircle(centerX, centerY, radius * 0.64f, innerRingPaint);

        // Rotate dial ticks & N/E/S/W opposite to device azimuth
        canvas.save();
        canvas.rotate(-deviceAzimuthDeg, centerX, centerY);

        for (int deg = 0; deg < 360; deg += 15) {
            boolean major = (deg % 90 == 0);
            boolean medium = (deg % 45 == 0);
            float outerR = radius - dp(6f);
            float innerR = outerR - dp(major ? 12f : (medium ? 8f : 5f));
            tickPaint.setStrokeWidth(dp(major ? 2f : 1.2f));
            tickPaint.setAlpha(major ? 255 : (medium ? 190 : 110));

            double rad = Math.toRadians(deg - 90.0);
            float sx = centerX + (float) (Math.cos(rad) * innerR);
            float sy = centerY + (float) (Math.sin(rad) * innerR);
            float ex = centerX + (float) (Math.cos(rad) * outerR);
            float ey = centerY + (float) (Math.sin(rad) * outerR);
            canvas.drawLine(sx, sy, ex, ey, tickPaint);
        }

        float labelR = radius - dp(28f);
        drawCardinal(canvas, "N", 0, labelR, true);
        drawCardinal(canvas, "E", 90, labelR, false);
        drawCardinal(canvas, "S", 180, labelR, false);
        drawCardinal(canvas, "W", 270, labelR, false);
        canvas.restore();

        // Rotate luminous #FF7A59 directional arrow toward Safe Zone bearing relative to heading
        float relativeBearing = (targetBearingDeg - deviceAzimuthDeg + 360f) % 360f;
        canvas.save();
        canvas.rotate(relativeBearing, centerX, centerY);
        canvas.drawCircle(centerX, centerY - radius * 0.42f, dp(14f), arrowGlowPaint);
        canvas.drawPath(arrowPath, arrowPaint);
        canvas.restore();

        // Center pivot
        canvas.drawCircle(centerX, centerY, dp(7f), arrowPaint);
        canvas.drawCircle(centerX, centerY, dp(3.5f), centerIvoryPaint);
    }

    private void drawCardinal(Canvas canvas, String label, int deg, float r, boolean north) {
        double rad = Math.toRadians(deg - 90.0);
        float x = centerX + (float) (Math.cos(rad) * r);
        float y = centerY + (float) (Math.sin(rad) * r) + dp(4.5f);
        cardinalPaint.setColor(north ? Color.parseColor("#FF7A59") : Color.parseColor("#FAF3F0"));
        canvas.drawText(label, x, y, cardinalPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
