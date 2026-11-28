package top.yukonga.miuix.view.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Miuix Snackbar：底部轻提示（深色浮层 + 圆角 + 可点击关闭）。
 */
public class Snackbar {

    public static void show(FrameLayout root, CharSequence text, boolean dark, int durationMs) {
        final View snack = createView(root.getContext(), text, dark);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, MiuixUtils.dp(root.getContext(), 52),
                Gravity.BOTTOM);
        lp.leftMargin = MiuixUtils.dp(root.getContext(), 12);
        lp.rightMargin = MiuixUtils.dp(root.getContext(), 12);
        lp.bottomMargin = MiuixUtils.dp(root.getContext(), 12);
        snack.setAlpha(0f);
        root.addView(snack, lp);
        snack.setTranslationY(MiuixUtils.dp(root.getContext(), 60));
        snack.animate().alpha(1f).translationY(0).setDuration(200).start();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            snack.animate().alpha(0f).translationY(MiuixUtils.dp(root.getContext(), 60))
                    .setDuration(200).withEndAction(() -> root.removeView(snack)).start();
        }, durationMs);
    }

    private static View createView(Context ctx, CharSequence text, boolean dark) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(dark ? 0xE6FFFFFF : Color.WHITE);
        tv.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        tv.setPadding(MiuixUtils.dp(ctx, 16), 0, MiuixUtils.dp(ctx, 40), 0);
        tv.setBackground(MiuixUtils.rounded(ctx, 14, dark ? 0xF02E2E2E : 0xF0222222));
        MiuixText.disableTouchFeedback(tv);
        return tv;
    }
}
