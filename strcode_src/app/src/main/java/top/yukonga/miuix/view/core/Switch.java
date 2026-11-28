package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;

/**
 * Miuix Switch（MIUI 风格）：圆角矩形轨道 + 圆角方块 thumb。
 * 开启态：主色轨道 + 亮 thumb；关闭态：灰轨道 + 白 thumb，FolME 缓动过渡。
 */
public class Switch extends Component {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(Switch sw, boolean checked);
    }

    private boolean checked = false;
    private boolean dark = false;
    private float progress = 0f; // 0..1
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private OnCheckedChangeListener listener;

     private final int onTrack = 0xFF3482FF;
     private final int offTrackLight = 0xFFE6E6E6;
     private final int offTrackDark = 0xFF4A4A4A;
     private final int thumbOn = 0xFFFFFFFF;
     private final int thumbOffLight = 0xFFFFFFFF;
     private final int thumbOffDark = 0xFFB2B2B2;

    public Switch(Context context) {
        this(context, null);
    }

    public Switch(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Switch(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
        trackPaint.setStyle(Paint.Style.FILL);
        thumbPaint.setStyle(Paint.Style.FILL);
    }

    public Switch init(boolean darkMode) {
        this.dark = darkMode;
        return this;
    }

    public void setChecked(boolean c) {
        if (this.checked == c) return;
        this.checked = c;
        animateTo(checked ? 1f : 0f);
        invalidate();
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
        a.setDuration(220);
        a.setInterpolator(new DecelerateInterpolator(1.4f));
        a.addUpdateListener(anim -> {
            progress = (float) anim.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (isEnabled() && event.getActionMasked() == MotionEvent.ACTION_UP
                && event.getX() >= 0 && event.getX() <= getWidth()
                && event.getY() >= 0 && event.getY() <= getHeight()) {
            setChecked(!checked);
            performClick();
        }
        return true;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MiuixUtils.dp(getContext(), 50);
        int h = MiuixUtils.dp(getContext(), 28);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        int radius = h / 2;
        trackPaint.setColor(mix(offTrack(dark), onTrack, progress));
        canvas.drawRoundRect(new RectF(0, 0, w, h), radius, radius, trackPaint);
        float thumbSize = h - 8;
        float maxX = w - thumbSize - 4;
        float tx = 4 + progress * (maxX - 4);
        thumbPaint.setColor(mix(thumbNormal(dark), thumbOn, progress));
        canvas.drawRoundRect(new RectF(tx, (h - thumbSize) / 2f, tx + thumbSize, (h + thumbSize) / 2f), 6, 6, thumbPaint);
    }

    private int offTrack(boolean dark) {
        return dark ? offTrackDark : offTrackLight;
    }

    private int thumbNormal(boolean dark) {
        return dark ? thumbOffDark : thumbOffLight;
    }

    private int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        int al = (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t);
        return Color.argb(al, r, g, bl);
    }
}
