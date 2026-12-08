package com.example.resqmesh.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

public class SlideToArmView extends View {

    private Paint bgPaint;
    private Paint sliderPaint;
    private Paint textPaint;

    private RectF bgRect = new RectF();
    private RectF sliderRect = new RectF();

    private float sliderX = 0f;
    private float thumbWidth = 0f;
    private boolean isDragging = false;
    private String text = "SLIDE TO ARM";

    public void setText(String text) {
        this.text = text;
        invalidate();
    }

    public interface OnArmListener {
        void onArmed();
    }

    private OnArmListener onArmListener;

    public void setOnArmListener(OnArmListener listener) {
        this.onArmListener = listener;
    }

    public SlideToArmView(Context context) {
        super(context);
        init();
    }

    public SlideToArmView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SlideToArmView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(Color.parseColor("#131B26"));
        bgPaint.setStyle(Paint.Style.FILL);

        sliderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        sliderPaint.setColor(Color.parseColor("#FF1E3C"));
        sliderPaint.setStyle(Paint.Style.FILL);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.parseColor("#F8FAFC"));
        textPaint.setTextSize(48f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        bgRect.set(0, 0, w, h);
        thumbWidth = h; // Make the thumb a square (or circle) matching height
        updateSliderRect();
    }

    private void updateSliderRect() {
        sliderRect.set(sliderX, 0, sliderX + thumbWidth, getHeight());
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                if (sliderRect.contains(x, event.getY())) {
                    isDragging = true;
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (isDragging) {
                    sliderX = x - thumbWidth / 2f;
                    if (sliderX < 0) sliderX = 0;
                    if (sliderX > getWidth() - thumbWidth) sliderX = getWidth() - thumbWidth;
                    updateSliderRect();
                    invalidate();
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (isDragging) {
                    isDragging = false;
                    if (sliderX >= getWidth() - thumbWidth - 10f) {
                        sliderX = getWidth() - thumbWidth;
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        if (onArmListener != null) {
                            onArmListener.onArmed();
                        }
                    } else {
                        sliderX = 0; // reset
                    }
                    updateSliderRect();
                    invalidate();
                    return true;
                }
                break;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float cornerRadius = getHeight() / 2f;
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, bgPaint);

        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f - (textPaint.descent() + textPaint.ascent()) / 2f;
        canvas.drawText(text, cx, cy, textPaint);

        canvas.drawRoundRect(sliderRect, cornerRadius, cornerRadius, sliderPaint);
    }
}
