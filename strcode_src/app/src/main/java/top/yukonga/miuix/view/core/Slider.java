package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;

/**
 * Miuix Slider：滑块（轨道 + 关键点 + 拖动 thumb，支持步进）。
 */
public class Slider extends Component {

    public interface OnValueChangeListener {
        void onValueChanged(Slider s, float value);
    }

    private float min = 0f, max = 1f, step = 0f, value = 0.5f;
    private boolean dark = false;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private OnValueChangeListener listener;
    private boolean tracking = false;

    public Slider(Context context) {
        this(context, null);
    }

    public Slider(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Slider(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
    }

    public Slider init(boolean darkMode) {
        this.dark = darkMode;
        return this;
    }

    public Slider range(float min, float max, float step) {
        this.min = min;
        this.max = max;
        this.step = step;
        return this;
    }

    public void setValue(float v) {
        this.value = clamp(v);
        invalidate();
        if (listener != null) listener.onValueChanged(this, this.value);
    }

    public float getValue() {
        return value;
    }

    public void setOnValueChangeListener(OnValueChangeListener l) {
        this.listener = l;
    }

    private float clamp(float v) {
        v = Math.max(min, Math.min(max, v));
        if (step > 0) {
            v = Math.round((v - min) / step) * step + min;
        }
        return v;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MiuixUtils.dp(getContext(), 42));
    }

    private float ratio() {
        return (value - min) / (max - min);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        float pad = MiuixUtils.dpF(getContext(), 16);
        float left = pad, right = w - pad;
        float r = MiuixUtils.dpF(getContext(), 3);
        trackPaint.setColor(dark ? 0x26FFFFFF : 0x0F000000);
        trackPaint.setStyle(Paint.Style.FILL);
        RectF track = new RectF(left, cy - r, right, cy + r);
        canvas.drawRoundRect(track, r, r, trackPaint);
        float ratio = ratio();
        float fillX = left + (right - left) * ratio;
        fillPaint.setColor(0xFF3482FF);
        RectF fill = new RectF(left, cy - r, fillX, cy + r);
        canvas.drawRoundRect(fill, r, r, fillPaint);
        // thumb
        thumbPaint.setColor(Color.WHITE);
        float tr = MiuixUtils.dpF(getContext(), tracking ? 12 : 11);
        canvas.drawCircle(fillX, cy, tr, thumbPaint);
        thumbPaint.setStyle(Paint.Style.STROKE);
        thumbPaint.setStrokeWidth(MiuixUtils.dpF(getContext(), 0.6f));
        thumbPaint.setColor(dark ? 0x33FFFFFF : 0x14000000);
        if (tracking) {
            canvas.drawCircle(fillX, cy, tr + MiuixUtils.dpF(getContext(), 7), thumbPaint);
        }
        thumbPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        float w = getWidth();
        float pad = MiuixUtils.dpF(getContext(), 16);
        float ratio = (event.getX() - pad) / (w - pad * 2);
        ratio = Math.max(0f, Math.min(1f, ratio));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                tracking = true;
                setValue(min + ratio * (max - min));
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                setValue(min + ratio * (max - min));
                invalidate();
                performClick();
                return true;
        }
        return super.onTouchEvent(event);
    }
}
