package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Miuix ProgressIndicator：
 * - 圆形：indeterminate 旋转加载
 * - 线性：确定/不确定进度条
 */
public class ProgressIndicator extends View {

    public static final int TYPE_CIRCULAR = 0;
    public static final int TYPE_LINEAR = 1;

    private int type = TYPE_CIRCULAR;
    private float progress = 0f;      // 0..1（linear 确定）
    private float indeterminate = 0f; // 0..1（circular 旋转角 / linear 滑动）
    private boolean running = true;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
     private int color = 0xFF3482FF;
     private int trackColor;
    private ValueAnimator animator;

    public ProgressIndicator(Context context) {
        this(context, null);
    }

    public ProgressIndicator(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ProgressIndicator(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public ProgressIndicator init(int type, boolean dark) {
        this.type = type;
        this.trackColor = dark ? 0x33FFFFFF : 0x1A000000;
        return this;
    }

    public void setProgress(float p) {
        this.progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    public void setIndeterminate(boolean running) {
        this.running = running;
        if (running) startAnim();
    }

    public void setColor( int c) {
        this.color = c;
        invalidate();
    }

    private void startAnim() {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(type == TYPE_CIRCULAR ? 900 : 1200);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(animation -> {
            indeterminate = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (running) startAnim();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (type == TYPE_LINEAR) {
            int h = MiuixUtils.dp(getContext(), 4);
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h);
        } else {
            int s = MiuixUtils.dp(getContext(), 26);
            setMeasuredDimension(s, s);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (type == TYPE_LINEAR) {
            drawLinear(canvas);
        } else {
            drawCircular(canvas);
        }
    }

    private void drawLinear(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float seg = w * 0.55f;
        float head = indeterminate * (w + seg * 2) - seg;
        RectF track = new RectF(0, 0, w, h);
        paint.setColor(trackColor);
        canvas.drawRoundRect(track, h / 2, h / 2, paint);
        paint.setColor(color);
        RectF fill = new RectF(Math.max(0, head),
                (h - MiuixUtils.dpF(getContext(), 3)) / 2f,
                Math.min(w, head + seg),
                (h + MiuixUtils.dpF(getContext(), 3)) / 2f);
        if (fill.right > fill.left) {
            canvas.drawRoundRect(fill, 1.5f, 1.5f, paint);
        }
    }

    private void drawCircular(Canvas canvas) {
        float c = getWidth() / 2f;
        float r = c * 0.8f;
        float stroke = MiuixUtils.dpF(getContext(), 3.2f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(trackColor);
        canvas.drawCircle(c, c, r, paint);
        paint.setColor(color);
        float start = indeterminate * 360f - 120f;
        float sweep = 100f + 40f * (float) Math.sin(indeterminate * 2 * Math.PI);
        canvas.drawArc(new RectF(c - r, c - r, c + r, c + r), start, sweep, false, paint);
    }
}
