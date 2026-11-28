package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.widget.TextView;

/**
 * Miuix SmallTitle：分区小标题（14sp 次级色半透明）。
 */
public class SmallTitle extends TextView {

    public SmallTitle(Context context) {
        this(context, null);
    }

    public SmallTitle(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SmallTitle(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setTextSize(14);
        setTypeface(Typeface.DEFAULT_BOLD);
        setIncludeFontPadding(false);
    }

    public SmallTitle init(CharSequence text, int color, int gravity) {
        setText(text);
        setTextColor(color);
        setGravity(gravity);
        return this;
    }
}
