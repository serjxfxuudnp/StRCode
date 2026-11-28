package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Miuix Text：文字工厂，对齐 miuix Text 组件（标题/摘要/默认字号与颜色）。
 */
public final class MiuixText {

    private MiuixText() {
    }

    /** 默认正文 16sp */
    public static TextView create(Context context, CharSequence text) {
        return create(context, text, 16, 0, false);
    }

    public static TextView create(Context context, CharSequence text, float sizeSp,  int color, boolean bold) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setIncludeFontPadding(true);
        tv.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return tv;
    }

    /** 标题（Dialog / TopAppBar 默认）：18sp 粗体 */
    public static TextView title(Context context, CharSequence text,  int color) {
        return create(context, text, 18, color, true);
    }

    /** 摘要 / 副标题：13sp 次级色 */
    public static TextView summary(Context context, CharSequence text,  int color) {
        return create(context, text, 13, color, false);
    }

    /** 按钮文字：15sp medium */
    public static TextView button(Context context, CharSequence text,  int color) {
        TextView tv = create(context, text, 15, color, true);
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    /** 别名：默认 13sp 灰色正文（对齐弹窗辅助文字） */
    public static TextView text(Context context, CharSequence text, float sizeSp, int color, boolean bold) {
        return create(context, text, sizeSp, color, bold);
    }

    /** 关闭默认点击反馈（用于不需要按压反馈的静态文字） */
    public static void disableTouchFeedback(TextView tv) {
        tv.setClickable(false);
        tv.setFocusable(false);
        tv.setBackground(null);
    }
}
