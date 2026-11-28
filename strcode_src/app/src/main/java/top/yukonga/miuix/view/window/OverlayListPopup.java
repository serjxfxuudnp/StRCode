package top.yukonga.miuix.view.window;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import top.yukonga.miuix.view.core.MiuixUtils;

/**
 * Miuix OverlayListPopup：锚点附着的选项列表弹窗（下拉选择）。
 */
public class OverlayListPopup {

    public interface OnItemClickListener {
        void onItemClick(int index, String value);
    }

    private final Context context;
    private PopupWindow popup;
    private final int itemH = 48;
    private int selected = -1;
    private boolean dark = false;

    public OverlayListPopup(Context context, boolean dark) {
        this.context = context;
        this.dark = dark;
    }

    public void show(View anchor, String[] items, int selectedIndex, OnItemClickListener listener) {
        this.selected = selectedIndex;
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(MiuixUtils.rounded(context, 14, dark ? 0xF02B2B2B : 0xF0FFFFFF));
        content.setPadding(MiuixUtils.dp(context, 4), MiuixUtils.dp(context, 8),
                MiuixUtils.dp(context, 4), MiuixUtils.dp(context, 8));

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView tv = new TextView(context);
            tv.setText(items[i]);
            tv.setTextSize(15);
            boolean sel = i == selectedIndex;
            tv.setTextColor(sel ? 0xFF3482FF : (dark ? 0xE6FFFFFF : 0xCC000000));
            tv.setTypeface(tv.getTypeface(), sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setPadding(MiuixUtils.dp(context, 14), 0, MiuixUtils.dp(context, 14), 0);
            tv.setBackground(MiuixUtils.ripple(context, 10, Color.TRANSPARENT,
                    MiuixUtils.pressMask(dark ? 0xFF2B2B2B : 0xFFFFFFFF, dark)));
            tv.setOnClickListener(v -> {
                dismiss();
                if (listener != null) listener.onItemClick(idx, items[idx]);
            });
            tv.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, MiuixUtils.dp(context, itemH)));
            box.addView(tv);
        }

        int maxH = MiuixUtils.dp(context, 320);
        int totalH = Math.min(items.length * MiuixUtils.dp(context, itemH), maxH);
        if (items.length * MiuixUtils.dp(context, itemH) > maxH) {
            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(box, new ScrollView.LayoutParams(
                    ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
            content.addView(scroll, new LinearLayout.LayoutParams(
                    MiuixUtils.dp(context, 220), maxH));
        } else {
            content.addView(box, new LinearLayout.LayoutParams(
                    MiuixUtils.dp(context, 220), LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        popup = new PopupWindow(content, MiuixUtils.dp(context, 220), totalH, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(MiuixUtils.dp(context, 10));
        popup.setAnimationStyle(android.R.style.Animation_Dialog);

        anchor.post(() -> {
            int[] loc = new int[2];
            anchor.getLocationInWindow(loc);
            android.graphics.Point p = new android.graphics.Point();
            popup.showAtLocation(anchor, Gravity.TOP | Gravity.START, loc[0], loc[1] + anchor.getHeight() + 4);
            View cv = popup.getContentView();
            cv.setAlpha(0f);
            cv.setScaleX(0.92f);
            cv.setScaleY(0.92f);
            cv.setPivotX(0f);
            cv.setPivotY(0f);
            cv.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        });
    }

    public void dismiss() {
        if (popup != null) popup.dismiss();
    }

    public boolean isShowing() {
        return popup != null && popup.isShowing();
    }

}
