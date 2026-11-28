package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;

/**
 * Miuix RadioButton：圆形单选按钮。
 */
public class RadioButton extends Component {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(RadioButton rb, boolean checked);
    }

    private boolean checked = false;
    private boolean dark = false;
    private float progress = 0f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private OnCheckedChangeListener listener;

    public RadioButton(Context context) {
        this(context, null);
    }

    public RadioButton(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public RadioButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
    }

    public RadioButton init(boolean darkMode) {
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
            setChecked(true);
            performClick();
        }
        return true;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MiuixUtils.dp(getContext(), 20), MiuixUtils.dp(getContext(), 20));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float c = getWidth() / 2f;
        int borderColor = dark ? 0x99FFFFFF : 0x33000000;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(MiuixUtils.dpF(getContext(), 1.6f));
        paint.setColor(mix(borderColor, 0xFF3482FF, progress));
        canvas.drawCircle(c, c, c * 0.42f, paint);
        if (progress > 0.3f) {
            float cr = c * 0.28f * (progress - 0.3f) / 0.7f;
            if (cr > 0) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFF3482FF);
                canvas.drawCircle(c, c, cr + c * 0.10f, paint);
            }
        }
    }

    private int mix(int a, int b, float t) {
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    public static RadioButton make(Context ctx, boolean dark, boolean checked, OnCheckedChangeListener l) {
        RadioButton rb = new RadioButton(ctx);
        rb.init(dark);
        rb.setChecked(checked);
        rb.setOnCheckedChangeListener(l);
        return rb;
    }
}
