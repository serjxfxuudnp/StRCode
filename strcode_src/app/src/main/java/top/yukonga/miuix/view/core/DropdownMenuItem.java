package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Miuix DropdownMenuItem：列表式菜单单项（图标 + 标题，危险项红色）。
 */
public class DropdownMenuItem extends Component {

    public DropdownMenuItem(Context context) {
        this(context, null);
    }

    public DropdownMenuItem(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public DropdownMenuItem(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public DropdownMenuItem init(MenuItem item, boolean dark) {
        setMiuixBackground(0, Color.TRANSPARENT, true);
        setMinimumHeight(MiuixUtils.dp(getContext(), 48));
        if (item.isDangerous()) {
            setMiuixBackgroundFlat(0, Color.TRANSPARENT);
        }
        setWillNotDraw(false);

        if (item.getIcon() != null) {
            ImageView icon = new ImageView(getContext());
            icon.setImageDrawable(item.getIcon());
            icon.setColorFilter(item.isDangerous() ? 0xFFE5484D
                    : (dark ? 0xE6FFFFFF : 0x99000000));
            LayoutParams ilp = new LayoutParams(MiuixUtils.dp(getContext(), 24),
                    MiuixUtils.dp(getContext(), 24), Gravity.CENTER_VERTICAL);
            ilp.leftMargin = MiuixUtils.dp(getContext(), 12);
            addView(icon, ilp);
        }

        TextView label = new TextView(getContext());
        label.setText(item.getTitle());
        label.setTextSize(15);
        label.setTextColor(item.isDangerous() ? 0xFFFF5A5F
                : (dark ? 0xE6FFFFFF : 0xD9000000));
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setTypeface(android.graphics.Typeface.DEFAULT,
                item.isDangerous() ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.NORMAL);
        LayoutParams llp = new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL);
        llp.leftMargin = MiuixUtils.dp(getContext(), item.getIcon() != null ? 12 : 16);
        llp.rightMargin = MiuixUtils.dp(getContext(), 20);
        addView(label, llp);
        return this;
    }
}
