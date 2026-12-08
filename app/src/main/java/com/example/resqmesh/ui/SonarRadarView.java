package com.example.resqmesh.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

public class SonarRadarView extends View {

    private Paint gridPaint;
    private Paint sweepPaint;
    private Paint blipPaint;

    private float sweepAngle = 0f;
    private List<Blip> blips = new ArrayList<>();

    public static class Blip {
        public float angle;
        public float distance;
        public long timestamp;

        public Blip(float angle, float distance) {
            this.angle = angle;
            this.distance = distance;
            this.timestamp = System.currentTimeMillis();
        }
    }

    public SonarRadarView(Context context) {
        super(context);
        init();
    }

    public SonarRadarView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SonarRadarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gridPaint.setColor(Color.parseColor("#1E293B"));
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(2f);

        sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        sweepPaint.setStyle(Paint.Style.FILL);

        blipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        blipPaint.setColor(Color.parseColor("#00F0FF"));
        blipPaint.setStyle(Paint.Style.FILL);
    }

    public void addBlip() {
        blips.add(new Blip((float) (Math.random() * 360f), (float) (Math.random() * 0.8f + 0.1f)));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float cx = w / 2f;
        float cy = h / 2f;
        float radius = Math.min(cx, cy);

        Shader sweepShader = new SweepGradient(cx, cy,
                new int[]{Color.TRANSPARENT, Color.parseColor("#8800F0FF"), Color.TRANSPARENT},
                new float[]{0f, 0.95f, 1f});
        sweepPaint.setShader(sweepShader);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy) - 10f;

        // Draw circles
        canvas.drawCircle(cx, cy, radius, gridPaint);
        canvas.drawCircle(cx, cy, radius * 0.66f, gridPaint);
        canvas.drawCircle(cx, cy, radius * 0.33f, gridPaint);

        // Draw crosshairs
        canvas.drawLine(cx, cy - radius, cx, cy + radius, gridPaint);
        canvas.drawLine(cx - radius, cy, cx + radius, cy, gridPaint);

        // Draw sweeping radar
        canvas.save();
        canvas.rotate(sweepAngle, cx, cy);
        canvas.drawCircle(cx, cy, radius, sweepPaint);
        canvas.restore();

        // Draw blips
        long now = System.currentTimeMillis();
        for (int i = blips.size() - 1; i >= 0; i--) {
            Blip blip = blips.get(i);
            long age = now - blip.timestamp;
            if (age > 4000) {
                blips.remove(i);
                continue;
            }
            float alpha = 1f - (age / 4000f);
            blipPaint.setAlpha((int) (255 * alpha));

            float bx = cx + (float) Math.cos(Math.toRadians(blip.angle)) * radius * blip.distance;
            float by = cy + (float) Math.sin(Math.toRadians(blip.angle)) * radius * blip.distance;

            canvas.drawCircle(bx, by, 12f, blipPaint);
        }

        sweepAngle += 3f;
        if (sweepAngle >= 360f) sweepAngle -= 360f;

        postInvalidateOnAnimation();
    }
}
