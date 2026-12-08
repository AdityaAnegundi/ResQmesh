package com.example.resqmesh.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Deep Bordeaux live mesh topology visualizer rendering multi-hop routing arcs,
 * pulsing relay nodes, hop-count badges, and animated multi-hop relay simulation.
 */
public class MeshTopologyView extends View {

    public interface OnSimulationCompleteListener {
        void onSimulationComplete(int totalHops, long simulatedLatencyMs);
    }

    private final Paint gridRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcBasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcActivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodeFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodeBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodePulsePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint packetGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint packetCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hopBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path hop1Path = new Path();
    private final Path hop2Path = new Path();
    private final PathMeasure pathMeasure1 = new PathMeasure();
    private final PathMeasure pathMeasure2 = new PathMeasure();
    private final float[] packetPos = new float[2];

    private float localX, localY;
    private float relayX, relayY;
    private float hubX, hubY;
    private float nodeRadius;

    private float pulsePhase = 0f;
    private float simProgress = 0f;
    private boolean isSimulating = false;
    private int realPeerCount = 0;

    private ValueAnimator pulseAnimator;
    private ValueAnimator simAnimator;

    public MeshTopologyView(Context context) {
        super(context);
        init();
    }

    public MeshTopologyView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MeshTopologyView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        gridRingPaint.setColor(Color.parseColor("#24542031"));
        gridRingPaint.setStyle(Paint.Style.STROKE);
        gridRingPaint.setStrokeWidth(dp(1f));

        arcBasePaint.setColor(Color.parseColor("#542031"));
        arcBasePaint.setStyle(Paint.Style.STROKE);
        arcBasePaint.setStrokeWidth(dp(2f));
        arcBasePaint.setPathEffect(new DashPathEffect(new float[]{dp(6f), dp(5f)}, 0f));

        arcGlowPaint.setColor(Color.parseColor("#55FF7A59"));
        arcGlowPaint.setStyle(Paint.Style.STROKE);
        arcGlowPaint.setStrokeWidth(dp(6f));
        arcGlowPaint.setStrokeCap(Paint.Cap.ROUND);

        arcActivePaint.setColor(Color.parseColor("#FF7A59"));
        arcActivePaint.setStyle(Paint.Style.STROKE);
        arcActivePaint.setStrokeWidth(dp(2.5f));
        arcActivePaint.setStrokeCap(Paint.Cap.ROUND);

        nodeFillPaint.setColor(Color.parseColor("#340D19"));
        nodeFillPaint.setStyle(Paint.Style.FILL);

        nodeBorderPaint.setStyle(Paint.Style.STROKE);
        nodeBorderPaint.setStrokeWidth(dp(2f));

        nodePulsePaint.setStyle(Paint.Style.STROKE);
        nodePulsePaint.setStrokeWidth(dp(1.5f));

        packetGlowPaint.setColor(Color.parseColor("#77FF7A59"));
        packetGlowPaint.setStyle(Paint.Style.FILL);

        packetCorePaint.setColor(Color.parseColor("#FAF3F0"));
        packetCorePaint.setStyle(Paint.Style.FILL);

        labelPaint.setColor(Color.parseColor("#FAF3F0"));
        labelPaint.setTextSize(sp(11f));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        hopBadgePaint.setColor(Color.parseColor("#E8C5A5"));
        hopBadgePaint.setTextSize(sp(10f));
        hopBadgePaint.setTextAlign(Paint.Align.CENTER);
        hopBadgePaint.setTypeface(Typeface.MONOSPACE);
    }

    public void setRealPeerCount(int count) {
        this.realPeerCount = Math.max(0, count);
        invalidate();
    }

    public void startRelaySimulation(@Nullable OnSimulationCompleteListener listener) {
        if (simAnimator != null) {
            simAnimator.cancel();
        }
        isSimulating = true;
        simProgress = 0f;

        simAnimator = ValueAnimator.ofFloat(0f, 1f);
        simAnimator.setDuration(2100L);
        simAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        simAnimator.addUpdateListener(animation -> {
            simProgress = (float) animation.getAnimatedValue();
            invalidate();
        });
        simAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                isSimulating = false;
                simProgress = 1f;
                invalidate();
                if (!cancelled && listener != null) {
                    long simulatedLatency = 118L + (realPeerCount * 14L);
                    listener.onSimulationComplete(2, simulatedLatency);
                }
            }
        });
        simAnimator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultW = (int) dp(280f);
        int defaultH = (int) dp(185f);
        setMeasuredDimension(
                resolveSize(defaultW, widthMeasureSpec),
                resolveSize(defaultH, heightMeasureSpec)
        );
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) {
            return;
        }
        nodeRadius = dp(16f);
        localX = w * 0.16f;
        localY = h * 0.64f;

        relayX = w * 0.50f;
        relayY = h * 0.28f;

        hubX = w * 0.84f;
        hubY = h * 0.62f;

        hop1Path.reset();
        hop1Path.moveTo(localX, localY);
        hop1Path.quadTo(w * 0.28f, h * 0.25f, relayX, relayY);
        pathMeasure1.setPath(hop1Path, false);

        hop2Path.reset();
        hop2Path.moveTo(relayX, relayY);
        hop2Path.quadTo(w * 0.72f, h * 0.25f, hubX, hubY);
        pathMeasure2.setPath(hop2Path, false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) {
            startPulse();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimators();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) {
            startPulse();
        } else {
            stopAnimators();
        }
    }

    private void startPulse() {
        if (pulseAnimator != null && pulseAnimator.isRunning()) {
            return;
        }
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f);
        pulseAnimator.setDuration(1800L);
        pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnimator.setRepeatMode(ValueAnimator.RESTART);
        pulseAnimator.setInterpolator(new LinearInterpolator());
        pulseAnimator.addUpdateListener(animation -> {
            pulsePhase = (float) animation.getAnimatedValue();
            invalidate();
        });
        pulseAnimator.start();
    }

    private void stopAnimators() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        if (simAnimator != null) {
            simAnimator.cancel();
            simAnimator = null;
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

        // Subtle background range rings around Local Device
        canvas.drawCircle(localX, localY, dp(42f), gridRingPaint);
        canvas.drawCircle(localX, localY, dp(76f), gridRingPaint);

        // Base dashed topology arcs
        canvas.drawPath(hop1Path, arcBasePaint);
        canvas.drawPath(hop2Path, arcBasePaint);

        // Active glowing hop paths
        if (isSimulating || simProgress > 0f) {
            if (simProgress > 0f) {
                canvas.drawPath(hop1Path, arcGlowPaint);
                canvas.drawPath(hop1Path, arcActivePaint);
            }
            if (simProgress >= 0.5f) {
                canvas.drawPath(hop2Path, arcGlowPaint);
                canvas.drawPath(hop2Path, arcActivePaint);
            }
        }

        // Hop labels
        canvas.drawText("HOP 0 -> HOP 1", (localX + relayX) / 2f - dp(12f), h * 0.28f, hopBadgePaint);
        canvas.drawText("HOP 1 -> HOP 2", (relayX + hubX) / 2f + dp(12f), h * 0.28f, hopBadgePaint);

        // Nodes
        drawNode(canvas, localX, localY, "Local Device",
                String.format(Locale.US, "TTL 3 • %d PEER%s", realPeerCount, realPeerCount == 1 ? "" : "S"),
                "#FF7A59", true);

        boolean relayReached = isSimulating ? simProgress >= 0.48f : simProgress >= 1f;
        drawNode(canvas, relayX, relayY, "Relay Node B", "HOP 1",
                relayReached ? "#FAF3F0" : "#E8C5A5", relayReached);

        boolean hubReached = !isSimulating && simProgress >= 1f;
        drawNode(canvas, hubX, hubY, "Security Hub", "HOP 2",
                hubReached ? "#34D399" : "#E8C5A5", hubReached);

        // Moving packet orb during simulation
        if (isSimulating) {
            if (simProgress < 0.5f) {
                float segT = simProgress / 0.5f;
                pathMeasure1.getPosTan(pathMeasure1.getLength() * segT, packetPos, null);
            } else {
                float segT = (simProgress - 0.5f) / 0.5f;
                pathMeasure2.getPosTan(pathMeasure2.getLength() * segT, packetPos, null);
            }
            canvas.drawCircle(packetPos[0], packetPos[1], dp(10f), packetGlowPaint);
            canvas.drawCircle(packetPos[0], packetPos[1], dp(5f), packetCorePaint);
        }
    }

    private void drawNode(
            Canvas canvas,
            float x,
            float y,
            String title,
            String sub,
            String ringColorHex,
            boolean pulseActive) {

        int color = Color.parseColor(ringColorHex);
        if (pulseActive) {
            nodePulsePaint.setColor(color);
            nodePulsePaint.setAlpha((int) (180 * (1f - pulsePhase)));
            canvas.drawCircle(x, y, nodeRadius + dp(12f) * pulsePhase, nodePulsePaint);
        }

        canvas.drawCircle(x, y, nodeRadius, nodeFillPaint);
        nodeBorderPaint.setColor(color);
        canvas.drawCircle(x, y, nodeRadius, nodeBorderPaint);

        packetCorePaint.setColor(color);
        canvas.drawCircle(x, y, dp(5f), packetCorePaint);
        packetCorePaint.setColor(Color.parseColor("#FAF3F0"));

        canvas.drawText(title, x, y + nodeRadius + dp(16f), labelPaint);
        canvas.drawText(sub, x, y + nodeRadius + dp(29f), hopBadgePaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
