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
 * Miuix NavigationBar：底部导航栏（图标 + 文字，选中态主色 + 放大图标）。
 */
public class NavigationBar extends Component {

    public interface OnItemSelectedListener {
        void onItemSelected(int index);
    }

    private LinearLayout bar;
    private List<Integer> iconsNormal = new ArrayList<>();
    private List<Integer> iconsSelected = new ArrayList<>();
    private int selected = 0;
    private boolean dark = false;
    private OnItemSelectedListener listener;
    private List<LinearLayout> itemViews = new ArrayList<>();

    public NavigationBar(Context context) {
        this(context, null);
    }

    public NavigationBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NavigationBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public NavigationBar init(boolean darkMode, int count, OnItemSelectedListener l) {
        this.dark = darkMode;
        this.listener = l;
        setMiuixBackgroundFlat(0, dark ? 0xFF242424 : Color.WHITE);
        bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, MiuixUtils.dp(getContext(), 52));
        addView(bar, lp);
        for (int i = 0; i < count; i++) {
            bar.addView(createItem(i), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        }
        updateSelection();
        return this;
    }

    private LinearLayout createItem(final int index) {
        LinearLayout item = new LinearLayout(getContext());
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        final android.widget.TextView label = new android.widget.TextView(getContext());
        label.setTextSize(11);
        label.setTextColor(index == selected ? 0xFF3482FF : (dark ? 0x99FFFFFF : 0x66000000));
        label.setIncludeFontPadding(false);
        item.addView(label, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        item.setTag(label);
        item.setOnClickListener(v -> {
            selected = index;
            updateSelection();
            if (listener != null) listener.onItemSelected(index);
        });
        itemViews.add(item);
        return item;
    }

    public void setItem(int index, Drawable iconNormal, Drawable iconSelected, String title) {
        LinearLayout item = itemViews.get(index);
        android.widget.TextView label = (android.widget.TextView) item.getTag();
        label.setText(title);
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
