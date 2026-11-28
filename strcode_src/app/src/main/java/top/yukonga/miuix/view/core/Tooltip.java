package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.PopupWindow;
import android.widget.TextView;

/**
 * Miuix Tooltip：轻量气泡提示（点击/长按目标锚点显示）。
 */
public class Tooltip {

    public static final int POSITION_ABOVE = 0;
    public static final int POSITION_BELOW = 1;

    public static void show(View anchor, CharSequence text, boolean dark, int position) {
        Context ctx = anchor.getContext();
        TextView tv = MiuixText.create(ctx, text, 13, dark ? 0xE6FFFFFF : Color.WHITE, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(MiuixUtils.dp(ctx, 12), MiuixUtils.dp(ctx, 6), MiuixUtils.dp(ctx, 12), MiuixUtils.dp(ctx, 6));
        GradientDrawable bg = MiuixUtils.rounded(ctx, 10, dark ? 0xF02E2E2E : 0xF0222222);
        tv.setBackground(bg);
        final PopupWindow popup = new PopupWindow(tv, MiuixUtils.dp(ctx, 150), MiuixUtils.dp(ctx, 42), true);
        popup.setTouchable(true);
        popup.setOutsideTouchable(false);
        popup.setAnimationStyle(android.R.style.Animation_Toast);
        anchor.post(() -> {
            int[] loc = new int[2];
            anchor.getLocationOnScreen(loc);
            int x = loc[0] + anchor.getWidth() / 2 - popup.getWidth() / 2 + 10;
            int y = position == POSITION_ABOVE ? loc[1] - popup.getHeight() - 12 : loc[1] + anchor.getHeight() + 8;
            popup.showAtLocation(anchor, Gravity.TOP | Gravity.START, x, y);
            tv.postDelayed(popup::dismiss, 2200);
        });
    }

    public static void attach(View anchor, CharSequence text, boolean dark) {
        anchor.setOnLongClickListener(v -> {
            show(anchor, text, dark, POSITION_ABOVE);
            return true;
        });
    }
}
