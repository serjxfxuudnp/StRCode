package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Miuix TopAppBar：顶栏（返回按钮 + 标题 + 右侧操作按钮区）。
 */
public class TopAppBar extends Component {

    public interface OnNavClick { void onClick(); }

    private TextView titleView;
    private ImageView navIcon;
    private FrameLayout actionsContainer;

    public TopAppBar(Context context) {
        this(context, null);
    }

    public TopAppBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TopAppBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public TopAppBar init(boolean dark, CharSequence title, Drawable navDrawable, OnActionClick navClick) {
        setMiuixBackgroundFlat(0, dark ? 0xFF242424 : Color.WHITE);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(50), Gravity.CENTER);
        setLayoutParams(lp);

        if (navDrawable != null) {
            IconButton nav = new IconButton(getContext());
            nav.init(navDrawable, 20, dark ? 0xE6FFFFFF : 0xCC000000);
            nav.setOnClickListener(v -> {
                if (navClick != null) navClick.onClick();
            });
            FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
            addView(nav, np);
        }

        titleView = new TextView(getContext());
        titleView.setText(title);
        titleView.setTextSize(20);
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleView.setTextColor(dark ? 0xE6FFFFFF : Color.BLACK);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START);
        tp.leftMargin = navDrawable != null ? dp(52) : dp(16);
        addView(titleView, tp);

        actionsContainer = new FrameLayout(getContext());
        actionsContainer.setClickable(true);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.END);
        cp.rightMargin = dp(8);
        addView(actionsContainer, cp);
        return this;
    }

    public interface OnActionClick { void onClick(); }

    public void addAction(Drawable icon, int tint, OnActionClick onClick) {
        IconButton b = new IconButton(getContext());
        b.init(icon, dp(20), tint);
        b.setOnClickListener(v -> {
            if (onClick != null) onClick.onClick();
        });
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER_VERTICAL | Gravity.END);
        int existing = actionsContainer.getChildCount();
        bp.rightMargin = existing * dp(44);
        actionsContainer.addView(b, bp);
    }

    public void setTitle(CharSequence t) {
        titleView.setText(t);
    }

    public TextView getTitleView() {
        return titleView;
    }

    private int dp(float v) {
        return MiuixUtils.dp(getContext(), v);
    }
}
