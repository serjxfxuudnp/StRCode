package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.widget.TextView;

/**
 * Miuix Badge：角标（红点 / 数字）。
 */
public class Badge extends Component {

    private TextView countText;
    private int sizeDp = 18;

    public Badge(Context context) {
        this(context, null);
    }

    public Badge(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Badge(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setMiuixBackgroundFlat(18, Color.parseColor("#E94634"));
    }

    public Badge init(int count) {
        int w = MiuixUtils.dp(getContext(), maxDp(count));
        countText = new TextView(getContext());
        countText.setTextColor(Color.WHITE);
        countText.setTextSize(10);
        countText.setGravity(android.view.Gravity.CENTER);
        addView(countText, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setCount(count);
        setMinimumWidth(w);
        return this;
    }

    private int maxDp(int count) {
        if (count <= 0) return 10;
        String s = String.valueOf(count);
        return Math.max(18, 14 + s.length() * 8);
    }

    public void setCount(int count) {
        if (count <= 0) {
            setVisibility(GONE);
        } else {
            setVisibility(VISIBLE);
            if (countText != null) countText.setText(count > 99 ? "99+" : String.valueOf(count));
        }
    }
}
