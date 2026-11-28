package com.shuochen.util;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.widget.ImageView;

import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import com.shuochen.R;

/** AI 默认头像：图标位图内置于 APK（assets/img），加载后裁剪为圆形 */
public final class Avatar {
    /** 内置图标名（对应 assets/img/ai_avatar.png） */
    public static final String ICON = "ai_avatar";
    /** 用户默认头像（对应 assets/img/user_avatar.png） */
    public static final String USER_ICON = "user_avatar";

    private Avatar() {}

    public static void circle(final ImageView iv) {
        if (iv == null) return;
        iv.setTag(R.id.remote_icon, ICON);
        Bitmap hit = RemoteAssets.get().cached(ICON);
        if (hit != null) { apply(iv, hit); return; }
        iv.setImageResource(R.drawable.icon_bg);   // 圆形占位，加载完成后替换
        RemoteAssets.get().bitmap(iv.getContext(), ICON, bmp -> {
            if (bmp == null || !ICON.equals(iv.getTag(R.id.remote_icon))) return;
            apply(iv, bmp);
        });
    }

    /** 用户默认头像：从内置 user_avatar.png 读取后按当前主题染色，再裁剪为圆形 */
    public static void circleUser(final ImageView iv) {
        if (iv == null) return;
        iv.setTag(R.id.remote_icon, USER_ICON);
        Bitmap hit = RemoteAssets.get().cached(USER_ICON);
        if (hit != null) { apply(iv, tintUser(hit, iv.getContext())); return; }
        iv.setImageResource(R.drawable.icon_bg);   // 圆形占位，加载完成后替换
        RemoteAssets.get().bitmap(iv.getContext(), USER_ICON, bmp -> {
            if (bmp == null || !USER_ICON.equals(iv.getTag(R.id.remote_icon))) return;
            apply(iv, tintUser(bmp, iv.getContext()));
        });
    }

    /**
     * 把纯白剪影的用户头像按当前主题染色：浅色主题近黑、深色主题近白。
     * 只染本次显示用的临时位图，不改动缓存里的原图，主题切换后重绘会取到新主题色。
     */
    private static Bitmap tintUser(Bitmap src, Context ctx) {
        if (src == null) return null;
        try {
            int color = androidx.core.content.ContextCompat.getColor(ctx, R.color.nav_icon_tint);
            Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(src, 0, 0, paint);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    /** 把位图裁剪为圆形后显示 */
    public static void apply(ImageView iv, Bitmap bmp) {
        if (iv == null || bmp == null) return;
        try {
            Resources res = iv.getResources();
            RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(res, bmp);
            d.setCircular(true);
            d.setAntiAlias(true);
            iv.setImageDrawable(d);
        } catch (Exception ignored) {}
    }
}
