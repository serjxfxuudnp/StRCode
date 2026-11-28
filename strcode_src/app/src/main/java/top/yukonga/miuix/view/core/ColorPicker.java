package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.widget.GridLayout;
import android.widget.ImageView;

/**
 * Miuix ColorPicker：颜色选择网格（圆形色块，选中态白色描边）。
 */
public class ColorPicker extends Component {

    public interface OnColorSelectListener {
        void onColorSelected(int color, String name);
    }

    private final GridLayout grid = new GridLayout(getContext());

    public ColorPicker(Context context) {
        this(context, null);
    }

    public ColorPicker(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ColorPicker(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        grid.setColumnCount(4);
    }

    public ColorPicker init(boolean darkMode, final int[] colors, final String[] names, OnColorSelectListener l) {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = GridLayout.LayoutParams.MATCH_PARENT;
        lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        addView(grid, lp);

        for (int i = 0; i < colors.length; i++) {
            final int idx = i;
            ImageView swatch = new ImageView(getContext());
            swatch.setBackground(swatchDrawable(colors[i], false));
            GridLayout.LayoutParams slp = new GridLayout.LayoutParams();
            slp.width = MiuixUtils.dp(getContext(), 38);
            slp.height = MiuixUtils.dp(getContext(), 38);
            slp.setMargins(MiuixUtils.dp(getContext(), 4), MiuixUtils.dp(getContext(), 4),
                    MiuixUtils.dp(getContext(), 4), MiuixUtils.dp(getContext(), 4));
            grid.addView(swatch, slp);
            swatch.setOnClickListener(v -> {
                for (int j = 0; j < grid.getChildCount(); j++) {
                    ImageView child = (ImageView) grid.getChildAt(j);
                    int col = (Integer) child.getTag();
                    child.setBackground(swatchDrawable(col, j == idx));
                }
                if (l != null) {
                    l.onColorSelected(colors[idx], names != null && idx < names.length ? names[idx] : "");
                }
            });
            swatch.setTag(colors[i]);
        }
        return this;
    }

    private GradientDrawable swatchDrawable(int color, boolean selected) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        if (selected) {
            g.setStroke(MiuixUtils.dp(getContext(), 2), Color.WHITE);
        }
        return g;
    }
}
