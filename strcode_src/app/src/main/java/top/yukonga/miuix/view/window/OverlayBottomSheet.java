package top.yukonga.miuix.view.window;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import top.yukonga.miuix.view.core.MiuixUtils;

/**
 * Miuix OverlayBottomSheet：底部弹层（内容 + 背景变暗，上滑进入）。
 */
public class OverlayBottomSheet {

    private final LinearLayout sheet;
    private final FrameLayout dimLayer;
    private final ViewGroup root;
    private boolean showing = false;
    private final int sheetHeight;

    public OverlayBottomSheet(ViewGroup root, boolean dark, int heightDp) {
        this.root = root;
        this.sheetHeight = MiuixUtils.dp(root.getContext(), heightDp);

        dimLayer = new FrameLayout(root.getContext());
        dimLayer.setBackgroundColor(Color.argb(96, 0, 0, 0));
        dimLayer.setAlpha(0f);
        dimLayer.setOnClickListener(v -> dismiss());
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(dimLayer, dlp);
        dimLayer.setVisibility(View.GONE);

        sheet = new LinearLayout(root.getContext());
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(MiuixUtils.rounded(root.getContext(), 24,
                dark ? 0xF02B2B2B : 0xF0FFFFFF));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sheetHeight, Gravity.BOTTOM);
        root.addView(sheet, slp);
        sheet.setTranslationY(sheetHeight);
        sheet.setVisibility(View.GONE);
    }

    public LinearLayout getContentView() {
        return sheet;
    }

    public void show() {
        showing = true;
        dimLayer.setVisibility(View.VISIBLE);
        sheet.setVisibility(View.VISIBLE);
        dimLayer.animate().alpha(1f).setDuration(160).start();
        sheet.animate().translationY(0).setDuration(220).start();
    }

    public void dismiss() {
        if (!showing) return;
        showing = false;
        dimLayer.animate().alpha(0f).setDuration(160)
                .withEndAction(() -> dimLayer.setVisibility(View.GONE)).start();
        sheet.animate().translationY(sheetHeight).setDuration(200)
                .withEndAction(() -> sheet.setVisibility(View.GONE)).start();
    }

    public boolean isShowing() {
        return showing;
    }
}
