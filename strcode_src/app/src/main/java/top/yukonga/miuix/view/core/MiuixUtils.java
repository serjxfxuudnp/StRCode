package top.yukonga.miuix.view.core;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/**
 * MiuixView 工具集：dp 换算、圆角 Drawable、胶囊 ripple、色板解析
 */
public final class MiuixUtils {

    private MiuixUtils() {
    }

    public static int dp(Context context, float dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static float dpF(Context context, float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    public static int sp(Context context, float sp) {
        return (int) (sp * context.getResources().getDisplayMetrics().scaledDensity + 0.5f);
    }

    public static GradientDrawable rounded(Context context, int radiusDp, int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dpF(context, radiusDp));
        d.setColor(fill);
        return d;
    }

    public static GradientDrawable roundedWithStroke(Context ctx, int radiusDp, int fill,
                                                     int strokeWidthDp, int strokeColor) {
        GradientDrawable d = rounded(ctx, radiusDp, fill);
        d.setStroke(dp(ctx, strokeWidthDp), strokeColor);
        return d;
    }

    /** 胶囊按压水波纹 Drawable */
    public static RippleDrawable ripple(Context context, int radiusDp, int contentColor, int pressedColor) {
        GradientDrawable content = rounded(context, radiusDp, contentColor);
        GradientDrawable mask = rounded(context, radiusDp, Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(pressedColor), content, mask);
    }

    /** 按压遮罩色：浅色背景用 20% 黑，深色背景用 24% 白 */
    public static int pressMask(int bgColor, boolean dark) {
        if (dark) return Color.argb(40, 255, 255, 255);
        return Color.argb(20, 0, 0, 0);
    }

    /** 粗略判断颜色是否为深色（用于文字反色） */
    public static boolean isDarkColor(int color) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        return lum < 0.5;
    }

    /** 解析 hex（#RRGGBB/#AARRGGBB）或十进制颜色字符串 */
    public static int parseColor(String s) {
        try {
            if (s == null) return Color.TRANSPARENT;
            s = s.trim();
            if (s.startsWith("#")) {
                String hex = s.substring(1);
                if (hex.length() == 6) {
                    return Color.rgb(Integer.parseInt(hex, 16) >> 16 & 0xFF,
                            Integer.parseInt(hex, 16) >> 8 & 0xFF,
                            Integer.parseInt(hex, 16) & 0xFF);
                }
                return (int) Long.parseLong(hex, 16);
            }
            if (s.startsWith("0x") || s.startsWith("0X")) {
                return (int) Long.parseLong(s.substring(2), 16);
            }
            return Color.parseColor(s);
        } catch (Exception e) {
            return Color.TRANSPARENT;
        }
    }

    /** 常用色板（MIUI 系） */
    public static int miBlue() {
        return 0xFF3482FF;
    }

    public static int miGreen() {
        return 0xFF09C948;
    }

    public static int miRed() {
        return 0xFFFF453A;
    }

    public static int miOrange() {
        return 0xFFFF9F0A;
    }

    public static int miPurple() {
        return 0xFFBF5AF2;
    }

    public static int miTeal() {
        return 0xFF64D2FF;
    }
}
