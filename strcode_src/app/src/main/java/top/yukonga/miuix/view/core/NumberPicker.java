package top.yukonga.miuix.view.core;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.EditText;
import android.graphics.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Miuix NumberPicker：数字选择器（+/- 按钮 + 数值显示）。
 */
public class NumberPicker extends Component {

    public interface OnValueChangeListener {
        void onValueChanged(int value);
    }

    private int min = 0, max = 100, value = 0;
    private boolean dark = false;
    private TextView valueView;
    private OnValueChangeListener listener;

    public NumberPicker(Context context) {
        this(context, null);
    }

    public NumberPicker(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NumberPicker(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public NumberPicker init(boolean darkMode, int min, int max, int value, OnValueChangeListener l) {
        this.dark = darkMode;
        this.min = min;
        this.max = max;
        this.value = value;
        this.listener = l;

        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, MiuixUtils.dp(getContext(), 44));
        addView(row, lp);

        android.widget.Button minus = stepper("−");
        android.widget.Button plus = stepper("+");
        minus.setOnClickListener(v -> setValue(this.value - 1));
        plus.setOnClickListener(v -> setValue(this.value + 1));

        valueView = new TextView(getContext());
        valueView.setTextSize(16);
        valueView.setGravity(Gravity.CENTER);
        valueView.setTextColor(dark ? 0xE6FFFFFF : 0xCC000000);
        valueView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);

        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        row.addView(minus, new LinearLayout.LayoutParams(MiuixUtils.dp(getContext(), 48), LinearLayout.LayoutParams.MATCH_PARENT));
        row.addView(valueView, vlp);
        row.addView(plus, new LinearLayout.LayoutParams(MiuixUtils.dp(getContext(), 48), LinearLayout.LayoutParams.MATCH_PARENT));

        updateView();
        return this;
    }

    private android.widget.Button stepper(String text) {
        android.widget.Button b = new android.widget.Button(getContext());
        b.setText(text);
        b.setTextSize(18);
        b.setTextColor(0xFF3482FF);
        b.setBackground(MiuixUtils.ripple(getContext(), 12,
                Color.TRANSPARENT, MiuixUtils.pressMask(dark ? 0xFF2B2B2B : 0xFFFFFFFF, dark)));
        return b;
    }

    public void setValue(int v) {
        int nv = Math.max(min, Math.min(max, v));
        if (nv == value) return;
        this.value = nv;
        updateView();
        if (listener != null) listener.onValueChanged(nv);
    }

    public int getValue() {
        return value;
    }

    private void updateView() {
        valueView.setText(String.valueOf(value));
    }

    public static NumberPicker make(Context ctx, boolean dark, int min, int max, int value, OnValueChangeListener l) {
        NumberPicker p = new NumberPicker(ctx);
        p.init(dark, min, max, value, l);
        return p;
    }
}
