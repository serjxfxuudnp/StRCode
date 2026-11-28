package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Miuix ScrollBar：细长滑块（用于自定义滚动指示，如横向 Tab 指示条）。
 */
public class ScrollBar extends View {

    private float ratio = 0.5f; // 0..1
    private boolean dark = false;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ScrollBar(Context context) {
        this(context, null);
    }

    public ScrollBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ScrollBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        paint.setColor(0xFF3482FF);
    }

    public ScrollBar init(boolean darkMode) {
        this.dark = darkMode;
        return this;
    }

    public void setRatio(float r) {
        this.ratio = Math.max(0f, Math.min(1f, r));
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MiuixUtils.dp(getContext(), 6), MeasureSpec.getSize(heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int track = dark ? 0x26FFFFFF : 0x14000000;
        int h = getHeight();
        RectF bg = new RectF(0, 0, getWidth(), h);
        paint.setColor(track);
        canvas.drawRoundRect(bg, getWidth() / 2f, getWidth() / 2f, paint);
        float thumbH = Math.max(getWidth() * 3f, h * 0.18f);
        float y = (h - thumbH) * ratio;
        paint.setColor(Color.WHITE);
        paint.setShadowLayer(MiuixUtils.dpF(getContext(), 4), 0, MiuixUtils.dpF(getContext(), 1), 0x22000000);
        canvas.drawRoundRect(new RectF(0, y, getWidth(), y + thumbH), getWidth() / 2f, getWidth() / 2f, paint);
        paint.clearShadowLayer();
    }
}
