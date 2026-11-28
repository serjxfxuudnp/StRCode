package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.View;

/**
 * Miuix Divider：1dp 分隔线，颜色取色板 dividerLine。
 */
public class Divider extends View {

    private boolean vertical = false;
    private int lineColor = Color.parseColor("#E0E0E0");

    public Divider(Context context) {
        this(context, null);
    }

    public Divider(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Divider(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setBackgroundColor(lineColor);
    }

    public void setDividerColor(int color) {
        this.lineColor = color;
        setBackgroundColor(color);
    }

    public void setVertical(boolean vertical) {
        this.vertical = vertical;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (vertical) {
            int w = MiuixUtils.dp(getContext(), 1);
            setMeasuredDimension(w, MeasureSpec.getSize(heightMeasureSpec));
        } else {
            int h = MiuixUtils.dp(getContext(), 1);
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h);
        }
    }
}
