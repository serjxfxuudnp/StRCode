package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.View;

/**
 * Miuix Card：卡片容器（surfaceContainerHighest 背景、16dp 圆角、可选按压）。
 */
public class Card extends Component {

    public Card(Context context) {
        this(context, null);
    }

    public Card(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Card(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** 初始化卡片：主题（0 亮 / 1 暗）+ 是否可点击 */
    public Card init(int scheme, boolean clickable) {
        boolean dark = scheme == 1;
        int bg = dark ? 0xFF2D2D2D : 0xFFE8E8E8;
        setMiuixBackground(16, bg, clickable);
        setClickable(clickable);
        if (!clickable) setFocusable(false);
        return this;
    }

    public Card init(int scheme, boolean clickable, int radiusDp) {
        boolean dark = scheme == 1;
        int bg = dark ? 0xFF2D2D2D : 0xFFE8E8E8;
        setMiuixBackground(radiusDp, bg, clickable);
        setClickable(clickable);
        return this;
    }
}
