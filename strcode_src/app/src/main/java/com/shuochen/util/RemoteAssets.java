package com.shuochen.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.shuochen.R;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 图标与协议正文全部以标准 res 方式内置在 APK：
 *   图标  res/drawable/&lt;名称&gt;.png
 *   文案  res/raw/&lt;键&gt;.txt
 * 运行时从本地资源读取，彻底不依赖网络。所有公开方法与旧版保持同名同参，
 * 因此调用点无需改动；内部从异步线程读 assets 改为同步读 res。
 */
public final class RemoteAssets {

    public interface BitmapCb { void onBitmap(Bitmap bmp); }
    public interface TextCb { void onText(String text); }

    private final LruCache<String, Bitmap> bitmaps = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private final LruCache<String, Bitmap> trimmedCache = new LruCache<String, Bitmap>(2 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private final Map<String, String> texts = new HashMap<>();
    private final Map<String, Integer> resIds = new HashMap<>();

    private static final RemoteAssets INSTANCE = new RemoteAssets();
    public static RemoteAssets get() { return INSTANCE; }

    private RemoteAssets() {}

    public static String iconPath(String name) { return "drawable/" + name; }
    public static String textPath(String key) { return "raw/" + key; }

    /** 取 drawable 资源 id；找不到返回 0（不再显示占位图标，调用方按 0 清空） */
    private int drawableId(Context c, String name) {
        if (name == null || name.trim().isEmpty()) return 0;
        Integer id;
        synchronized (resIds) { id = resIds.get(name); }
        if (id == null) {
            int r = c.getResources().getIdentifier(name, "drawable", c.getPackageName());
            synchronized (resIds) { resIds.put(name, r); }
            return r;
        }
        return id;
    }

    private int rawId(Context c, String key) {
        Integer id;
        synchronized (resIds) { id = resIds.get("raw:" + key); }
        if (id == null) {
            int r = c.getResources().getIdentifier(key, "raw", c.getPackageName());
            synchronized (resIds) { resIds.put("raw:" + key, r); }
            return r;
        }
        return id;
    }

    public Bitmap cached(String name) { return bitmaps.get(name); }

    /** 取图标位图：纯 res 同步读取；命中内存缓存直接回，否则解码资源（主线程） */
    public void bitmap(final Context c, final String name, final BitmapCb cb) {
        Bitmap hit = bitmaps.get(name);
        if (hit != null) { if (cb != null) cb.onBitmap(hit); return; }
        Bitmap bmp = loadBmp(c, name);
        if (bmp != null) bitmaps.put(name, bmp);
        if (cb != null) cb.onBitmap(bmp);
    }

    private Bitmap loadBmp(Context c, String name) {
        try {
            return BitmapFactory.decodeResource(c.getResources(), drawableId(c, name));
        } catch (Exception e) {
            return null;
        }
    }

    /** 把内置图标显示到 ImageView（同步设置，无需占位切换） */
    public void into(final ImageView iv, final String name) {
        if (iv == null) return;
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setTag(R.id.remote_icon, name);
        iv.setImageResource(drawableId(iv.getContext(), name));
    }

    /** 与 into() 一致（res 内置后图形边界固定，无需异步裁边；为兼容保留此名） */
    public void intoTrimmed(final ImageView iv, final String name) {
        if (iv == null) return;
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setTag(R.id.remote_icon, name);
        Bitmap hit = trimmedCache.get(name);
        if (hit != null) { iv.setImageBitmap(hit); return; }
        Bitmap raw = bitmaps.get(name);
        if (raw == null) raw = loadBmp(iv.getContext(), name);
        if (raw == null) { iv.setImageDrawable(null); return; }
        Bitmap t = trim(raw);
        if (t == null) t = raw;
        trimmedCache.put(name, t);
        bitmaps.put(name, raw);
        iv.setImageBitmap(t);
    }

    /** 裁掉四周全透明边；整张透明时返回 null（用原图） */
    private static Bitmap trim(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        int left = w, top = h, right = -1, bottom = -1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if ((px[row + x] >>> 24) != 0) {
                    if (x < left) left = x;
                    if (x > right) right = x;
                    if (y < top) top = y;
                    if (y > bottom) bottom = y;
                }
            }
        }
        if (right < 0 || bottom < 0) return null;
        int cw = right - left + 1, ch = bottom - top + 1;
        if (cw == w && ch == h) return src;
        return Bitmap.createBitmap(src, left, top, cw, ch);
    }

    /** 把内置图标设置为 TextView 左侧复合 drawable（图标 + 文字行）。sizeDp 图标边长；tintColor 0 表示不染色 */
    public void intoStart(final TextView tv, final String name, final int sizeDp, final int tintColor) {
        if (tv == null) return;
        tv.setTag(R.id.remote_icon, name);
        final int px = Math.round(sizeDp * tv.getResources().getDisplayMetrics().density);
        Bitmap bmp = loadBmp(tv.getContext(), name);
        if (bmp == null) return;
        setStartDrawable(tv, new BitmapDrawable(tv.getResources(), bmp), px, tintColor);
    }

    /** 生成“图标 + 文字”的行内组合（居中按钮用），同步生成 */
    public CharSequence inlineLeading(final Context c, final String name, CharSequence text,
                                     final int sizeDp, final int tintColor, final Runnable onIconReady) {
        int px = Math.round(sizeDp * c.getResources().getDisplayMetrics().density);
        Bitmap raw = bitmaps.get(name);
        if (raw == null) raw = loadBmp(c, name);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        if (raw != null) {
            BitmapDrawable d = new BitmapDrawable(c.getResources(), scaledTrimmed(name, raw, px));
            if (tintColor != 0) DrawableCompat.setTint(d, ContextCompat.getColor(c, tintColor));
            d.setBounds(0, 0, px, px);
            sb.append('\uFFFC');
            sb.setSpan(new VCenterSpan(d), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append('\u2009');
        } else if (onIconReady != null) {
            onIconReady.run();
        }
        sb.append(text == null ? "" : text);
        return sb;
    }

    private Bitmap scaledTrimmed(String name, Bitmap raw, int px) {
        String key = name + "#trim";
        Bitmap t = trimmedCache.get(key);
        if (t == null) {
            Bitmap g = trim(raw);
            if (g == null) g = raw;
            t = Bitmap.createScaledBitmap(g, px, px, true);
            trimmedCache.put(key, t);
        }
        return t;
    }

    /** 竖直居中的行内图标 */
    private static class VCenterSpan extends android.text.style.DynamicDrawableSpan {
        private final Drawable d;
        VCenterSpan(Drawable d) { this.d = d; }
        @Override public Drawable getDrawable() { return d; }
        @Override
        public int getSize(android.graphics.Paint paint, CharSequence text, int start, int end,
                           android.graphics.Paint.FontMetricsInt fm) {
            android.graphics.Rect b = d.getBounds();
            if (fm != null) {
                android.graphics.Paint.FontMetricsInt base = paint.getFontMetricsInt();
                int center = (base.ascent + base.descent) / 2;
                int top = center - b.height() / 2;
                int bottom = center + b.height() / 2;
                fm.ascent = Math.min(base.ascent, top);
                fm.descent = Math.max(base.descent, bottom);
                fm.top = fm.ascent;
                fm.bottom = fm.descent;
            }
            return b.width();
        }
    }

    private static void setStartDrawable(TextView tv, Drawable d, int sizePx, int tintColor) {
        if (d == null) return;
        if (tintColor != 0) DrawableCompat.setTint(d, ContextCompat.getColor(tv.getContext(), tintColor));
        d.setBounds(0, 0, sizePx, sizePx);
        tv.setCompoundDrawablesRelative(d, null, null, null);
    }

    /** 取内置协议正文（res/raw），同步回调 */
    public void text(final Context c, final String key, final String fallback, final TextCb cb) {
        String hit;
        synchronized (texts) { hit = texts.get(key); }
        if (hit != null) { if (cb != null) cb.onText(hit); return; }
        String body = null;
        try (InputStream in = c.getResources().openRawResource(rawId(c, key))) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(16384);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            body = new String(bos.toByteArray(), StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
        }
        if (body != null) { synchronized (texts) { texts.put(key, body); } }
        if (cb != null) cb.onText(body != null && !body.isEmpty() ? body : fallback);
    }
}
