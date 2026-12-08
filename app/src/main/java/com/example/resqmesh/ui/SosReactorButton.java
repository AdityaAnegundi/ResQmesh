package com.example.resqmesh.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;

public class SosReactorButton extends View {

    private Paint backgroundPaint;
    private Paint progressPaint;
    private Paint textPaint;

    private float progress = 0f;
    private boolean isPressed = false;

    private Handler handler = new Handler(Looper.getMainLooper());
    private RectF bounds = new RectF();

    private Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            if (isPressed) {
                progress += 0.05f; // approx 2 seconds to reach 1.0 (at 100ms interval)
                if (progress >= 1f) {
                    progress = 1f;
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    if (onTriggerListener != null) {
                        onTriggerListener.onTrigger();
                    }
                    isPressed = false;
                } else {
                    handler.postDelayed(this, 100);
                }
                invalidate();
            }
        }
    };

    private Runnable resetRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPressed && progress > 0f) {
                progress -= 0.1f;
                if (progress <= 0f) {
                    progress = 0f;
                } else {
                    handler.postDelayed(this, 16);
                }
                invalidate();
            }
        }
    };

    public interface OnTriggerListener {
        void onTrigger();
    }

    private OnTriggerListener onTriggerListener;

    public void setOnTriggerListener(OnTriggerListener listener) {
        this.onTriggerListener = listener;
    }

    public SosReactorButton(Context context) {
        super(context);
        init();
    }

    public SosReactorButton(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SosReactorButton(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        backgroundPaint.setColor(Color.parseColor("#FF1E3C"));
        backgroundPaint.setStyle(Paint.Style.FILL);

        progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        progressPaint.setColor(Color.parseColor("#00F0FF"));
        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeWidth(12f);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.parseColor("#F8FAFC"));
        textPaint.setTextSize(64f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float padding = 20f;
        bounds.set(padding, padding, w - padding, h - padding);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                isPressed = true;
                handler.removeCallbacks(resetRunnable);
                handler.post(progressRunnable);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isPressed = false;
                handler.removeCallbacks(progressRunnable);
                handler.post(resetRunnable);
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy) - 20f;

        // Draw background circle
        backgroundPaint.setAlpha(isPressed ? 200 : 255);
        canvas.drawCircle(cx, cy, radius, backgroundPaint);

        // Draw progress ring
        if (progress > 0) {
            float sweepAngle = 360f * progress;
            canvas.drawArc(bounds, -90f, sweepAngle, false, progressPaint);
        }

        // Draw text
        float textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f;
        canvas.drawText("SOS", cx, textY, textPaint);
    }
}
