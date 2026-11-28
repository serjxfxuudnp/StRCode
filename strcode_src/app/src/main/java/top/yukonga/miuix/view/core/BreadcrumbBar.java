package top.yukonga.miuix.view.core;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Miuix BreadcrumbBar：面包屑导航（/ 分隔层级路径，最后一级高亮）。
 */
public class BreadcrumbBar extends Component {

    public interface OnSliceClick { void onClick(int index, String crumb); }

    private boolean dark = false;
    private OnSliceClick listener;
    private LinearLayout container;

    public BreadcrumbBar(Context context) {
        this(context, null);
    }

    public BreadcrumbBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public BreadcrumbBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public BreadcrumbBar init(boolean darkMode, String path, String separator, OnSliceClick l) {
        this.dark = darkMode;
        this.listener = l;
        HorizontalScrollView scroll = new HorizontalScrollView(getContext());
        scroll.setHorizontalScrollBarEnabled(false);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        addView(scroll, lp);

        container = new LinearLayout(getContext());
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(container, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.WRAP_CONTENT));

        String[] slices = path.split(java.util.regex.Pattern.quote(separator));
        for (int i = 0; i < slices.length; i++) {
            if (i > 0) {
                TextView sep = new TextView(getContext());
                sep.setText(" / ");
                sep.setTextSize(14);
                sep.setTextColor(dark ? 0x66FFFFFF : 0x33000000);
                container.addView(sep, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            final int idx = i;
            TextView tv = new TextView(getContext());
            tv.setText(slices[i]);
            tv.setTextSize(14);
            boolean last = i == slices.length - 1;
            tv.setTextColor(last ? (dark ? 0xE6FFFFFF : 0xCC000000)
                    : (dark ? 0x99FFFFFF : 0x66000000));
            tv.setOnClickListener(v -> {
                if (listener != null) listener.onClick(idx, slices[idx]);
            });
            container.addView(tv, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        return this;
    }
}
