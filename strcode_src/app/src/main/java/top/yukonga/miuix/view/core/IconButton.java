package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.ImageView;

/**
 * Miuix IconButton：图标按钮，圆形按压反馈容器。
 */
public class IconButton extends Component {

    private ImageView icon;

    public IconButton(Context context) {
        this(context, null);
    }

    public IconButton(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public IconButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
        setFocusable(true);
        setMiuixBackground(24, Color.TRANSPARENT,
                MiuixUtils.pressMask(Color.WHITE, false));
    }

    public IconButton init(Drawable iconDrawable, int iconSizeDp, int tint) {
        icon = new ImageView(getContext());
        icon.setImageDrawable(iconDrawable);
        icon.setColorFilter(tint);
        addView(icon, new LayoutParams(MiuixUtils.dp(getContext(), iconSizeDp),
                MiuixUtils.dp(getContext(), iconSizeDp), Gravity.CENTER));
        return this;
    }

    public ImageView getIconView() {
        return icon;
    }

    public void setIcon(Drawable d, int tint) {
        if (icon == null) icon = new ImageView(getContext());
        icon.setImageDrawable(d);
        icon.setColorFilter(tint);
    }
}
