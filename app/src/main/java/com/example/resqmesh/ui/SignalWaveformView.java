package com.example.resqmesh.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Smooth animated luminous #FF7A59 ECG/mesh pulse waveform line across Deep Bordeaux
 * with subtle #22FAF3F0 vertical grid lines and glowing ivory-coral end dot.
 */
public class SignalWaveformView extends View {

    private static final long CYCLE_DURATION_MS = 2200L;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotCoralPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotIvoryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();

    private ValueAnimator phaseAnimator;
    private float phase = 0f;
    private boolean compactMode = false;
    private boolean isActive = true;
    private boolean emergencyColor = false;

    public SignalWaveformView(Context context) {
        super(context);
        init();
    }

    public SignalWaveformView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SignalWaveformView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        gridPaint.setColor(Color.parseColor("#22FAF3F0"));
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(dp(1f));

        baselinePaint.setColor(Color.parseColor("#18FAF3F0"));
        baselinePaint.setStyle(Paint.Style.STROKE);
        baselinePaint.setStrokeWidth(dp(1f));

        waveGlowPaint.setStyle(Paint.Style.STROKE);
        waveGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        waveGlowPaint.setStrokeJoin(Paint.Join.ROUND);

        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);

        dotGlowPaint.setStyle(Paint.Style.FILL);
        dotCoralPaint.setStyle(Paint.Style.FILL);

        dotIvoryPaint.setColor(Color.parseColor("#FAF3F0"));
        dotIvoryPaint.setStyle(Paint.Style.FILL);

        applyColors();
    }

    private void applyColors() {
        int mainColor = emergencyColor
                ? Color.parseColor("#FF3B4E")
                : Color.parseColor("#FF7A59");
        int glowColor = emergencyColor
                ? Color.parseColor("#55FF3B4E")
                : Color.parseColor("#55FF7A59");
        float stroke = compactMode ? dp(1.9f) : dp(2.3f);

        wavePaint.setColor(mainColor);
        wavePaint.setStrokeWidth(stroke);

        waveGlowPaint.setColor(glowColor);
        waveGlowPaint.setStrokeWidth(stroke * 2.8f);

        dotGlowPaint.setColor(mainColor);
        dotCoralPaint.setColor(mainColor);
    }

    public void setCompactMode(boolean compactMode) {
        this.compactMode = compactMode;
        applyColors();
        requestLayout();
        invalidate();
    }

    public void setActive(boolean active) {
        this.isActive = active;
        invalidate();
    }

    public void setEmergencyColor(boolean emergency) {
        this.emergencyColor = emergency;
        applyColors();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultWidth = (int) dp(compactMode ? 140f : 280f);
        int defaultHeight = (int) dp(compactMode ? 52f : 96f);
        setMeasuredDimension(
                resolveSize(defaultWidth, widthMeasureSpec),
                resolveSize(defaultHeight, heightMeasureSpec)
        );
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) {
            startAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) {
            startAnimation();
        } else {
            stopAnimation();
        }
    }

    private void startAnimation() {
        if (phaseAnimator != null && phaseAnimator.isRunning()) {
            return;
        }
        phaseAnimator = ValueAnimator.ofFloat(0f, 1f);
        phaseAnimator.setDuration(CYCLE_DURATION_MS);
        phaseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        phaseAnimator.setRepeatMode(ValueAnimator.RESTART);
        phaseAnimator.setInterpolator(new LinearInterpolator());
        phaseAnimator.addUpdateListener(animation -> {
            phase = (float) animation.getAnimatedValue();
            invalidate();
        });
        phaseAnimator.start();
    }

    private void stopAnimation() {
        if (phaseAnimator != null) {
            phaseAnimator.cancel();
            phaseAnimator = null;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float padX = dp(4f);
        float drawW = w - padX * 2f;
        float midY = h * 0.54f;
        float maxAmp = (h * 0.36f) * (isActive ? 1f : 0.35f);

        int gridColumns = compactMode ? 4 : 8;
        float stepX = drawW / gridColumns;
        for (int i = 1; i < gridColumns; i++) {
            float gx = padX + stepX * i;
            canvas.drawLine(gx, dp(6f), gx, h - dp(6f), gridPaint);
        }
        canvas.drawLine(padX, midY, w - padX, midY, baselinePaint);

        int samples = compactMode ? 64 : 110;
        float tipFraction = 0.88f;
        float endX = padX + drawW * tipFraction;
        float endY = midY;

        wavePath.reset();
        for (int i = 0; i <= samples; i++) {
            float t = i / (float) samples;
            float x = padX + drawW * tipFraction * t;
            float samplePhase = ((t * (compactMode ? 1.6f : 2.4f)) - phase + 4f) % 1f;
            float pulse = evaluatePulse(samplePhase);
            float y = midY - pulse * maxAmp;
            if (i == 0) {
                wavePath.moveTo(x, y);
            } else {
                wavePath.lineTo(x, y);
            }
            if (i == samples) {
                endX = x;
                endY = y;
            }
        }

        canvas.drawPath(wavePath, waveGlowPaint);
        canvas.drawPath(wavePath, wavePaint);

        // Glowing ivory-coral end dot
        dotGlowPaint.setAlpha(85);
        canvas.drawCircle(endX, endY, dp(compactMode ? 6.5f : 8f), dotGlowPaint);
        dotCoralPaint.setAlpha(235);
        canvas.drawCircle(endX, endY, dp(compactMode ? 3.5f : 4.4f), dotCoralPaint);
        canvas.drawCircle(endX, endY, dp(compactMode ? 1.8f : 2.3f), dotIvoryPaint);
    }

    private float evaluatePulse(float u) {
        if (u > 0.14f && u < 0.24f) {
            float s = (u - 0.14f) / 0.10f;
            return (float) Math.sin(s * Math.PI) * 0.22f;
        }
        if (u >= 0.30f && u < 0.35f) {
            float s = (u - 0.30f) / 0.05f;
            return -s * 0.28f;
        }
        if (u >= 0.35f && u < 0.42f) {
            float s = (u - 0.35f) / 0.07f;
            return -0.28f + s * 1.28f;
        }
        if (u >= 0.42f && u < 0.49f) {
            float s = (u - 0.42f) / 0.07f;
            return 1.0f - s * 1.38f;
        }
        if (u >= 0.49f && u < 0.54f) {
            float s = (u - 0.49f) / 0.05f;
            return -0.38f + s * 0.38f;
        }
        if (u >= 0.62f && u < 0.78f) {
            float s = (u - 0.62f) / 0.16f;
            return (float) Math.sin(s * Math.PI) * 0.26f;
        }
        return 0f;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
