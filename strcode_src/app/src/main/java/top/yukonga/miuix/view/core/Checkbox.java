package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;

/**
 * Miuix Checkbox：圆角方形勾选框，勾选时主色填充 + 白色对勾，动画过渡。
 */
public class Checkbox extends Component {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(Checkbox cb, boolean checked);
    }

    private boolean checked = false;
    private boolean dark = false;
    private float progress = 0f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path checkPath = new Path();
    private OnCheckedChangeListener listener;

    public Checkbox(Context context) {
        this(context, null);
    }

    public Checkbox(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Checkbox(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
        checkPaint.setStyle(Paint.Style.STROKE);
        checkPaint.setStrokeWidth(MiuixUtils.dpF(context, 1.6f));
        checkPaint.setStrokeCap(Paint.Cap.ROUND);
        checkPaint.setStrokeJoin(Paint.Join.ROUND);
        checkPaint.setColor(Color.WHITE);
    }

    public Checkbox init(boolean darkMode) {
        this.dark = darkMode;
        return this;
    }

    public void setChecked(boolean c) {
        if (checked == c) return;
        checked = c;
        animateTo(checked ? 1f : 0f);
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener l) {
        this.listener = l;
    }

    private void animateTo(float target) {
        ValueAnimator a = ValueAnimator.ofFloat(progress, target);
        a.setDuration(180);
        a.addUpdateListener(anim -> {
            progress = (float) anim.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (isEnabled() && event.getActionMasked() == MotionEvent.ACTION_UP) {
            setChecked(!checked);
            performClick();
        }
        return true;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MiuixUtils.dp(getContext(), 22), MiuixUtils.dp(getContext(), 22));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float s = getWidth();
        float r = s * 0.28f * (0.3f + 0.7f * progress);
        int border = dark ? 0x99FFFFFF : 0x33000000;
        paint.setColor(mix(border, 0xFF3482FF, progress));
        RectF box = new RectF(r * 0.3f, r * 0.3f, s - r * 0.3f, s - r * 0.3f);
        canvas.drawRoundRect(box, r, r, paint);
        if (progress > 0.5f) {
            float t = (progress - 0.5f) * 2f;
            checkPath.reset();
            float cx = s * 0.28f, cy = s * 0.52f;
            float x2 = s * 0.45f, y2 = s * 0.68f;
            float x3 = s * 0.72f, y3 = s * 0.36f;
            checkPath.moveTo(cx, cy);
            checkPath.lineTo(mixF(cx, x2, t), mixF(cy, y2, t));
            checkPath.lineTo(mixF(x2, x3, Math.max(0, t - 0.15f) / 0.85f), mixF(y2, y3, Math.max(0, t - 0.15f) / 0.85f));
            canvas.drawPath(checkPath, checkPaint);
        }
    }

    private int mix(int a, int b, float t) {
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private float mixF(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static Checkbox make(Context ctx, boolean dark, boolean checked, OnCheckedChangeListener l) {
        Checkbox cb = new Checkbox(ctx);
        cb.init(dark);
        cb.setChecked(checked);
        cb.setOnCheckedChangeListener(l);
        return cb;
    }
}
