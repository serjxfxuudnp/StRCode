package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * Miuix FloatingToolbar：悬浮操作按钮组（横向胶囊排列）。
 */
public class FloatingToolbar extends Component {

    public interface OnActionClick { void onClick(); }

    private LinearLayout row;
    private boolean dark = false;
    private List<IconButton> items = new ArrayList<>();

    public FloatingToolbar(Context context) {
        this(context, null);
    }

    public FloatingToolbar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public FloatingToolbar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public FloatingToolbar init(boolean darkMode) {
        this.dark = darkMode;
        setMiuixBackgroundFlat(25, dark ? 0xF02E2E2E : 0xF0FFFFFF);
        row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = MiuixUtils.dp(getContext(), 6);
        lp.rightMargin = MiuixUtils.dp(getContext(), 6);
        addView(row, lp);
        return this;
    }

    public void addAction(Drawable icon, int tint, OnActionClick onClick) {
        IconButton b = new IconButton(getContext());
        b.init(icon, MiuixUtils.dp(getContext(), 18), tint != 0 ? tint : (dark ? 0xE6FFFFFF : 0xCC000000));
        b.setOnClickListener(v -> {
            if (onClick != null) onClick.onClick();
        });
        row.addView(b, new LinearLayout.LayoutParams(
                MiuixUtils.dp(getContext(), 40), MiuixUtils.dp(getContext(), 40)));
        items.add(b);
    }

    public int getActionCount() {
        return items.size();
    }
}
