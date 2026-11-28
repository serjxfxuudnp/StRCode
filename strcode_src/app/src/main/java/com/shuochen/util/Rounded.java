package com.shuochen.util;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * 显示用圆角裁剪：只作用于界面展示的那份位图。
 * 上传给服务端的 base64 原图不做任何处理，AI 拿到的仍是直角原图。
 */
public final class Rounded {

    private Rounded() {}

    /** 生成带圆角的位图；失败或尺寸异常时原样返回 */
    public static Bitmap crop(Bitmap src, int radiusPx) {
        if (src == null || radiusPx <= 0) return src;
        try {
            int w = src.getWidth(), h = src.getHeight();
            int r = Math.min(radiusPx, Math.min(w, h) / 2);
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, paint);
            paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(src, 0, 0, paint);
            return out;
        } catch (Exception e) {
            return src;
        }
    }
}
