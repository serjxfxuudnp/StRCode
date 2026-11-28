package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Miuix TabRow：横向选项卡（选中项主色 + 下划线指示器滑动动画）。
 */
public class TabRow extends Component {

    public interface OnTabSelectedListener {
        void onTabSelected(int index, String title);
    }

    private LinearLayout tabsContainer;
    private List<String> titles = new ArrayList<>();
    private int selectedIndex = 0;
    private boolean dark = false;
    private float indicatorPos = 0f;
    private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private OnTabSelectedListener listener;
    private List<TextView> tabViews = new ArrayList<>();

    public TabRow(Context context) {
        this(context, null);
    }

    public TabRow(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TabRow(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        indicatorPaint.setColor(0xFF3482FF);
    }

    public TabRow init(boolean darkMode, String[] tabs, int selected, OnTabSelectedListener l) {
        this.dark = darkMode;
        this.selectedIndex = selected;
        for (String t : tabs) this.titles.add(t);
        this.listener = l;
        setMiuixBackgroundFlat(0, dark ? 0xFF242424 : Color.WHITE);
        setWillNotDraw(false);

        tabsContainer = new LinearLayout(getContext());
        tabsContainer.setOrientation(LinearLayout.HORIZONTAL);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, MiuixUtils.dp(getContext(), 44));
        addView(tabsContainer, lp);

        for (int i = 0; i < titles.size(); i++) {
            addTab(titles.get(i), i);
        }
        indicatorPos = selectedIndex;
        postInvalidate();
        return this;
    }

    public void setScrollable(boolean scrollable) {
        // 简化：非滚动 tabs 均分宽度
    }

    private void addTab(String title, int index) {
        TextView tv = new TextView(getContext());
        tv.setText(title);
        tv.setTextSize(15);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        tv.setPadding(0, MiuixUtils.dp(getContext(), 10), 0, MiuixUtils.dp(getContext(), 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> setSelected(index, true));
        tabsContainer.addView(tv, lp);
        tabViews.add(tv);
        applyTabColors(tv, index);
    }

    private void applyTabColors(TextView tv, int index) {
        boolean sel = index == selectedIndex;
        tv.setTextColor(sel ? 0xFF3482FF : (dark ? 0x99FFFFFF : 0x66000000));
        tv.setTypeface(android.graphics.Typeface.DEFAULT, sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    public void setSelected(int index, boolean animate) {
        if (index < 0 || index >= tabViews.size()) return;
        int old = selectedIndex;
        selectedIndex = index;
        for (int i = 0; i < tabViews.size(); i++) {
            applyTabColors(tabViews.get(i), i);
        }
        if (animate) {
            ValueAnimator a = ValueAnimator.ofFloat(indicatorPos, index);
            a.setDuration(220);
            a.addUpdateListener(anim -> {
                indicatorPos = (float) anim.getAnimatedValue();
                invalidate();
            });
            a.start();
        } else {
            indicatorPos = index;
            invalidate();
        }
        if (listener != null) listener.onTabSelected(index, titles.get(index));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (tabViews.size() == 0) return;
        int perWidth = getWidth() / tabViews.size();
        float cx = perWidth * (indicatorPos + 0.5f);
        int w = MiuixUtils.dp(getContext(), 18);
        int h = MiuixUtils.dp(getContext(), 3);
        int bottom = getHeight() - MiuixUtils.dp(getContext(), 4);
        RectF r = new RectF(cx - w, bottom - h, cx + w, bottom);
        canvas.drawRoundRect(r, h / 2f, h / 2f, indicatorPaint);
    }
}
