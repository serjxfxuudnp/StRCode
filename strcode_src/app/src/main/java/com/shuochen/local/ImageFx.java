package com.shuochen.local;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;

/**
 * 本地生图后处理管线：对渲染出的位图施加各类"硬生效"的像素/几何效果。
 * 所有方法均为纯本地计算，不依赖模型。
 */
final class ImageFx {

    /** 按固定顺序串联所有后处理。参数为 -1/null/0/false 表示未启用。 */
    static Bitmap apply(Bitmap src, LocalImageGenerator.Options o) {
        Bitmap b = src;
        try {
            // 1) 几何变换（改变尺寸/朝向，先做）
            if (o.rotation != 0f) b = rotate(b, o.rotation, o.expandCanvas);
            if (o.flipH || o.flipV) b = flip(b, o.flipH, o.flipV);
            if (o.perspective != 0f) b = perspective(b, o.perspective);
            if (o.tileCols > 0 && o.tileRows > 0) b = tile(b, o.tileCols, o.tileRows);
            if (o.cropX != 0 || o.cropY != 0 || o.cropW > 0 || o.cropH > 0) {
                b = crop(b, o.cropX, o.cropY, o.cropW, o.cropH);
            }

            // 2) 颜色与像素级效果（一次遍历完成，顺序：色相→饱和→亮度→对比→色温→色盲→怀旧→色调分离→双色/渐变映射→噪点→浮雕→素描）
            applyPixels(b, o);

            // 3) 空域滤镜
            if (o.blur > 0f) b = blur(b, o.blur);
            if (o.pixelate > 1) b = pixelate(b, o.pixelate);
            if (o.oilPaint > 1) b = oilPaint(b, o.oilPaint, o.oilLevels);
            if (o.watercolor) b = watercolor(b);
            if (o.shadow > 0f) b = dropShadow(b, o.shadowDx, o.shadowDy, o.shadowBlur, o.shadowColor);
            if (o.innerShadow > 0f) b = innerShadow(b, o.innerShadow, o.innerShadowColor);
            if (o.outlineWidth > 0f) b = outline(b, o.outlineWidth, o.outlineColor);
            if (o.vignette > 0f) b = vignette(b, o.vignette);
        } catch (Throwable ignored) { }
        return b;
    }

    // ============ 像素级颜色处理 ============
    private static void applyPixels(Bitmap bmp, LocalImageGenerator.Options o) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);

        boolean needHSV = o.saturation != 1f || o.hueShift != 0f || o.colorTemperature != 0f;
        boolean needDuotone = o.duotoneDark != null || o.gradientMap != null;
        boolean any = needHSV || needDuotone || o.brightness != 0f || o.contrast != 1f
                || o.sepia > 0f || o.posterize > 0 || o.noise > 0f || o.emboss
                || o.sketch || o.colorBlind > 0 || o.grain;
        if (!any) return;

        int dark = o.duotoneDark != null ? o.duotoneDark : 0xFF000000;
        int light = o.duotoneLight != null ? o.duotoneLight : 0xFFFFFFFF;
        int[] gmap = o.gradientMapColors;
        float contrast = o.contrast;
        float[] hsv = new float[3];

        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            int a = (p >>> 24) & 0xFF;
            float r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, bl = p & 0xFF;

            // 色盲模拟（色觉障碍矩阵近似）
            if (o.colorBlind > 0) {
                float nr, ng, nb;
                if (o.colorBlind == 1) {      // 红色盲 protanopia
                    nr = 0.567f*r + 0.433f*g; ng = 0.558f*r + 0.442f*g; nb = 0.242f*g + 0.758f*bl;
                } else if (o.colorBlind == 2) { // 绿色盲 deuteranopia
                    nr = 0.625f*r + 0.375f*g; ng = 0.700f*r + 0.300f*g; nb = 0.300f*g + 0.700f*bl;
                } else {                        // 蓝色盲 tritanopia
                    nr = 0.950f*r + 0.050f*bl; ng = 0.433f*g + 0.567f*bl; nb = 0.475f*g + 0.525f*bl;
                }
                r = nr; g = ng; bl = nb;
            }

            // 色相 / 饱和度 / 色温（走 HSV）
            if (needHSV) {
                android.graphics.Color.RGBToHSV((int) r, (int) g, (int) bl, hsv);
                if (o.hueShift != 0f) hsv[0] = (hsv[0] + o.hueShift) % 360f;
                if (o.saturation != 1f) hsv[1] = clamp01(hsv[1] * o.saturation);
                // 色温：正=暖(加红减蓝)，负=冷(减红加蓝)，通过轻微色相与冷暖通道共同作用
                int rgb = Color.HSVToColor(hsv);
                r = (rgb >> 16) & 0xFF; g = (rgb >> 8) & 0xFF; bl = rgb & 0xFF;
                if (o.colorTemperature > 0f) { r += 40 * o.colorTemperature; bl -= 40 * o.colorTemperature; }
                else if (o.colorTemperature < 0f) { r += 40 * o.colorTemperature; bl -= 40 * o.colorTemperature; }
            }

            // 亮度 (-1..1)
            if (o.brightness != 0f) {
                float add = o.brightness * 255f;
                r += add; g += add; bl += add;
            }
            // 对比度
            if (contrast != 1f) {
                r = (r - 128f) * contrast + 128f;
                g = (g - 128f) * contrast + 128f;
                bl = (bl - 128f) * contrast + 128f;
            }
            // 怀旧 sepia
            if (o.sepia > 0f) {
                float tr = 0.393f*r + 0.769f*g + 0.189f*bl;
                float tg = 0.349f*r + 0.686f*g + 0.168f*bl;
                float tb = 0.272f*r + 0.534f*g + 0.131f*bl;
                r = r + (tr - r) * o.sepia; g = g + (tg - g) * o.sepia; bl = bl + (tb - bl) * o.sepia;
            }
            // 噪点 / 颗粒
            if (o.noise > 0f || o.grain) {
                float n = (float) (Math.random() - 0.5) * (o.grain ? 26f : 0f) + (float) (Math.random() - 0.5) * o.noise * 120f;
                r += n; g += n; bl += n;
            }
            // 色调分离
            if (o.posterize > 0) {
                int levels = Math.max(2, Math.min(16, o.posterize));
                float step = 255f / (levels - 1);
                r = Math.round(r / step) * step;
                g = Math.round(g / step) * step;
                bl = Math.round(bl / step) * step;
            }
            // 双色调 / 渐变映射（按灰度映射）
            if (needDuotone) {
                float lum = clamp255(0.299f*r + 0.587f*g + 0.114f*bl) / 255f;
                int mapped;
                if (gmap != null && gmap.length >= 2) {
                    mapped = sampleGradient(gmap, lum);
                } else {
                    mapped = lerpColor(dark, light, lum);
                }
                r = (mapped >> 16) & 0xFF; g = (mapped >> 8) & 0xFF; bl = mapped & 0xFF;
            }
            // 素描：灰度反相后与灰度正片叠底
            if (o.sketch) {
                float gray = 0.299f*r + 0.587f*g + 0.114f*bl;
                float inv = 255f - gray;
                r = clamp255(gray * inv / 255f * 3f); g = r; bl = r;
            }

            px[i] = (a << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(bl);
        }

        // 浮雕需要邻域，单独一遍
        if (o.emboss) embossInPlace(px, w, h);

        bmp.setPixels(px, 0, w, 0, 0, w, h);
    }

    private static int sampleGradient(int[] colors, float t) {
        t = clamp01(t) * (colors.length - 1);
        int i = (int) t;
        if (i >= colors.length - 1) return colors[colors.length - 1];
        return lerpColor(colors[i], colors[i + 1], t - i);
    }

    private static int lerpColor(int c1, int c2, float t) {
        int r = (int) (((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
        int g = (int) (((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
        int b = (int) ((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static void embossInPlace(int[] px, int w, int h) {
        int[] src = px.clone();
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x;
                int a = (src[i] >>> 24) & 0xFF;
                int gx = gray(src[i - w + 1]) - gray(src[i - w - 1]);
                int gy = gray(src[i + w - 1]) - gray(src[i - w - 1]);
                int v = (int) (128 + gx + gy);
                v = clamp255(v);
                px[i] = (a << 24) | (v << 16) | (v << 8) | v;
            }
        }
    }
    private static int gray(int c) { return (int) (0.299f*((c>>16)&0xFF) + 0.587f*((c>>8)&0xFF) + 0.114f*(c&0xFF)); }

    // ============ 几何变换 ============
    static Bitmap rotate(Bitmap src, float deg, boolean expand) {
        Matrix m = new Matrix();
        m.postRotate(deg, src.getWidth() / 2f, src.getHeight() / 2f);
        int nw = src.getWidth(), nh = src.getHeight();
        if (expand) {
            double rad = Math.toRadians(deg);
            nw = (int) Math.ceil(Math.abs(src.getWidth() * Math.cos(rad)) + Math.abs(src.getHeight() * Math.sin(rad)));
            nh = (int) Math.ceil(Math.abs(src.getWidth() * Math.sin(rad)) + Math.abs(src.getHeight() * Math.cos(rad)));
            m = new Matrix(); m.postRotate(deg);
            m.postTranslate(nw / 2f, nh / 2f);
        }
        Bitmap out = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (expand) cv.drawBitmap(src, -src.getWidth()/2f, -src.getHeight()/2f, p);
        else cv.drawBitmap(src, m, p);
        return out;
    }

    static Bitmap flip(Bitmap src, boolean h, boolean v) {
        if (!h && !v) return src;
        Matrix m = new Matrix();
        m.postScale(h ? -1f : 1f, v ? -1f : 1f, src.getWidth()/2f, src.getHeight()/2f);
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    /** 透视倾斜：用 matrix 的 skew 近似 */
    static Bitmap perspective(Bitmap src, float strength) {
        float k = strength / 100f; // -1..1
        Matrix m = new Matrix();
        m.setSkew(k * 0.4f, k * 0.15f);
        int w = src.getWidth(), h = src.getHeight();
        return Bitmap.createBitmap(src, 0, 0, w, h, m, true);
    }

    static Bitmap tile(Bitmap src, int cols, int rows) {
        int w = src.getWidth() * cols, h = src.getHeight() * rows;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
            cv.drawBitmap(src, x * src.getWidth(), y * src.getHeight(), null);
        }
        return out;
    }

    static Bitmap crop(Bitmap src, int x, int y, int cw, int ch) {
        int w = src.getWidth(), h = src.getHeight();
        x = Math.max(0, Math.min(x, w - 1));
        y = Math.max(0, Math.min(y, h - 1));
        if (cw <= 0) cw = w - x;
        if (ch <= 0) ch = h - y;
        cw = Math.max(1, Math.min(cw, w - x));
        ch = Math.max(1, Math.min(ch, h - y));
        return Bitmap.createBitmap(src, x, y, cw, ch);
    }

    // ============ 空域滤镜 ============
    static Bitmap blur(Bitmap src, float radius) {
        // 用低分辨率重采样近似高斯模糊（性能好、兼容性佳）
        int w = src.getWidth(), h = src.getHeight();
        int sw = Math.max(1, Math.round(w / Math.max(1f, radius)));
        int sh = Math.max(1, Math.round(h / Math.max(1f, radius)));
        Bitmap small = Bitmap.createScaledBitmap(src, sw, sh, true);
        return Bitmap.createScaledBitmap(small, w, h, true);
    }

    static Bitmap pixelate(Bitmap src, int block) {
        int w = src.getWidth(), h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(); p.setFilterBitmap(false);
        Bitmap small = Bitmap.createScaledBitmap(src, Math.max(1, w / block), Math.max(1, h / block), false);
        cv.drawBitmap(small, null, new android.graphics.RectF(0, 0, w, h), p);
        return out;
    }

    /** 油画简化：局部颜色量化 + 边缘平滑 */
    static Bitmap oilPaint(Bitmap src, int radius, int levels) {
        int w = src.getWidth(), h = src.getHeight();
        int[] in = new int[w * h];
        src.getPixels(in, 0, w, 0, 0, w, h);
        int[] out = new int[w * h];
        int step = 255 / Math.max(2, levels);
        int r = Math.max(1, radius);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int tr = 0, tg = 0, tb = 0, n = 0;
                for (int dy = -r; dy <= r; dy += 2) for (int dx = -r; dx <= r; dx += 2) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int c = in[ny * w + nx];
                    tr += (c >> 16) & 0xFF; tg += (c >> 8) & 0xFF; tb += c & 0xFF; n++;
                }
                if (n == 0) { out[y*w+x] = in[y*w+x]; continue; }
                int qr = Math.round((float)tr/n/step)*step;
                int qg = Math.round((float)tg/n/step)*step;
                int qb = Math.round((float)tb/n/step)*step;
                out[y*w+x] = 0xFF000000 | (clamp255(qr)<<16) | (clamp255(qg)<<8) | clamp255(qb);
            }
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.setPixels(out, 0, w, 0, 0, w, h);
        return b;
    }

    /** 水彩简化：轻微模糊 + 饱和度提升 */
    static Bitmap watercolor(Bitmap src) {
        Bitmap b = blur(src, 1.6f);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w*h]; b.getPixels(px,0,w,0,0,w,h);
        for (int i=0;i<px.length;i++){
            int p=px[i]; int r=(p>>16)&0xFF,g=(p>>8)&0xFF,bl=p&0xFF;
            float[] hsv=new float[3]; android.graphics.Color.RGBToHSV(r,g,bl,hsv);
            hsv[1]=clamp01(hsv[1]*1.35f);
            px[i]=0xFF000000 | (Color.HSVToColor(hsv)&0x00FFFFFF);
        }
        b.setPixels(px,0,w,0,0,w,h);
        return b;
    }

    /** 投影：把原图 alpha 着色成阴影色、模糊、偏移后置于底层 */
    static Bitmap dropShadow(Bitmap src, float dx, float dy, float blurR, String colorSpec) {
        int w = src.getWidth(), h = src.getHeight();
        int shadowColor = 0x99000000;
        if (colorSpec != null && !colorSpec.trim().isEmpty()) {
            Integer c = SvgColor.parse(colorSpec.trim());
            if (c != null) shadowColor = c;
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (blurR > 0) p.setMaskFilter(new android.graphics.BlurMaskFilter(blurR, android.graphics.BlurMaskFilter.Blur.NORMAL));
        // 生成纯色剪影
        Bitmap sil = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(sil);
        Paint cp = new Paint(); cp.setColor(shadowColor);
        cp.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
        sc.drawBitmap(src, 0, 0, null);
        sc.drawRect(0, 0, w, h, cp);
        cv.drawBitmap(sil, dx, dy, p);
        cv.drawBitmap(src, 0, 0, null);
        return out;
    }

    /** 内阴影：边缘内侧压暗 */
    static Bitmap innerShadow(Bitmap src, float strength, String colorSpec) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w*h]; src.getPixels(px,0,w,0,0,w,h);
        Bitmap blurred = blur(src, Math.max(1.5f, strength * 8f));
        int[] blur = new int[w*h];
        blurred.getPixels(blur, 0, w, 0, 0, w, h);
        int sc = 0xFF000000;
        if (colorSpec!=null && !colorSpec.trim().isEmpty()) { Integer c=SvgColor.parse(colorSpec.trim()); if(c!=null) sc=c; }
        for (int y=0;y<h;y++) for(int x=0;x<w;x++){
            int i=y*w+x; int a=(px[i]>>>24)&0xFF; if(a==0) continue;
            int sa=(blur[i]>>>24)&0xFF;
            if(sa<200){
                float t=(200-sa)/200f*strength;
                int p=px[i];
                int r=(int)(((p>>16)&0xFF)*(1-t)+((sc>>16)&0xFF)*t);
                int g=(int)(((p>>8)&0xFF)*(1-t)+((sc>>8)&0xFF)*t);
                int b=(int)((p&0xFF)*(1-t)+(sc&0xFF)*t);
                px[i]=(a<<24)|(clamp255(r)<<16)|(clamp255(g)<<8)|clamp255(b);
            }
        }
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); out.setPixels(px,0,w,0,0,w,h); return out;
    }

    /** 整体描边：对不透明区域做膨胀，边缘着色 */
    static Bitmap outline(Bitmap src, float width, String colorSpec) {
        int w=src.getWidth(),h=src.getHeight();
        int oc=0xFF000000;
        if(colorSpec!=null&&!colorSpec.trim().isEmpty()){Integer c=SvgColor.parse(colorSpec.trim());if(c!=null)oc=c;}
        int[] a=new int[w*h];
        src.getPixels(a, 0, w, 0, 0, w, h);
        int r=Math.max(1,(int)width);
        boolean[] opaque=new boolean[w*h];
        for(int i=0;i<a.length;i++) opaque[i]=((a[i]>>>24)&0xFF)>32;
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        int[] o=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x;
            if(opaque[i]){o[i]=a[i];continue;}
            boolean near=false;
            outer:
            for(int dy=-r;dy<=r;dy++)for(int dx=-r;dx<=r;dx++){
                int nx=x+dx,ny=y+dy;
                if(nx<0||ny<0||nx>=w||ny>=h)continue;
                if(opaque[ny*w+nx]){near=true;break outer;}
            }
            o[i]=near?oc:0;
        }
        out.setPixels(o,0,w,0,0,w,h);
        return out;
    }

    /** 暗角：四周径向压暗 */
    static Bitmap vignette(Bitmap src, float strength) {
        int w=src.getWidth(),h=src.getHeight();
        int[] px=new int[w*h]; src.getPixels(px,0,w,0,0,w,h);
        float cx=w/2f, cy=h/2f, max=(float)Math.sqrt(cx*cx+cy*cy);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x; int p=px[i]; int a=(p>>>24)&0xFF; if(a==0)continue;
            float d=(float)Math.sqrt((x-cx)*(x-cx)+(y-cy)*(y-cy))/max;
            float t=clamp01((d-0.5f)/0.5f)*strength;
            int r=(int)(((p>>16)&0xFF)*(1-t));
            int g=(int)(((p>>8)&0xFF)*(1-t));
            int b=(int)((p&0xFF)*(1-t));
            px[i]=(a<<24)|(r<<16)|(g<<8)|b;
        }
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); out.setPixels(px,0,w,0,0,w,h); return out;
    }

    // ============ 工具 ============
    private static int clamp255(float v){ return v<0?0:v>255?255:Math.round(v); }
    private static float clamp01(float v){ return v<0?0:v>1?1:v; }

    private ImageFx() {}
}
