package com.example.resqmesh.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class MeshBackgroundView extends View {
    private final Paint nodePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Node> nodes = new ArrayList<>();
    private final Random random = new Random();
    private boolean isGhostMode = false;

    private static class Node {
        float x, y;
        float dx, dy;
    }

    public MeshBackgroundView(Context context) {
        super(context);
        init();
    }

    public MeshBackgroundView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MeshBackgroundView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        nodePaint.setColor(Color.parseColor("#00F0FF"));
        nodePaint.setStyle(Paint.Style.FILL);

        linePaint.setColor(Color.parseColor("#1E293B"));
        linePaint.setStrokeWidth(2f);
        linePaint.setStyle(Paint.Style.STROKE);
    }

    public void setGhostMode(boolean ghostMode) {
        this.isGhostMode = ghostMode;
        if (ghostMode) {
            nodePaint.setColor(Color.parseColor("#475569"));
            linePaint.setColor(Color.parseColor("#131B26"));
        } else {
            nodePaint.setColor(Color.parseColor("#00F0FF"));
            linePaint.setColor(Color.parseColor("#1E293B"));
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        nodes.clear();
        for (int i = 0; i < 20; i++) {
            Node node = new Node();
            node.x = random.nextFloat() * w;
            node.y = random.nextFloat() * h;
            node.dx = (random.nextFloat() - 0.5f) * 2;
            node.dy = (random.nextFloat() - 0.5f) * 2;
            nodes.add(node);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);

            node.x += node.dx;
            node.y += node.dy;

            if (node.x < 0 || node.x > getWidth()) node.dx = -node.dx;
            if (node.y < 0 || node.y > getHeight()) node.dy = -node.dy;

            for (int j = i + 1; j < nodes.size(); j++) {
                Node other = nodes.get(j);
                float dist = (float) Math.hypot(node.x - other.x, node.y - other.y);
                if (dist < 300) {
                    linePaint.setAlpha((int) (255 * (1 - dist / 300)));
                    canvas.drawLine(node.x, node.y, other.x, other.y, linePaint);
                }
            }
            nodePaint.setAlpha(255);
            canvas.drawCircle(node.x, node.y, 6, nodePaint);
        }

        postInvalidateOnAnimation();
    }
}
