package com.shuochen.ui;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.Motion;
import com.shuochen.util.T;
import com.shuochen.util.ToastUtil;

/**
 * 关于页：品牌信息 + 功能列表。
 * 外观采用低饱和「生命感」极光风格：动态流动光斑背景、图标光晕呼吸与浮动、
 * 内容交错淡入。仅视觉表现，不含任何新功能入口。
 * 手机端全屏、平板端由 MainActivity 弹真 Dialog 复用 buildView()（见 buildDialog）。
 */
public class AboutActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private static final String OFFICIAL_URL = "https://strcode.stryinl.xyz";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        AboutActivity p = new AboutActivity();
        p.ctx = host;
        p.closeAction = onClose;
        return p.buildView();
    }

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    public View buildView() {
        final boolean dark = isDarkMode();

        // 外壳：极光背景层 + 可滚动内容层（背景固定不随内容滚动，贴近系统关于页观感）
        FrameLayout shell = new FrameLayout(ctx);
        shell.addView(new AuroraView(ctx, dark),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(28));
        sv.addView(root);
        shell.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部标题栏
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));

        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> closeAction.run());
        header.addView(back);

        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, "settings_qqgroup"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 品牌信息区（居中）
        LinearLayout brand = new LinearLayout(ctx);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setGravity(Gravity.CENTER_HORIZONTAL);
        brand.setPadding(0, dp(30), 0, dp(30));
        root.addView(brand);

        // 应用图标 + 背后光晕（光晕呼吸、图标浮动）
        FrameLayout iconWrap = new FrameLayout(ctx);
        View glow = new View(ctx);
        GradientDrawable glowBg = new GradientDrawable();
        glowBg.setShape(GradientDrawable.OVAL);
        glowBg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowBg.setColors(dark
                ? new int[]{0x66A685FF, 0x006FA0FF}
                : new int[]{0x7A8B66FF, 0x004A7DFF});
        glowBg.setGradientRadius(dp(78));
        glow.setBackground(glowBg);
        iconWrap.addView(glow, new FrameLayout.LayoutParams(dp(150), dp(150), Gravity.CENTER));

        ImageView appIcon = new ImageView(ctx);
        try {
            // 自适应图标(AdaptiveIconDrawable)在 ShapeableImageView 下圆角不生效，这里渲染成位图再裁圆角
            android.graphics.drawable.Drawable d = ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher);
            if (d != null) {
                int iconPx = dp(96);
                android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(iconPx, iconPx, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
                d.setBounds(0, 0, iconPx, iconPx);
                d.draw(cv);
                androidx.core.graphics.drawable.RoundedBitmapDrawable rbd =
                        androidx.core.graphics.drawable.RoundedBitmapDrawableFactory.create(ctx.getResources(), bmp);
                rbd.setCornerRadius(dp(24));
                appIcon.setImageDrawable(rbd);
            }
        } catch (Throwable ignored) {
            appIcon.setImageResource(android.R.drawable.sym_def_app_icon);
        }
        iconWrap.addView(appIcon, new FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER));
        brand.addView(iconWrap, new LinearLayout.LayoutParams(dp(150), dp(150)));

        attachIconAnimations(iconWrap, glow, appIcon);

        TextView appName = new TextView(ctx);
        appName.setText(com.shuochen.util.BrandFont.stylize(ctx, T.get(ctx, "app_name")));
        appName.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        appName.setTextSize(20);
        appName.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams alnp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alnp.topMargin = dp(10);
        brand.addView(appName, alnp);
        // 品牌名蓝紫渐变
        final int[] grad = dark
                ? new int[]{0xFF6FA0FF, 0xFFA685FF}
                : new int[]{0xFF4A7DFF, 0xFF8B66FF};
        appName.post(() -> {
            Paint p = appName.getPaint();
            float w = appName.getWidth();
            if (w <= 0) w = p.measureText(appName.getText().toString());
            p.setShader(new LinearGradient(0, 0, w, 0, grad[0], grad[1], Shader.TileMode.CLAMP));
            appName.invalidate();
        });

        TextView slogan = new TextView(ctx);
        slogan.setText(T.get(ctx, "about_slogan"));
        slogan.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        slogan.setTextSize(13);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(6);
        brand.addView(slogan, slp);

        TextView version = new TextView(ctx);
        version.setText(T.fmt(ctx, "about_version_fmt", currentVersion()));
        version.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        version.setTextSize(12);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(10);
        brand.addView(version, vlp);

        // 功能列表卡片（玻璃质感：大圆角 + 半透明白 + 微光描边）
        LinearLayout listCard = new LinearLayout(ctx);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(28));
        cardBg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        cardBg.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        listCard.setBackground(cardBg);
        root.addView(listCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout listBody = new LinearLayout(ctx);
        listBody.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(listBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        listBody.addView(clickableRow(T.get(ctx, "about_download"), () -> openUrl(OFFICIAL_URL)));
        listBody.addView(divider());
        listBody.addView(clickableRow(T.get(ctx, "about_official"), () -> openUrl(OFFICIAL_URL)));
        listBody.addView(divider());
        listBody.addView(infoRow(T.get(ctx, "about_room"), T.get(ctx, "settings_qqgroup_val")));
        listBody.addView(divider());
        listBody.addView(infoRow(T.get(ctx, "about_creator"), T.get(ctx, "about_author_qq_val")));
        listBody.addView(divider());
        listBody.addView(clickableRow(T.get(ctx, "about_privacy"), () ->
                openDeepPage(PrivacyActivity.class)));

        // 交错淡入入场：标题 → 品牌 → 列表卡片
        playIntro(shell, header, brand, listCard);

        return shell;
    }

    /** 图标光晕呼吸 + 图标轻微浮动；随 View 的 attach/detach 自动启停，弹窗关闭即释放 */
    private void attachIconAnimations(final View anchor, View glow, View icon) {
        ObjectAnimator glowX = ObjectAnimator.ofFloat(glow, View.SCALE_X, 0.82f, 1.14f);
        ObjectAnimator glowY = ObjectAnimator.ofFloat(glow, View.SCALE_Y, 0.82f, 1.14f);
        ObjectAnimator glowA = ObjectAnimator.ofFloat(glow, View.ALPHA, 0.5f, 1f);
        final ObjectAnimator[] glowAnims = {glowX, glowY, glowA};
        for (ObjectAnimator a : glowAnims) {
            a.setDuration(2400);
            a.setRepeatCount(ObjectAnimator.INFINITE);
            a.setRepeatMode(ObjectAnimator.REVERSE);
        }

        final ObjectAnimator floatAnim = ObjectAnimator.ofFloat(icon, View.TRANSLATION_Y, 0f, -dp(7), 0f);
        floatAnim.setDuration(3800);
        floatAnim.setRepeatCount(ObjectAnimator.INFINITE);
        floatAnim.setRepeatMode(ObjectAnimator.REVERSE);

        anchor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                for (ObjectAnimator a : glowAnims) a.start();
                floatAnim.start();
            }
            @Override public void onViewDetachedFromWindow(View v) {
                for (ObjectAnimator a : glowAnims) a.cancel();
                floatAnim.cancel();
            }
        });
    }

    /** 内容交错淡入上滑（一次性动画） */
    private void playIntro(final View shell, final View... seq) {
        shell.post(() -> {
            for (int i = 0; i < seq.length; i++) {
                View v = seq[i];
                v.setAlpha(0f);
                v.setTranslationY(dp(26));
                v.animate().alpha(1f).translationY(0f)
                        .setDuration(520)
                        .setStartDelay(60L + i * 130L)
                        .setInterpolator(Motion.EASE_OUT)
                        .start();
            }
        });
    }

    /** 动态极光背景：低饱和彩色光斑缓慢流动，仿系统「生命感」美学。
     *  用低速定时 invalidate 驱动，开销低；attach/detach 自动启停。 */
    static class AuroraView extends View {
        private final boolean dark;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        private float phase = 0f;
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                phase = (phase + 0.0035f) % 1f;
                invalidate();
                handler.postDelayed(this, 60);
            }
        };

        AuroraView(android.content.Context c, boolean dark) {
            super(c);
            this.dark = dark;
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            c.drawColor(dark ? 0xFF100E1A : 0xFFF5EEFC);
            float r = Math.max(w, h) * 0.62f;
            blob(c,
                    w * (0.22f + 0.06f * (float) Math.sin(phase * 6.283f)),
                    h * (0.18f + 0.05f * (float) Math.cos(phase * 5.0f)),
                    r, dark ? 0xFF3F6FA0 : 0xFFC9A8FF);
            blob(c,
                    w * (0.82f + 0.05f * (float) Math.cos(phase * 5.3f)),
                    h * (0.34f + 0.06f * (float) Math.sin(phase * 4.1f)),
                    r * 0.92f, dark ? 0xFF6E305C : 0xFFFFB3D9);
            blob(c,
                    w * (0.55f + 0.08f * (float) Math.sin(phase * 3.7f + 1.2f)),
                    h * (0.86f + 0.05f * (float) Math.cos(phase * 4.7f)),
                    r * 0.9f, dark ? 0xFF263E72 : 0xFFA9C8FF);
        }

        private void blob(Canvas c, float x, float y, float r, int argb) {
            RadialGradient g = new RadialGradient(x, y, r, argb, argb & 0x00FFFFFF, Shader.TileMode.CLAMP);
            paint.setShader(g);
            c.drawCircle(x, y, r, paint);
            paint.setShader(null);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            handler.removeCallbacks(tick);
            handler.post(tick);
        }

        @Override protected void onDetachedFromWindow() {
            handler.removeCallbacks(tick);
            super.onDetachedFromWindow();
        }
    }

    /** 打开内置深层页面：手机端全屏 Activity，平板弹窗模式下由宿主再弹真 Dialog */
    private void openDeepPage(Class<?> target) {
        Intent i = new Intent(ctx, target);
        if (ctx != this && ctx instanceof MainActivity) {
            ((MainActivity) ctx).showDeepPageDialog(i, null);
        } else {
            ctx.startActivity(i);
        }
    }

    /** 用系统浏览器打开链接 */
    private void openUrl(String url) {
        try {
            ctx.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable e) {
            ToastUtil.show(ctx, "about_open_fail");
        }
    }

    /** 列表可点击行：标题 + 右侧箭头（不带头像图标） */
    private View clickableRow(String text, Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        tv.setTextSize(15);
        tv.setPadding(0, 0, dp(12), 0);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(ctx);
        arrow.setText(">");
        arrow.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        arrow.setTextSize(16);
        row.addView(arrow);

        // 关于页按钮不加按压缩放动画，点击行为保持不变
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    /** 信息展示行：左标签 + 右值（不可点击） */
    private View infoRow(String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        l.setTextSize(15);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        v.setTextSize(14);
        row.addView(v);
        return row;
    }

    private View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(ContextCompat.getColor(ctx, R.color.border));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    private String currentVersion() {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private boolean isDarkMode() {
        return com.shuochen.util.ThemeUtil.isDarkMode(ctx);
    }
}
