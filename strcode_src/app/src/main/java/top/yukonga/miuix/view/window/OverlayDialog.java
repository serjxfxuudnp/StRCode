package top.yukonga.miuix.view.window;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import top.yukonga.miuix.view.core.Component;
import top.yukonga.miuix.view.core.MiuixText;
import top.yukonga.miuix.view.core.MiuixUtils;

/**
 * Miuix OverlayDialog：居中对话框（标题 + 内容 + 确定/取消按钮组）。
 */
public class OverlayDialog extends Overlay {

    public interface Callback {
        void onConfirm();
        void onDismiss();
    }

    private CharSequence title;
    private CharSequence message;
    private CharSequence confirmText = "好";
    private CharSequence cancelText = "取消";
    private Callback callback;

    public OverlayDialog(Context context) {
        super(context);
        setSize(300, 200);
    }

    public OverlayDialog title(CharSequence t) {
        this.title = t;
        return this;
    }

    public OverlayDialog message(CharSequence m) {
        this.message = m;
        return this;
    }

    public OverlayDialog confirmText(CharSequence c) {
        this.confirmText = c;
        return this;
    }

    public void setCallback(Callback cb) {
        this.callback = cb;
    }

    @Override
    protected View buildContentView() {
        boolean dark = false;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(MiuixUtils.rounded(context, 20, dark ? 0xF02B2B2B : 0xF0FFFFFF));
        panel.setPadding(MiuixUtils.dp(context, 22), MiuixUtils.dp(context, 18),
                MiuixUtils.dp(context, 22), MiuixUtils.dp(context, 12));

        if (title != null) {
            TextView tv = MiuixText.create(context, title, 18, dark ? 0xE6FFFFFF : 0xCC000000, true);
            panel.addView(tv);
        }
        if (message != null) {
            TextView mv = MiuixText.create(context, message, 14, dark ? 0x99FFFFFF : 0x66000000, false);
            mv.setPadding(0, MiuixUtils.dp(context, 8), 0, MiuixUtils.dp(context, 12));
            panel.addView(mv);
        }

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        TextView cancel = MiuixText.create(context, cancelText, 16, 0xFF3482FF, true);
        cancel.setPadding(MiuixUtils.dp(context, 16), MiuixUtils.dp(context, 8),
                MiuixUtils.dp(context, 8), MiuixUtils.dp(context, 8));
        cancel.setOnClickListener(v -> {
            dismiss();
            if (callback != null) callback.onDismiss();
        });
        TextView confirm = MiuixText.create(context, confirmText, 16, 0xFF3482FF, true);
        confirm.setPadding(MiuixUtils.dp(context, 8), MiuixUtils.dp(context, 8),
                MiuixUtils.dp(context, 16), MiuixUtils.dp(context, 8));
        confirm.setOnClickListener(v -> {
            dismiss();
            if (callback != null) callback.onConfirm();
        });
        LinearLayout.LayoutParams w = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actions.addView(cancel, w);
        actions.addView(confirm, w);
        panel.addView(actions, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return panel;
    }
}
