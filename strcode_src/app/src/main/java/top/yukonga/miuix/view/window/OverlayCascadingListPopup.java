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
import java.util.List;
import top.yukonga.miuix.view.core.MiuixUtils;

/**
 * Miuix OverlayCascadingListPopup：级联列表弹窗（本次实现为多列级联简版：
 * 传入多层级 List<String[]>，点击当前层弹出/刷新下一层）。
 */
public class OverlayCascadingListPopup {

    public interface OnItemClick {
        void onClick(int level, int index, String value);
    }

    private final Context context;
    private final boolean dark;
    private PopupWindow popup;

    public OverlayCascadingListPopup(Context context, boolean dark) {
        this.context = context;
        this.dark = dark;
    }

    /**
     * 简单级联：levels[0] 为主列，点击某一项后在其右侧弹出子列 levels[1]，以此类推。
     * 每一层为 string 数组。
     */
    public void show(View anchor, List<String[]> levels, OnItemClick listener) {
        showLevel(anchor, levels, 0, listener, null);
    }

    private void showLevel(View anchor, final List<String[]> levels, final int level, final OnItemClick listener,
                           final PopupWindow[] parentHolder) {
        if (level >= levels.size()) return;
        String[] items = levels.get(level);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(MiuixUtils.rounded(context, 12, dark ? 0xF02B2B2B : 0xF0FFFFFF));
        content.setPadding(MiuixUtils.dp(context, 4), MiuixUtils.dp(context, 6),
                MiuixUtils.dp(context, 4), MiuixUtils.dp(context, 6));

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView tv = new TextView(context);
            tv.setText(items[i]);
            tv.setTextSize(14);
            tv.setTextColor(dark ? 0xE6FFFFFF : 0xCC000000);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setPadding(MiuixUtils.dp(context, 12), 0, MiuixUtils.dp(context, 12), 0);
            tv.setBackground(MiuixUtils.ripple(context, 8, Color.TRANSPARENT,
                    MiuixUtils.pressMask(dark ? 0xFF2B2B2B : 0xFFFFFFFF, dark)));
            tv.setOnClickListener(v -> {
                boolean hasChild = level + 1 < levels.size();
                if (hasChild) {
                    showLevel(anchor, levels, level + 1, listener, new PopupWindow[]{popup});
                } else {
                    if (popup != null) popup.dismiss();
                    if (listener != null) listener.onClick(level, idx, items[idx]);
                }
            });
            tv.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, MiuixUtils.dp(context, 44)));
            box.addView(tv);
        }

        int maxH = MiuixUtils.dp(context, 300);
        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(box, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        content.addView(scroll, new LinearLayout.LayoutParams(
                MiuixUtils.dp(context, 170), LinearLayout.LayoutParams.WRAP_CONTENT));

        final PopupWindow newPopup = new PopupWindow(content, MiuixUtils.dp(context, 170), maxH, true);
        newPopup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        newPopup.setOutsideTouchable(true);
        newPopup.setElevation(MiuixUtils.dp(context, 10));
        newPopup.setAnimationStyle(android.R.style.Animation_Dialog);
        final PopupWindow prev = popup;
        popup = newPopup;

        anchor.post(() -> {
            if (level == 0) {
                int[] loc = new int[2];
                anchor.getLocationInWindow(loc);
                newPopup.showAtLocation(anchor, Gravity.TOP | Gravity.START,
                        loc[0], loc[1] + anchor.getHeight() + 4);
            } else {
                if (prev != null) {
                    View pv = prev.getContentView();
                    int w = pv.getWidth();
                    int[] loc = new int[2];
                    pv.getLocationInWindow(loc);
                    newPopup.showAtLocation(anchor, Gravity.TOP | Gravity.START,
                            loc[0] + w + 6, loc[1]);
                }
            }
            View cv = newPopup.getContentView();
            cv.setAlpha(0f);
            cv.setScaleX(0.94f);
            cv.setScaleY(0.94f);
            cv.setPivotX(0f);
            cv.setPivotY(0f);
            cv.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start();
        });
    }

    public void dismiss() {
        if (popup != null) popup.dismiss();
    }
}
