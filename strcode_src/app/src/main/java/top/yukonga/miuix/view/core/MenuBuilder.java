package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

/**
 * Miuix MenuBuilder：从任意锚点弹出胶囊菜单 PopupWindow。
 * 支持：多个单项、图标/危险项、分隔线、弹入缩放动画、超高滚动、自动上下翻转。
 */
public final class MenuBuilder {

    private MenuBuilder() {
    }

    public static void show(View anchor, Menu menu, boolean dark) {
        final Context ctx = anchor.getContext();
        final int itemHeightDp = 52;

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(dark ? 0xF02B2B2B : 0xF0FFFFFF);
        final LinearLayout itemsBox = new LinearLayout(ctx);
        itemsBox.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < menu.size(); i++) {
            final MenuItem item = menu.getItems().get(i);
            DropdownMenuItem row = new DropdownMenuItem(ctx);
            row.init(item, dark);
            if (i > 0) {
                View divider = new View(ctx);
                divider.setBackgroundColor(dark ? 0x14FFFFFF : 0x0A000000);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1);
                dlp.leftMargin = MiuixUtils.dp(ctx, 52);
                itemsBox.addView(divider, dlp);
            }
            itemsBox.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, MiuixUtils.dp(ctx, itemHeightDp)));
        }

        int contentH = MiuixUtils.dp(ctx, itemHeightDp * menu.size() + 12);
        int maxH = MiuixUtils.dp(ctx, 380);
        int finalH = Math.min(contentH, maxH);
        boolean scrollable = contentH > maxH;

        if (scrollable) {
            ScrollView scroll = new ScrollView(ctx);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(itemsBox, new ScrollView.LayoutParams(
                    ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
            content.addView(scroll, new LinearLayout.LayoutParams(
                    MiuixUtils.dp(ctx, 220), finalH));
        } else {
            content.addView(itemsBox, new LinearLayout.LayoutParams(
                    MiuixUtils.dp(ctx, 220), LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        final PopupWindow[] popupRef = new PopupWindow[1];
        final PopupWindow popup = new PopupWindow(content, MiuixUtils.dp(ctx, 220), finalH, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(MiuixUtils.dp(ctx, 12));
        popup.setAnimationStyle(android.R.style.Animation_Dialog);

        for (int i = 0; i < itemsBox.getChildCount(); i++) {
            if (itemsBox.getChildAt(i) instanceof DropdownMenuItem) {
                final MenuItem item = menu.getItems().get(i);
                itemsBox.getChildAt(i).setOnClickListener(v -> {
                    popup.dismiss();
                    if (item.getOnClick() != null) item.getOnClick().run();
                });
            }
        }

        anchor.post(() -> {
            int[] loc = new int[2];
            anchor.getLocationInWindow(loc);
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            Point p = new Point();
            wm.getDefaultDisplay().getSize(p);
            int screenH = p.y;
            int yBelow = loc[1] + anchor.getHeight() + 6;
            int yAbove = Math.max(loc[1] - finalH - 6, 0);
            int y = (yBelow + finalH < screenH) ? yBelow : yAbove;
            popup.showAtLocation(anchor, Gravity.TOP | Gravity.START, loc[0], y);
            View cv = popup.getContentView();
            cv.setAlpha(0f);
            cv.setScaleX(0.88f);
            cv.setScaleY(0.88f);
            cv.setPivotX(0f);
            cv.setPivotY(0f);
            cv.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        });
    }
}
