package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Miuix FloatingActionButton：圆形主操作按钮（主色 + 白色图标）。
 */
public class FloatingActionButton extends Component {

    public FloatingActionButton(Context context) {
        this(context, null);
    }

    public FloatingActionButton(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public FloatingActionButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public FloatingActionButton init(Drawable icon, CharSequence label) {
        setMiuixBackground(28, 0xFF3482FF, true);
        ImageView iv = new ImageView(getContext());
        iv.setImageDrawable(icon);
        iv.setColorFilter(0xFFFFFFFF);
        LayoutParams ilp = new LayoutParams(MiuixUtils.dp(getContext(), 24), MiuixUtils.dp(getContext(), 24), Gravity.CENTER);
        addView(iv, ilp);
        if (label != null && label.length() > 0) {
            TextView tv = new TextView(getContext());
            tv.setText(label);
            tv.setTextSize(10);
            tv.setTextColor(0xFFFFFFFF);
            tv.setGravity(Gravity.CENTER);
            LayoutParams tlp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            tlp.bottomMargin = MiuixUtils.dp(getContext(), 4);
            addView(tv, tlp);
        }
        return this;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int s = MiuixUtils.dp(getContext(), 56);
        setMeasuredDimension(s, s);
    }
}
