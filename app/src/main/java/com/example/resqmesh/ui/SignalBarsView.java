package com.example.resqmesh.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Clean rounded vertical #FF7A59 bar visualizer inside Smoked Bordeaux cards,
 * with the peak bar highlighted in #FAF3F0 warm ivory.
 */
public class SignalBarsView extends View {

    private static final float[] DEFAULT_BARS = new float[]{
            0.25f, 0.45f, 0.35f, 0.70f, 0.55f, 0.85f, 0.40f, 0.65f, 0.90f, 0.50f, 0.75f, 0.30f
    };

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint peakBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float[] targetValues = DEFAULT_BARS.clone();
    private float revealProgress = 1f;
    private ValueAnimator revealAnimator;

    public SignalBarsView(Context context) {
        super(context);
        init();
    }

    public SignalBarsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SignalBarsView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        trackPaint.setColor(Color.parseColor("#1D060D"));
        trackPaint.setStyle(Paint.Style.FILL);

        barPaint.setColor(Color.parseColor("#FF7A59"));
        barPaint.setStyle(Paint.Style.FILL);

        dimBarPaint.setColor(Color.parseColor("#66FF7A59"));
        dimBarPaint.setStyle(Paint.Style.FILL);

        peakBarPaint.setColor(Color.parseColor("#FAF3F0"));
        peakBarPaint.setStyle(Paint.Style.FILL);
    }

    public void setValues(@Nullable float[] values) {
        if (values == null || values.length == 0) {
            targetValues = DEFAULT_BARS.clone();
        } else {
            targetValues = new float[values.length];
            for (int i = 0; i < values.length; i++) {
                targetValues[i] = Math.max(0.08f, Math.min(1f, values[i]));
            }
        }
        startRevealAnimation();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultWidth = (int) dp(260f);
        int defaultHeight = (int) dp(76f);
        setMeasuredDimension(
                resolveSize(defaultWidth, widthMeasureSpec),
                resolveSize(defaultHeight, heightMeasureSpec)
        );
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startRevealAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (revealAnimator != null) {
            revealAnimator.cancel();
            revealAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    private void startRevealAnimation() {
        if (revealAnimator != null) {
            revealAnimator.cancel();
        }
        revealAnimator = ValueAnimator.ofFloat(0f, 1f);
        revealAnimator.setDuration(480L);
        revealAnimator.setInterpolator(new DecelerateInterpolator());
        revealAnimator.addUpdateListener(animation -> {
            revealProgress = (float) animation.getAnimatedValue();
            invalidate();
        });
        revealAnimator.start();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        int count = targetValues.length;
        if (w <= 0 || h <= 0 || count == 0) {
            return;
        }

        int peakIndex = 0;
        for (int i = 1; i < count; i++) {
            if (targetValues[i] > targetValues[peakIndex]) {
                peakIndex = i;
            }
        }

        float padH = dp(4f);
        float padV = dp(4f);
        float usableW = w - padH * 2f;
        float usableH = h - padV * 2f;

        float slotW = usableW / count;
        float barW = Math.min(dp(10f), slotW * 0.52f);
        float corner = barW / 2f;

        for (int i = 0; i < count; i++) {
            float cx = padH + slotW * (i + 0.5f);
            float left = cx - barW / 2f;
            float right = cx + barW / 2f;

            rect.set(left, padV, right, h - padV);
            canvas.drawRoundRect(rect, corner, corner, trackPaint);

            float val = targetValues[i] * revealProgress;
            float barH = Math.max(barW, usableH * val);
            float top = (h - padV) - barH;
            rect.set(left, top, right, h - padV);

            Paint paint;
            if (i == peakIndex) {
                paint = peakBarPaint;
            } else if (targetValues[i] >= 0.45f) {
                paint = barPaint;
            } else {
                paint = dimBarPaint;
            }
            canvas.drawRoundRect(rect, corner, corner, paint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
