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
 * Miuix NavigationRail：侧边导航栏（竖排图标 + 文字，选中主色胶囊背景）。
 */
public class NavigationRail extends Component {

    public interface OnItemSelectedListener {
        void onItemSelected(int index);
    }

    private LinearLayout rail;
    private int selected = 0;
    private boolean dark = false;
    private OnItemSelectedListener listener;
    private List<LinearLayout> itemViews = new ArrayList<>();

    public NavigationRail(Context context) {
        this(context, null);
    }

    public NavigationRail(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NavigationRail(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public NavigationRail init(boolean darkMode, int count, OnItemSelectedListener listener) {
        this.dark = darkMode;
        this.listener = listener;
        setMiuixBackgroundFlat(0, dark ? 0xFF242424 : Color.WHITE);
        rail = new LinearLayout(getContext());
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams lp = new LayoutParams(MiuixUtils.dp(getContext(), 72), LayoutParams.MATCH_PARENT);
        addView(rail, lp);
        for (int i = 0; i < count; i++) {
            LinearLayout item = new LinearLayout(getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, MiuixUtils.dp(getContext(), 10), 0, MiuixUtils.dp(getContext(), 10));
            android.widget.TextView label = new android.widget.TextView(getContext());
            label.setTextSize(10);
            label.setTextColor(dark ? 0x99FFFFFF : 0x66000000);
            item.addView(label, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            item.setTag(label);
            final int index = i;
            item.setOnClickListener(v -> {
                selected = index;
                updateSelection();
                if (listener != null) listener.onItemSelected(index);
            });
            rail.addView(item, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            itemViews.add(item);
        }
        updateSelection();
        return this;
    }

    public void setItem(int index, Drawable icon, String title) {
        if (index < itemViews.size()) {
            android.widget.TextView label = (android.widget.TextView) itemViews.get(index).getTag();
            label.setText(title);
        }
    }

    private void updateSelection() {
        for (int i = 0; i < itemViews.size(); i++) {
            android.widget.TextView label = (android.widget.TextView) itemViews.get(i).getTag();
            boolean sel = i == selected;
            label.setTextColor(sel ? 0xFF3482FF : (dark ? 0x99FFFFFF : 0x66000000));
            label.setTypeface(android.graphics.Typeface.DEFAULT, sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    public void setSelectedIndex(int index) {
        selected = index;
        updateSelection();
    }

    public int getSelectedIndex() {
        return selected;
    }
}
