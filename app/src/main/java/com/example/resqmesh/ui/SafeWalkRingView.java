package com.example.resqmesh.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Large animated circular Deep Bordeaux countdown ring displaying MM:SS in crisp ivory typography.
 */
public class SafeWalkRingView extends View {

    private final Paint surfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF arcRect = new RectF();

    private float progress = 1f;
    private String timeText = "05:00";
    private String statusText = "READY";
    private boolean urgent = false;

    public SafeWalkRingView(Context context) {
        super(context);
        init();
    }

    public SafeWalkRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SafeWalkRingView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        surfacePaint.setColor(Color.parseColor("#340D19"));
        surfacePaint.setStyle(Paint.Style.FILL);

        trackPaint.setColor(Color.parseColor("#542031"));
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(dp(10f));

        progressGlowPaint.setColor(Color.parseColor("#44FF7A59"));
        progressGlowPaint.setStyle(Paint.Style.STROKE);
        progressGlowPaint.setStrokeWidth(dp(18f));
        progressGlowPaint.setStrokeCap(Paint.Cap.ROUND);

        progressPaint.setColor(Color.parseColor("#FF7A59"));
        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeWidth(dp(10f));
        progressPaint.setStrokeCap(Paint.Cap.ROUND);

        timePaint.setColor(Color.parseColor("#FAF3F0"));
        timePaint.setTextSize(sp(42f));
        timePaint.setTextAlign(Paint.Align.CENTER);
        timePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));

        labelPaint.setColor(Color.parseColor("#E8C5A5"));
        labelPaint.setTextSize(sp(11f));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(Typeface.MONOSPACE);
    }

    public void setState(float progress, @NonNull String timeText, @NonNull String statusText, boolean urgent) {
        this.progress = Math.max(0f, Math.min(1f, progress));
        this.timeText = timeText;
        this.statusText = statusText;
        this.urgent = urgent;

        int ringColor = Color.parseColor(urgent ? "#FF3B4E" : "#FF7A59");
        int glowColor = Color.parseColor(urgent ? "#55FF3B4E" : "#44FF7A59");
        progressPaint.setColor(ringColor);
        progressGlowPaint.setColor(glowColor);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultSize = (int) dp(228f);
        int size = Math.min(
                resolveSize(defaultSize, widthMeasureSpec),
                resolveSize(defaultSize, heightMeasureSpec)
        );
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float pad = dp(16f);
        float size = Math.min(w, h) - pad * 2f;
        float left = (w - size) / 2f;
        float top = (h - size) / 2f;
        arcRect.set(left, top, left + size, top + size);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (arcRect.width() <= 0f) {
            return;
        }

        float cx = arcRect.centerX();
        float cy = arcRect.centerY();
        float innerR = arcRect.width() / 2f - dp(6f);

        canvas.drawCircle(cx, cy, innerR, surfacePaint);
        canvas.drawOval(arcRect, trackPaint);

        if (progress > 0f) {
            float sweep = 360f * progress;
            canvas.drawArc(arcRect, -90f, sweep, false, progressGlowPaint);
            canvas.drawArc(arcRect, -90f, sweep, false, progressPaint);
        }

        canvas.drawText(timeText, cx, cy + dp(8f), timePaint);
        canvas.drawText(statusText, cx, cy + dp(32f), labelPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
