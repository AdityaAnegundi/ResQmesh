package com.example.resqmesh.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Circular #FAF3F0 warm ivory single-tap trigger button ringed in #FF3B4E ruby-crimson
 * for Deep Bordeaux SOS dispatch.
 */
public class SosCircleTriggerView extends View {

    private static final long RING_SPIN_DURATION_MS = 1400L;

    private final Paint outerRingTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ivoryCirclePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stopSquarePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF ringRect = new RectF();
    private final RectF stopRect = new RectF();

    private float centerX;
    private float centerY;
    private float outerRadius;
    private float circleRadius;

    private boolean isActive = false;
    private boolean isPressed = false;
    private float sweepOffset = 0f;
    private ValueAnimator spinAnimator;

    public SosCircleTriggerView(Context context) {
        super(context);
        init();
    }

    public SosCircleTriggerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SosCircleTriggerView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setClickable(true);
        setFocusable(true);

        outerRingTrackPaint.setColor(Color.parseColor("#542031"));
        outerRingTrackPaint.setStyle(Paint.Style.STROKE);
        outerRingTrackPaint.setStrokeWidth(dp(4f));

        activeRingPaint.setColor(Color.parseColor("#FF3B4E"));
        activeRingPaint.setStyle(Paint.Style.STROKE);
        activeRingPaint.setStrokeWidth(dp(4.5f));
        activeRingPaint.setStrokeCap(Paint.Cap.ROUND);

        glowPaint.setColor(Color.parseColor("#33FF3B4E"));
        glowPaint.setStyle(Paint.Style.FILL);

        ivoryCirclePaint.setColor(Color.parseColor("#FAF3F0"));
        ivoryCirclePaint.setStyle(Paint.Style.FILL);

        innerDotPaint.setColor(Color.parseColor("#FF3B4E"));
        innerDotPaint.setStyle(Paint.Style.FILL);

        stopSquarePaint.setColor(Color.parseColor("#20060E"));
        stopSquarePaint.setStyle(Paint.Style.FILL);
    }

    public void setActive(boolean active) {
        if (this.isActive == active) {
            return;
        }
        this.isActive = active;
        if (active && isAttachedToWindow()) {
            startSpinAnimation();
        } else {
            stopSpinAnimation();
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultSize = (int) dp(92f);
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
        outerRadius = Math.max(1f, Math.min(centerX, centerY) - dp(5f));
        circleRadius = outerRadius - dp(8f);
        ringRect.set(
                centerX - outerRadius,
                centerY - outerRadius,
                centerX + outerRadius,
                centerY + outerRadius
        );
        float stopHalf = dp(9f);
        stopRect.set(
                centerX - stopHalf,
                centerY - stopHalf,
                centerX + stopHalf,
                centerY + stopHalf
        );
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (isActive) {
            startSpinAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSpinAnimation();
        super.onDetachedFromWindow();
    }

    private void startSpinAnimation() {
        if (spinAnimator != null && spinAnimator.isRunning()) {
            return;
        }
        spinAnimator = ValueAnimator.ofFloat(0f, 360f);
        spinAnimator.setDuration(RING_SPIN_DURATION_MS);
        spinAnimator.setRepeatCount(ValueAnimator.INFINITE);
        spinAnimator.setRepeatMode(ValueAnimator.RESTART);
        spinAnimator.setInterpolator(new LinearInterpolator());
        spinAnimator.addUpdateListener(animation -> {
            sweepOffset = (float) animation.getAnimatedValue();
            invalidate();
        });
        spinAnimator.start();
    }

    private void stopSpinAnimation() {
        if (spinAnimator != null) {
            spinAnimator.cancel();
            spinAnimator = null;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        float dist = (float) Math.hypot(event.getX() - centerX, event.getY() - centerY);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (dist <= outerRadius + dp(6f)) {
                    isPressed = true;
                    invalidate();
                    return true;
                }
                return false;

            case MotionEvent.ACTION_UP:
                if (isPressed) {
                    isPressed = false;
                    invalidate();
                    if (dist <= outerRadius + dp(10f)) {
                        performClick();
                    }
                    return true;
                }
                break;

            case MotionEvent.ACTION_CANCEL:
                if (isPressed) {
                    isPressed = false;
                    invalidate();
                    return true;
                }
                break;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        return true;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (outerRadius <= 0f) {
            return;
        }

        canvas.drawCircle(centerX, centerY, outerRadius + dp(3f), glowPaint);
        canvas.drawOval(ringRect, outerRingTrackPaint);
        if (isActive) {
            canvas.drawArc(ringRect, -90f + sweepOffset, 240f, false, activeRingPaint);
        } else {
            canvas.drawArc(ringRect, -90f, 360f, false, activeRingPaint);
        }

        float scale = isPressed ? 0.93f : 1f;
        canvas.save();
        canvas.scale(scale, scale, centerX, centerY);

        canvas.drawCircle(centerX, centerY, circleRadius, ivoryCirclePaint);

        if (isActive) {
            canvas.drawRoundRect(stopRect, dp(4f), dp(4f), stopSquarePaint);
        } else {
            canvas.drawCircle(centerX, centerY, dp(11f), innerDotPaint);
        }

        canvas.restore();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
