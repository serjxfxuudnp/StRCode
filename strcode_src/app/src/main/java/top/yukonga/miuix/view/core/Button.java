package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.Interpolator;
import android.view.animation.ScaleAnimation;
import android.widget.TextView;
import top.yukonga.miuix.view.animation.MiuixEasing;

/**
 * Miuix Button：胶囊按钮。
 * - 主按钮：主色背景 + 白字；次按钮：次级容器背景 + 字色
 * - 按压缩放 0.96 + ripple 按压反馈，抬升 FolME 弹回
 */
public class Button extends Component {

    public static final int STYLE_PRIMARY = 0;
    public static final int STYLE_SECONDARY = 1;
    public static final int STYLE_TEXT = 2;
    public static final int TYPE_VERIFIED = 0;
    public static final int TYPE_DANGEROUS = 1;

    private TextView label;
    private int style = STYLE_PRIMARY;

    public Button(Context context) {
        this(context, null);
    }

    public Button(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Button(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
        setFocusable(true);
    }

    /** 初始化按钮：文本 + 样式（primary/secondary/text）+ 主题（0 亮 / 1 暗） */
    public Button init(CharSequence text, int miuixStyle, int scheme) {
        this.style = miuixStyle;
        boolean dark = scheme == 1;
        int fg = Color.WHITE;
        int bg;
        if (style == STYLE_PRIMARY) {
            bg = 0xFF3482FF;
        } else {
            bg = dark ? 0xFF3A3A3A : 0xFFF0F0F0;
            fg = dark ? 0xFFD9D9D9 : 0xFF303030;
        }
        label = MiuixText.create(getContext(), text, 15, fg, true);
        label.setGravity(Gravity.CENTER);
        addView(label, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        if (style == STYLE_TEXT) {
            setMiuixBackground(8, Color.TRANSPARENT, true);
            label.setTextColor(0xFF3482FF);
        } else {
            setMiuixBackground(48, bg, MiuixUtils.pressMask(bg, dark));
        }
        return this;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return super.onTouchEvent(event);
        int act = event.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            animateScale(0.96f, 60, null);
        } else if (act == MotionEvent.ACTION_UP) {
            animateScale(1f, 160, MiuixEasing.overshootSmall());
        } else if (act == MotionEvent.ACTION_CANCEL) {
            animateScale(1f, 120, null);
        }
        return super.onTouchEvent(event);
    }

    private void animateScale(float to, long dur, Interpolator interp) {
        float from = to == 1f ? 0.98f : 1f;
        ScaleAnimation a = new ScaleAnimation(from, to, from, to,
                ScaleAnimation.RELATIVE_TO_SELF, 0.5f, ScaleAnimation.RELATIVE_TO_SELF, 0.5f);
        a.setDuration(dur);
        a.setFillAfter(true);
        if (interp != null) a.setInterpolator(interp);
        clearAnimation();
        startAnimation(a);
    }

    public void setLabel(CharSequence text) {
        if (label != null) label.setText(text);
    }

    public TextView getLabel() {
        return label;
    }

    public void setMiuixEnabled(boolean enabled) {
        setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.45f);
    }

    /** 弹窗底部 action 按钮构造（宽度铺满，文字型） */
    public static Button makeDialogAction(Context ctx, int type, CharSequence text, boolean dark) {
        Button b = new Button(ctx);
        b.style = STYLE_TEXT;
        b.label = MiuixText.create(ctx, text, 15, type == TYPE_DANGEROUS
                ? (dark ? 0xFFF0715C : 0xFFE94634)
                : 0xFF3482FF, true);
        b.label.setGravity(Gravity.CENTER);
        b.addView(b.label, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        b.setMiuixBackground(0, Color.TRANSPARENT, true);
        b.setClickable(true);
        return b;
    }
}
