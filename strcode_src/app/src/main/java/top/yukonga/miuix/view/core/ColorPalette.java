package top.yukonga.miuix.view.core;

import android.content.Context;
import android.util.AttributeSet;

/**
 * Miuix ColorPalette：预设色板（内嵌 ColorPicker 配色网格）。
 * init 后通过 setOnColorSelectListener 接收选色回调。
 */
public class ColorPalette extends Component {

    public interface OnColorSelectListener {
        void onColorSelected(int color, String name);
    }

    private ColorPicker picker;
    private OnColorSelectListener listener;

    public ColorPalette(Context context) {
        this(context, null);
    }

    public ColorPalette(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ColorPalette(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public ColorPalette init(boolean darkMode, int[] colorList, String[] nameList, OnColorSelectListener l) {
        this.listener = l;
        picker = new ColorPicker(getContext());
        picker.init(darkMode,
                colorList != null ? colorList : new int[]{
                        0xFF3482FF, 0xFF22C55E, 0xFFF59E0B, 0xFFEF4444,
                        0xFF8B5CF6, 0xFF06B6D4, 0xFF64748B, 0xFF94A3B8},
                nameList, (c, n) -> {
                    if (listener != null) listener.onColorSelected(c, n);
                });
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = MiuixUtils.dp(getContext(), 8);
        lp.bottomMargin = MiuixUtils.dp(getContext(), 8);
        addView(picker, lp);
        return this;
    }
}
