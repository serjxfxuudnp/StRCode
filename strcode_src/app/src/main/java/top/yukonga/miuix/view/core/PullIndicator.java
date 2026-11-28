package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * PullToRefresh 的旋转圆形指示器。
 */
public class PullIndicator extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress = 0f;
    private boolean spinning = false;
    private ValueAnimator animator;

    public PullIndicator(Context context) {
        this(context, null);
    }

    public PullIndicator(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PullIndicator(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        paint.setColor(0xFF3482FF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(MiuixUtils.dpF(getContext(), 3));
    }

    public void setVisible(boolean v) {
        setVisibility(v ? VISIBLE : INVISIBLE);
    }

    public void onProgress(float overs, boolean start) {
        if (spinning) return;
        this.progress = Math.min(1f, overs / MiuixUtils.dpF(getContext(), 60));
        invalidate();
        if (start) startSpin();
    }

    public void reset() {
        stopSpin();
        progress = 0f;
        invalidate();
    }

    public void startSpin() {
        spinning = true;
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 360f);
        animator.setDuration(800);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(a -> {
            this.angle = (float) a.getAnimatedValue();
            this.progress = 0.75f;
            invalidate();
        });
        animator.start();
    }

    public void stopSpin() {
        spinning = false;
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private float angle = 0f;

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int s = MiuixUtils.dp(getContext(), 24);
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float c = getWidth() / 2f;
        float r = c * 0.7f;
        float sweep = spinning ? 120f : 40f + 240f * progress;
        float start = spinning ? angle : -90f + 40f * progress;
        paint.setColor(spinning ? 0xFF3482FF : 0x663482FF);
        canvas.drawArc(c - r, c - r, c + r, c + r, start, sweep, false, paint);
    }
}
