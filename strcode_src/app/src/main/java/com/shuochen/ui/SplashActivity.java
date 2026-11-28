package com.shuochen.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.ThemeUtil;

/**
 * 启动开屏。
 *
 * Android 12+：系统 SplashScreen 先以同样的背景 + 居中图标即时显示，避免启动白屏；
 *   本页用同一 drawable + 108dp 在同一位置绘制居中图标，系统窗口淡出时无缝衔接，
 *   停留期居中图标持续可见。
 * Android 12 以下：系统以 windowBackground(layer-list) 画出背景 + 居中图标，
 *   本页用同色背景盖住并自绘同样的居中图标，视觉上连续。
 * 本页统一负责：居中图标 + 底部团队 logo + 停留时长。
 *
 * 深浅主题：ThemeUtil.apply 走 AppCompatDelegate，系统 SplashScreen 的 values-night-v31
 *   会随 App 主题切换；本页底部 logo 按 isDarkMode 选黑/白版。
 *
 * 屏幕适配：系统 SplashScreen 居中图标固定 108dp 安全区、密度无关，天然适配平板；
 *   本页居中图标与之一致。底部 logo 用 Motion.isTablet() 区分手机/平板，
 *   分别给出合适的宽度比例与留白，适配各种屏幕尺寸。
 */
public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DURATION_MS = 1300L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean navigated = false;
    private final Runnable goNext = this::goNext;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean dark = ThemeUtil.isDarkMode(this);
        boolean tablet = com.shuochen.util.Motion.isTablet(this);

        // 根容器：全屏，背景与系统启动窗口一致（低版本下 windowBackground 已画居中图标，
        // 这里用同色背景盖住不会露出旧画面）
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.bg));
        setContentView(root);

        float d = getResources().getDisplayMetrics().density;
        int screenWpx = getResources().getDisplayMetrics().widthPixels;
        int screenHpPx = getResources().getDisplayMetrics().heightPixels;

        // 居中图标：与系统 SplashScreen 严格对齐——系统启动窗口把图标固定在 108dp 安全区，
        // 本页用同样的 108dp + 同一 drawable，系统窗口淡出时零跳变。
        // 系统窗口本身按 dp 定义、密度无关，平板无需更大图标（放大反而破坏衔接）。
        // 平板适配体现在下方 logo 的尺寸与留白上。
        ImageView center = new ImageView(this);
        center.setImageResource(dark ? R.drawable.splash_brand_icon_white
                : R.drawable.splash_brand_icon_black);
        center.setAdjustViewBounds(true);
        int centerPx = Math.round(108 * d);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(centerPx, centerPx, Gravity.CENTER);
        root.addView(center, clp);

        // 底部团队 logo：按主题选黑/白。尺寸按屏宽自适应并区分设备：
        //   手机：屏宽 26%，限定 108~150dp；平板：屏宽 18%，限定 140~190dp（平板上过大不协调）。
        // 居中、距底部按屏高比例留白并兼顾手势区。
        ImageView logo = new ImageView(this);
        logo.setImageResource(dark ? R.drawable.splash_logo_dark : R.drawable.splash_logo);
        logo.setAdjustViewBounds(true);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int logoW;
        int bottomMargin;
        if (tablet) {
            logoW = Math.round(Math.max(140f, Math.min(190f, screenWpx / d * 0.18f)) * d);
            bottomMargin = Math.round(Math.max(72f, screenHpPx / d * 0.10f) * d);
        } else {
            logoW = Math.round(Math.max(108f, Math.min(150f, screenWpx / d * 0.26f)) * d);
            bottomMargin = Math.round(Math.max(48f, screenHpPx / d * 0.09f) * d);
        }
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                logoW, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        llp.bottomMargin = bottomMargin;
        root.addView(logo, llp);

        // 点击任意处跳过
        root.setOnClickListener(v -> goNext());

        handler.postDelayed(goNext, SPLASH_DURATION_MS);
    }

    private void goNext() {
        if (navigated) return;
        navigated = true;
        handler.removeCallbacks(goNext);
        startActivity(new Intent(this, ConfigActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    public void onBackPressed() {
        // 开屏不响应返回，避免卡在空白页
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(goNext);
        super.onDestroy();
    }
}
