package com.shuochen.local;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import com.shuochen.local.SvgModel.*;

import java.util.List;
import java.util.Locale;

/** 把 {@link SvgModel.Doc} 本地渲染为 Bitmap（Android Canvas）。 */
final class SvgRenderer {

    static Bitmap render(Doc doc, int targetW, int targetH) {
        return render(doc, targetW, targetH, Color.WHITE, false, 1f);
    }

    /**
     * 可配置背景的渲染。
     * @param bg 背景 ARGB 颜色
     * @param transparent 背景透明（为 true 时忽略 bg，不画底色，保留透明像素）
     * @param bgOpacity 背景不透明度 0..1（透明背景下该值直接决定底色 alpha；非透明背景下叠加到白底）
     */
    static Bitmap render(Doc doc, int targetW, int targetH, int bg, boolean transparent, float bgOpacity) {
        int w = targetW > 0 ? targetW : Math.round(doc.width);
        int h = targetH > 0 ? targetH : Math.round(doc.height);
        if (w <= 0) w = 512;
        if (h <= 0) h = 512;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        if (transparent) {
            // 透明背景：先铺一层带 alpha 的底色（bg 的 RGB，alpha = bg 自身 alpha * bgOpacity）
            float op = bgOpacity < 0 ? 0 : bgOpacity > 1 ? 1 : bgOpacity;
            int baseA = (bg >>> 24) & 0xFF;
            int a = Math.round(baseA * op);
            if (a > 0) cv.drawColor((a << 24) | (bg & 0x00FFFFFF));
            // a==0 时位图本来就是全透明，无需绘制
        } else {
            // 非透明背景：底色与其 alpha 合成到白底，避免出现半透明发灰
            float op = bgOpacity < 0 ? 0 : bgOpacity > 1 ? 1 : bgOpacity;
            int r = (bg >> 16) & 0xFF, g = (bg >> 8) & 0xFF, b = bg & 0xFF;
            int baseA = Math.round(((bg >>> 24) & 0xFF) * op);
            int rr = Math.round(r * baseA / 255f + 255 * (255 - baseA) / 255f);
            int gg = Math.round(g * baseA / 255f + 255 * (255 - baseA) / 255f);
            int bb = Math.round(b * baseA / 255f + 255 * (255 - baseA) / 255f);
            cv.drawColor(0xFF000000 | (rr << 16) | (gg << 8) | bb);
        }

        // viewBox → 画布缩放
        float scaleX = doc.vbWidth > 0 ? w / doc.vbWidth : 1f;
        float scaleY = doc.vbHeight > 0 ? h / doc.vbHeight : 1f;
        cv.save();
        cv.scale(scaleX, scaleY);
        cv.translate(-doc.minX, -doc.minY);
        drawGroup(cv, doc, doc.root, scaleX, scaleY);
        cv.restore();
        return bmp;
    }

    private static void drawGroup(Canvas cv, Doc doc, Group g, float sx, float sy) {
        for (Node n : g.children) {
            cv.save();
            applyTransform(cv, n.transform);
            if (n instanceof Group) {
                drawGroup(cv, doc, (Group) n, sx, sy);
            } else {
                drawNode(cv, doc, n, sx, sy);
            }
            cv.restore();
        }
    }

    private static void applyTransform(Canvas cv, Transform t) {
        if (t == null || t.identity()) return;
        if (t.rotateDeg != 0) {
            if (t.pivotX != 0 || t.pivotY != 0) cv.rotate(t.rotateDeg, t.pivotX, t.pivotY);
            else cv.rotate(t.rotateDeg);
        }
        cv.scale(t.scaleX, t.scaleY);
        cv.translate(t.translateX, t.translateY);
    }

    private static void drawNode(Canvas cv, Doc doc, Node n, float sx, float sy) {
        Style st = n.style;
        Paint fill = fillPaint(doc, st, n);
        Paint stroke = strokePaint(doc, st, n);
        if (n instanceof Rect) {
            Rect r = (Rect) n;
            RectF rf = new RectF(r.x, r.y, r.x + r.w, r.y + r.h);
            if (r.rx > 0 || r.ry > 0) {
                Path p = new Path();
                p.addRoundRect(rf, Math.max(r.rx, r.ry), Math.max(r.rx, r.ry), Path.Direction.CW);
                if (fill != null) cv.drawPath(p, fill);
                if (stroke != null) cv.drawPath(p, stroke);
            } else {
                if (fill != null) cv.drawRect(rf, fill);
                if (stroke != null) cv.drawRect(rf, stroke);
            }
        } else if (n instanceof Circle) {
            Circle o = (Circle) n;
            if (fill != null) cv.drawCircle(o.cx, o.cy, o.r, fill);
            if (stroke != null) cv.drawCircle(o.cx, o.cy, o.r, stroke);
        } else if (n instanceof Ellipse) {
            Ellipse o = (Ellipse) n;
            RectF rf = new RectF(o.cx - o.rx, o.cy - o.ry, o.cx + o.rx, o.cy + o.ry);
            Path p = new Path(); p.addOval(rf, Path.Direction.CW);
            if (fill != null) cv.drawPath(p, fill);
            if (stroke != null) cv.drawPath(p, stroke);
        } else if (n instanceof Line) {
            Line o = (Line) n;
            if (stroke != null) cv.drawLine(o.x1, o.y1, o.x2, o.y2, stroke);
        } else if (n instanceof Polyline) {
            Polyline o = (Polyline) n;
            Path p = pointsPath(o.points, o.closed);
            if (fill != null && o.closed) cv.drawPath(p, fill);
            if (stroke != null) cv.drawPath(p, stroke);
        } else if (n instanceof SvgModel.Path) {
            Path p = buildPath(((SvgModel.Path) n).cmds);
            if (fill != null) cv.drawPath(p, fill);
            if (stroke != null) cv.drawPath(p, stroke);
        } else if (n instanceof Text) {
            Text o = (Text) n;
            Paint tp = textPaint(st);
            if (fill != null) {
                // fill 作为文字色（可能带渐变，取纯色优先）
                tp.setColor(solidColor(st.fill, Color.BLACK));
                tp.setAlpha((int) (255 * clamp(st.opacity * st.fillOpacity)));
            }
            float x = o.x;
            String content = o.content == null ? "" : o.content;
            if (Math.abs(st.letterSpacing) > 0.01f) {
                // 字间距：逐字符绘制并按 anchor 对齐整体宽度
                Paint.Align orig = tp.getTextAlign();
                tp.setTextAlign(Paint.Align.LEFT);
                float total = 0f;
                for (int i = 0; i < content.length(); i++) {
                    total += tp.measureText(String.valueOf(content.charAt(i)));
                    if (i < content.length() - 1) total += st.letterSpacing;
                }
                float startX = x;
                if ("middle".equals(st.textAnchor)) startX = x - total / 2f;
                else if ("end".equals(st.textAnchor)) startX = x - total;
                float cursor = startX;
                for (int i = 0; i < content.length(); i++) {
                    String ch = String.valueOf(content.charAt(i));
                    cv.drawText(ch, cursor, o.y, tp);
                    cursor += tp.measureText(ch) + st.letterSpacing;
                }
                tp.setTextAlign(orig);
            } else {
                if ("middle".equals(st.textAnchor)) tp.setTextAlign(Paint.Align.CENTER);
                else if ("end".equals(st.textAnchor)) tp.setTextAlign(Paint.Align.RIGHT);
                else tp.setTextAlign(Paint.Align.LEFT);
                cv.drawText(content, x, o.y, tp);
            }
        }
    }

    private static Paint fillPaint(Doc doc, Style st, Node n) {
        if (st.fill == null || "none".equalsIgnoreCase(st.fill)) return null;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha((int) (255 * clamp(st.opacity * st.fillOpacity)));
        Shader sh = shaderFor(doc, st.fill, n);
        if (sh != null) p.setShader(sh);
        else p.setColor(solidColor(st.fill, Color.BLACK));
        return p;
    }

    private static Paint strokePaint(Doc doc, Style st, Node n) {
        if (st.stroke == null || "none".equalsIgnoreCase(st.stroke)) return null;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.1f, st.strokeWidth));
        p.setAlpha((int) (255 * clamp(st.opacity * st.strokeOpacity)));
        if ("round".equalsIgnoreCase(st.strokeLinecap)) p.setStrokeCap(Paint.Cap.ROUND);
        else if ("square".equalsIgnoreCase(st.strokeLinecap)) p.setStrokeCap(Paint.Cap.SQUARE);
        else p.setStrokeCap(Paint.Cap.BUTT);
        if ("round".equalsIgnoreCase(st.strokeLinejoin)) p.setStrokeJoin(Paint.Join.ROUND);
        else if ("bevel".equalsIgnoreCase(st.strokeLinejoin)) p.setStrokeJoin(Paint.Join.BEVEL);
        else p.setStrokeJoin(Paint.Join.MITER);
        // 虚线：解析 stroke-dasharray "a b ..." → DashPathEffect
        if (st.strokeDasharray != null && !st.strokeDasharray.isEmpty()) {
            try {
                String[] parts = st.strokeDasharray.split("[,\\s]+");
                float[] intervals = new float[parts.length];
                for (int i = 0; i < parts.length; i++) intervals[i] = Math.max(0.1f, Float.parseFloat(parts[i]));
                if (intervals.length == 1) intervals = new float[]{intervals[0], intervals[0]};
                p.setPathEffect(new android.graphics.DashPathEffect(intervals, 0f));
            } catch (Throwable ignored) { }
        }
        Shader sh = shaderFor(doc, st.stroke, n);
        if (sh != null) p.setShader(sh);
        else p.setColor(solidColor(st.stroke, Color.BLACK));
        return p;
    }

    private static Paint textPaint(Style st) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(Math.max(6f, st.fontSize));
        boolean bold = "bold".equalsIgnoreCase(st.fontWeight) || "700".equals(st.fontWeight)
                || "800".equals(st.fontWeight) || "900".equals(st.fontWeight);
        p.setTypeface(Typeface.create(st.fontFamily, bold ? Typeface.BOLD : Typeface.NORMAL));
        return p;
    }

    private static int solidColor(String spec, int fallback) {
        Integer c = SvgColor.parse(spec); return c == null ? fallback : c;
    }

    /** 处理 fill="url(#id)" 渐变；否则返回 null */
    private static Shader shaderFor(Doc doc, String spec, Node n) {
        if (spec == null) return null;
        String s = spec.trim();
        if (!s.startsWith("url(") || !s.endsWith(")")) return null;
        String id = s.substring(4, s.length() - 1).replace("#", "").trim();
        Gradient g = doc.gradients.get(id);
        if (g == null || g.stops.isEmpty()) return null;
        RectF b = bounds(n);
        int[] colors = new int[g.stops.size()];
        float[] pos = new float[g.stops.size()];
        for (int i = 0; i < g.stops.size(); i++) {
            Stop st = g.stops.get(i);
            colors[i] = withAlpha(st.color, st.opacity);
            pos[i] = i == 0 ? st.offset : Math.max(pos[i - 1] + 0.0001f, st.offset);
        }
        if (colors.length == 1) return null;
        if (g.radial) {
            float cx = g.userSpace ? g.cx : b.left + g.cx * b.width();
            float cy = g.userSpace ? g.cy : b.top + g.cy * b.height();
            float r = g.userSpace ? g.r : Math.max(b.width(), b.height()) * g.r;
            if (r <= 0) r = 1;
            return new RadialGradient(cx, cy, r, colors, pos, Shader.TileMode.CLAMP);
        }
        float x1 = g.userSpace ? g.x1 : b.left + g.x1 * b.width();
        float y1 = g.userSpace ? g.y1 : b.top + g.y1 * b.height();
        float x2 = g.userSpace ? g.x2 : b.left + g.x2 * b.width();
        float y2 = g.userSpace ? g.y2 : b.top + g.y2 * b.height();
        if (x1 == x2 && y1 == y2) x2 = x1 + 1;
        return new LinearGradient(x1, y1, x2, y2, colors, pos, Shader.TileMode.CLAMP);
    }

    private static int withAlpha(int argb, float a) {
        int base = (argb >>> 24) & 0xFF;
        return ((int) (base * clamp(a)) << 24) | (argb & 0xFFFFFF);
    }

    /** 图元包围盒（用于对象包围盒渐变） */
    private static RectF bounds(Node n) {
        if (n instanceof Rect) { Rect r = (Rect) n; return new RectF(r.x, r.y, r.x + r.w, r.y + r.h); }
        if (n instanceof Circle) { Circle o = (Circle) n; return new RectF(o.cx - o.r, o.cy - o.r, o.cx + o.r, o.cy + o.r); }
        if (n instanceof Ellipse) { Ellipse o = (Ellipse) n; return new RectF(o.cx - o.rx, o.cy - o.ry, o.cx + o.rx, o.cy + o.ry); }
        if (n instanceof Line) { Line o = (Line) n; return new RectF(Math.min(o.x1, o.x2), Math.min(o.y1, o.y2), Math.max(o.x1, o.x2), Math.max(o.y1, o.y2)); }
        if (n instanceof Polyline) return pointsBounds(((Polyline) n).points);
        if (n instanceof SvgModel.Path) {
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (PathCmd c : ((SvgModel.Path) n).cmds) {
                float[] v = c.nums;
                if (c.cmd == 'Z') continue;
                for (int i = 0; i + 1 < v.length; i += 2) {
                    minX = Math.min(minX, v[i]); maxX = Math.max(maxX, v[i]);
                    minY = Math.min(minY, v[i + 1]); maxY = Math.max(maxY, v[i + 1]);
                }
                if (c.cmd == 'M' || c.cmd == 'L' || c.cmd == 'A') { /* 二元组已处理 */ }
            }
            if (minX == Float.MAX_VALUE) return new RectF(0, 0, 1, 1);
            return new RectF(minX, minY, Math.max(maxX, minX + 1), Math.max(maxY, minY + 1));
        }
        if (n instanceof Text) { Text t = (Text) n; return new RectF(t.x, t.y - t.style.fontSize, t.x + 100, t.y); }
        return new RectF(0, 0, 1, 1);
    }

    private static RectF pointsBounds(float[] pts) {
        if (pts == null || pts.length < 2) return new RectF(0, 0, 1, 1);
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i + 1 < pts.length; i += 2) {
            minX = Math.min(minX, pts[i]); maxX = Math.max(maxX, pts[i]);
            minY = Math.min(minY, pts[i + 1]); maxY = Math.max(maxY, pts[i + 1]);
        }
        return new RectF(minX, minY, Math.max(maxX, minX + 1), Math.max(maxY, minY + 1));
    }

    private static Path pointsPath(float[] pts, boolean closed) {
        Path p = new Path();
        if (pts == null || pts.length < 2) return p;
        p.moveTo(pts[0], pts[1]);
        for (int i = 2; i + 1 < pts.length; i += 2) p.lineTo(pts[i], pts[i + 1]);
        if (closed) p.close();
        return p;
    }

    /** 把解析后的命令序列转为 Android Path（含椭圆弧） */
    private static Path buildPath(List<PathCmd> cmds) {
        Path p = new Path();
        float cx = 0, cy = 0, sx = 0, sy = 0;
        for (PathCmd c : cmds) {
            float[] v = c.nums;
            switch (c.cmd) {
                case 'M':
                    p.moveTo(v[0], v[1]); cx = sx = v[0]; cy = sy = v[1]; break;
                case 'L':
                    p.lineTo(v[0], v[1]); cx = v[0]; cy = v[1]; break;
                case 'C':
                    p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
                    cx = v[4]; cy = v[5]; break;
                case 'Q':
                    p.quadTo(v[0], v[1], v[2], v[3]); cx = v[2]; cy = v[3]; break;
                case 'A':
                    appendArc(p, cx, cy, v[0], v[1], v[2], v[3] != 0, v[4] != 0, v[5], v[6]);
                    cx = v[5]; cy = v[6]; break;
                case 'Z':
                    p.close(); cx = sx; cy = sy; break;
            }
        }
        return p;
    }

    /** SVG 椭圆弧 → Android arcTo（端点参数化转中心参数化，标准算法） */
    private static void appendArc(Path path, float x1, float y1, float rx, float ry,
                                  float angleDeg, boolean largeArc, boolean sweep, float x2, float y2) {
        rx = Math.abs(rx); ry = Math.abs(ry);
        if (rx < 0.0001f || ry < 0.0001f || (x1 == x2 && y1 == y2)) { path.lineTo(x2, y2); return; }
        double phi = Math.toRadians(angleDeg % 360);
        double cosPhi = Math.cos(phi), sinPhi = Math.sin(phi);
        double dx2 = (x1 - x2) / 2.0, dy2 = (y1 - y2) / 2.0;
        double x1p = cosPhi * dx2 + sinPhi * dy2;
        double y1p = -sinPhi * dx2 + cosPhi * dy2;
        double rx2 = rx * rx, ry2 = ry * ry;
        double x1p2 = x1p * x1p, y1p2 = y1p * y1p;
        double lambda = x1p2 / rx2 + y1p2 / ry2;
        if (lambda > 1) { double s = Math.sqrt(lambda); rx *= s; ry *= s; rx2 = rx * rx; ry2 = ry * ry; }
        double num = rx2 * ry2 - rx2 * y1p2 - ry2 * x1p2;
        double den = rx2 * y1p2 + ry2 * x1p2;
        double co = Math.sqrt(Math.max(0, num / den)) * (largeArc == sweep ? -1 : 1);
        double cxp = co * (rx * y1p / ry);
        double cyp = co * (-ry * x1p / rx);
        double cxp1 = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0;
        double cyp1 = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0;
        double v1x = (x1p - cxp) / rx, v1y = (y1p - cyp) / ry;
        double v2x = (-x1p - cxp) / rx, v2y = (-y1p - cyp) / ry;
        double theta1 = Math.atan2(v1y, v1x);
        double dtheta = Math.atan2(v1x * v2y - v1y * v2x, v1x * v2x + v1y * v2y);
        if (!sweep && dtheta > 0) dtheta -= 2 * Math.PI;
        if (sweep && dtheta < 0) dtheta += 2 * Math.PI;
        RectF oval = new RectF((float) (-rx), (float) (-ry), (float) rx, (float) ry);
        Path arc = new Path();
        arc.addArc(oval, (float) Math.toDegrees(theta1), (float) Math.toDegrees(dtheta));
        Matrix m = new Matrix();
        m.postRotate((float) angleDeg);
        m.postTranslate((float) cxp1, (float) cyp1);
        arc.transform(m);
        // 变换后弧的起点即为 (x1,y1)，直接追加即可保证路径连续
        path.addPath(arc);
    }

    private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    private SvgRenderer() {}
}
