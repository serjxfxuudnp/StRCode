package com.shuochen.local;

import android.util.Xml;

import com.shuochen.local.SvgModel.*;

import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量 SVG 解析器：把 SVG 文本解析为 {@link SvgModel.Doc}。
 * 支持 SVG 文本生图常用子集；解析失败抛异常，由上层回退或报错。
 */
final class SvgParser {

    /** 解析 SVG 字符串；不含 <svg 根> 时抛 IllegalArgumentException */
    static Doc parse(String svg) throws Exception {
        if (svg == null) throw new IllegalArgumentException("SVG 为空");
        // 去掉 XML 声明与前后杂项，定位 <svg
        int idx = svg.indexOf("<svg");
        if (idx < 0) throw new IllegalArgumentException("未找到 <svg> 根元素");
        String clean = svg.substring(idx);

        XmlPullParser p = Xml.newPullParser();
        p.setInput(new StringReader(clean));
        Doc doc = new Doc();
        p.next(); // START_DOCUMENT / first tag

        // 找到 svg 根
        while (p.getEventType() != XmlPullParser.START_TAG
                || !"svg".equalsIgnoreCase(local(p.getName()))) {
            if (p.next() == XmlPullParser.END_DOCUMENT) throw new IllegalArgumentException("无 svg 根");
        }
        parseRootAttrs(doc, p);
        // 先扫一遍 defs（渐变定义），再解析图形
        parseChildren(p, doc, doc.root, doc.gradients, new Style());

        // 兜底画布尺寸
        if (doc.width <= 0) doc.width = doc.vbWidth > 0 ? doc.vbWidth : 1024;
        if (doc.height <= 0) doc.height = doc.vbHeight > 0 ? doc.vbHeight : 1024;
        if (doc.vbWidth <= 0 || doc.vbHeight <= 0) {
            doc.minX = 0; doc.minY = 0; doc.vbWidth = doc.width; doc.vbHeight = doc.height;
        }
        return doc;
    }

    private static void parseRootAttrs(Doc doc, XmlPullParser p) {
        String vb = attr(p, "viewBox");
        if (vb != null) {
            float[] n = nums(vb);
            if (n.length >= 4) { doc.minX = n[0]; doc.minY = n[1]; doc.vbWidth = n[2]; doc.vbHeight = n[3]; }
        }
        doc.width = px(attr(p, "width"));
        doc.height = px(attr(p, "height"));
    }

    /** 递归解析子节点；self-closing 标签需特殊处理（XmlPullParser 对 <rect/> 仍发 START+END） */
    private static void parseChildren(XmlPullParser p, Doc doc, Group parent,
                                      java.util.Map<String, Gradient> gradients, Style inherited) throws Exception {
        int depth = 0;
        while (true) {
            int ev = p.getEventType();
            if (ev == XmlPullParser.END_DOCUMENT) break;
            if (ev == XmlPullParser.START_TAG) {
                String tag = local(p.getName()).toLowerCase(Locale.ROOT);
                Style style = applyStyle(inherited, p);
                Transform tf = parseTransform(attr(p, "transform"));

                if ("defs".equals(tag)) {
                    parseDefs(p, doc, gradients);
                    continue;
                }
                if ("g".equals(tag)) {
                    Group g = new Group(); g.style = style; g.transform = tf;
                    parent.children.add(g);
                    // 进入 g： consume 到 END_TAG
                    parseGroupInner(p, doc, g, gradients, style);
                    continue;
                }
                Node node = createNode(tag, p);
                if (node != null) {
                    node.style = style; node.transform = tf;
                    parent.children.add(node);
                }
                // 自闭合标签：XmlPullParser 仍会发 END_TAG，下面 END_TAG 分支跳过
                depth++;
            } else if (ev == XmlPullParser.END_TAG) {
                if (depth <= 0) return; // 回到调用者的父结束标签
                depth--;
                String tag = local(p.getName()).toLowerCase(Locale.ROOT);
                if ("svg".equals(tag) || "g".equals(tag)) {
                    if (depth == 0) { p.next(); return; }
                }
            }
            if (p.next() == XmlPullParser.END_DOCUMENT) break;
        }
    }

    /** 解析 <g>...</g> 内部：从当前 START_TAG(g) 走到其 END_TAG */
    private static void parseGroupInner(XmlPullParser p, Doc doc, Group g,
                                        java.util.Map<String, Gradient> gradients, Style style) throws Exception {
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            int ev = p.getEventType();
            if (ev == XmlPullParser.END_TAG && "g".equalsIgnoreCase(local(p.getName()))) {
                return; // 消耗掉 </g>
            }
            if (ev == XmlPullParser.START_TAG) {
                String tag = local(p.getName()).toLowerCase(Locale.ROOT);
                Style st = applyStyle(style, p);
                Transform tf = parseTransform(attr(p, "transform"));
                if ("g".equals(tag)) {
                    Group sub = new Group(); sub.style = st; sub.transform = tf;
                    g.children.add(sub);
                    parseGroupInner(p, doc, sub, gradients, st);
                } else if ("defs".equals(tag)) {
                    parseDefs(p, doc, gradients);
                } else {
                    Node node = createNode(tag, p);
                    if (node != null) { node.style = st; node.transform = tf; g.children.add(node); }
                }
            }
        }
    }

    /** 解析 <defs> 中的渐变；走到 </defs> */
    private static void parseDefs(XmlPullParser p, Doc doc,
                                  java.util.Map<String, Gradient> gradients) throws Exception {
        Gradient cur = null;
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            int ev = p.getEventType();
            if (ev == XmlPullParser.END_TAG && "defs".equalsIgnoreCase(local(p.getName()))) return;
            if (ev == XmlPullParser.START_TAG) {
                String tag = local(p.getName()).toLowerCase(Locale.ROOT);
                if ("lineargradient".equals(tag)) {
                    cur = new Gradient(); cur.radial = false;
                    cur.userSpace = "userSpaceOnUse".equalsIgnoreCase(attr(p, "gradientUnits"));
                    String id = attr(p, "id");
                    float[] n = nums(attr(p, "x1") + "," + attrOr(attr(p, "y1"), "0") + ","
                            + attrOr(attr(p, "x2"), "1") + "," + attrOr(attr(p, "y2"), "0"));
                    if (n.length >= 4) { cur.x1 = n[0]; cur.y1 = n[1]; cur.x2 = n[2]; cur.y2 = n[3]; }
                    if (id != null && !id.isEmpty()) { gradients.put(id, cur); parseStops(p, cur); }
                } else if ("radialgradient".equals(tag)) {
                    cur = new Gradient(); cur.radial = true;
                    cur.userSpace = "userSpaceOnUse".equalsIgnoreCase(attr(p, "gradientUnits"));
                    String id = attr(p, "id");
                    cur.cx = num(attrOr(attr(p, "cx"), "0.5"));
                    cur.cy = num(attrOr(attr(p, "cy"), "0.5"));
                    cur.r = num(attrOr(attr(p, "r"), "0.5"));
                    if (id != null && !id.isEmpty()) { gradients.put(id, cur); parseStops(p, cur); }
                }
            }
        }
    }

    private static void parseStops(XmlPullParser p, Gradient g) throws Exception {
        String gradTag = local(p.getName()).toLowerCase(Locale.ROOT);
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            int ev = p.getEventType();
            if (ev == XmlPullParser.END_TAG && gradTag.equalsIgnoreCase(local(p.getName()))) return;
            if (ev == XmlPullParser.START_TAG && "stop".equalsIgnoreCase(local(p.getName()))) {
                Stop s = new Stop();
                String off = attr(p, "offset");
                if (off != null) {
                    if (off.endsWith("%")) s.offset = num(off.substring(0, off.length() - 1)) / 100f;
                    else s.offset = num(off);
                }
                String sc = attr(p, "stop-color");
                Integer col = SvgColor.parse(sc != null ? sc : "#000000");
                s.color = col == null ? 0xFF000000 : col;
                String so = attr(p, "stop-opacity");
                if (so != null) s.opacity = num(so);
                String style = attr(p, "style");
                if (style != null) {
                    String c2 = cssValue(style, "stop-color"); if (c2 != null) { Integer cc = SvgColor.parse(c2); if (cc != null) s.color = cc; }
                    String o2 = cssValue(style, "stop-opacity"); if (o2 != null) s.opacity = num(o2);
                }
                g.stops.add(s);
            }
        }
    }

    private static Node createNode(String tag, XmlPullParser p) {
        switch (tag) {
            case "rect": {
                Rect r = new Rect();
                r.x = num(attrOr(attr(p, "x"), "0")); r.y = num(attrOr(attr(p, "y"), "0"));
                r.w = num(attrOr(attr(p, "width"), "0")); r.h = num(attrOr(attr(p, "height"), "0"));
                String rx = attr(p, "rx"), ry = attr(p, "ry");
                r.rx = num(rx != null ? rx : (ry != null ? ry : "0"));
                r.ry = num(ry != null ? ry : (rx != null ? rx : "0"));
                return r;
            }
            case "circle": {
                Circle o = new Circle();
                o.cx = num(attrOr(attr(p, "cx"), "0")); o.cy = num(attrOr(attr(p, "cy"), "0"));
                o.r = num(attrOr(attr(p, "r"), "0"));
                return o;
            }
            case "ellipse": {
                Ellipse o = new Ellipse();
                o.cx = num(attrOr(attr(p, "cx"), "0")); o.cy = num(attrOr(attr(p, "cy"), "0"));
                o.rx = num(attrOr(attr(p, "rx"), "0")); o.ry = num(attrOr(attr(p, "ry"), "0"));
                return o;
            }
            case "line": {
                Line o = new Line();
                o.x1 = num(attrOr(attr(p, "x1"), "0")); o.y1 = num(attrOr(attr(p, "y1"), "0"));
                o.x2 = num(attrOr(attr(p, "x2"), "0")); o.y2 = num(attrOr(attr(p, "y2"), "0"));
                return o;
            }
            case "polyline": case "polygon": {
                Polyline o = new Polyline();
                o.points = nums(attrOr(attr(p, "points"), ""));
                o.closed = "polygon".equals(tag);
                return o;
            }
            case "path": {
                Path o = new Path();
                o.cmds = parsePath(attrOr(attr(p, "d"), ""));
                return o;
            }
            case "text": {
                Text o = new Text();
                o.x = num(attrOr(attr(p, "x"), "0")); o.y = num(attrOr(attr(p, "y"), "0"));
                return o;
            }
            default: return null;
        }
    }

    /** 样式继承：先拷贝父样式，再套用本节点的 presentation 属性与 style 内联 */
    private static Style applyStyle(Style parent, XmlPullParser p) {
        Style s = parent.copy();
        setStyleFrom(s, attr(p, "fill"), attr(p, "stroke"), attr(p, "stroke-width"),
                attr(p, "opacity"), attr(p, "fill-opacity"), attr(p, "stroke-opacity"),
                attr(p, "stroke-linecap"), attr(p, "stroke-linejoin"),
                attr(p, "font-size"), attr(p, "font-weight"), attr(p, "text-anchor"), attr(p, "font-family"),
                attr(p, "stroke-dasharray"), attr(p, "letter-spacing"));
        String css = attr(p, "style");
        if (css != null) {
            setStyleFrom(s, cssValue(css, "fill"), cssValue(css, "stroke"), cssValue(css, "stroke-width"),
                    cssValue(css, "opacity"), cssValue(css, "fill-opacity"), cssValue(css, "stroke-opacity"),
                    cssValue(css, "stroke-linecap"), cssValue(css, "stroke-linejoin"),
                    cssValue(css, "font-size"), cssValue(css, "font-weight"), cssValue(css, "text-anchor"),
                    cssValue(css, "font-family"), cssValue(css, "stroke-dasharray"), cssValue(css, "letter-spacing"));
        }
        return s;
    }

    private static void setStyleFrom(Style s, String fill, String stroke, String sw,
                                     String op, String fo, String so, String cap, String join,
                                     String fs, String fw, String anchor, String family,
                                     String dash, String ls) {
        if (fill != null) s.fill = fill.trim();
        if (stroke != null) s.stroke = stroke.trim().isEmpty() ? null : stroke.trim();
        if (sw != null) s.strokeWidth = px(sw);
        if (op != null) s.opacity = num(op);
        if (fo != null) s.fillOpacity = num(fo);
        if (so != null) s.strokeOpacity = num(so);
        if (cap != null) s.strokeLinecap = cap.trim();
        if (join != null) s.strokeLinejoin = join.trim();
        if (fs != null) s.fontSize = px(fs);
        if (fw != null) s.fontWeight = fw.trim();
        if (anchor != null) s.textAnchor = anchor.trim();
        if (family != null) s.fontFamily = family.trim();
        if (dash != null && !dash.trim().isEmpty() && !"none".equalsIgnoreCase(dash.trim())) s.strokeDasharray = dash.trim();
        if (ls != null) s.letterSpacing = num(ls);
    }

    /** transform="translate(x y) scale(x y) rotate(a cx cy)" */
    private static Transform parseTransform(String v) {
        Transform t = new Transform();
        if (v == null) return t;
        Matcher m = Pattern.compile("(translate|scale|rotate|matrix)\\s*\\(([^)]*)\\)").matcher(v);
        while (m.find()) {
            String fn = m.group(1).toLowerCase(Locale.ROOT);
            float[] n = nums(m.group(2));
            if ("translate".equals(fn) && n.length >= 1) {
                t.translateX = n[0]; if (n.length >= 2) t.translateY = n[1];
            } else if ("scale".equals(fn) && n.length >= 1) {
                t.scaleX = n[0]; t.scaleY = n.length >= 2 ? n[1] : n[0];
            } else if ("rotate".equals(fn) && n.length >= 1) {
                t.rotateDeg = n[0];
                if (n.length >= 3) { t.pivotX = n[1]; t.pivotY = n[2]; }
            }
        }
        return t;
    }

    /** 解析 path d 属性为绝对坐标命令序列 */
    private static List<PathCmd> parsePath(String d) {
        List<PathCmd> out = new ArrayList<>();
        if (d == null || d.trim().isEmpty()) return out;
        Matcher tok = Pattern.compile("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\\d*\\.\\d+|\\d+\\.?\\d*)(?:[eE][-+]?\\d+)?").matcher(d);
        List<String> toks = new ArrayList<>();
        while (tok.find()) toks.add(tok.group());

        int i = 0;
        char prevCmd = 0;
        float cx = 0, cy = 0, sx = 0, sy = 0; // 当前点、子路径起点
        float lastCubicCx = 0, lastCubicCy = 0, lastQuadCx = 0, lastQuadCy = 0;
        int[] counts = {'M', 2};
        while (i < toks.size()) {
            String t = toks.get(i);
            char c = t.charAt(0);
            boolean isCmd = t.length() == 1 && Character.isLetter(c);
            char cmd;
            if (isCmd) { cmd = c; i++; }
            else { cmd = prevCmd; if (cmd == 0) break; }
            if (cmd == 'M' || cmd == 'm') {
                if (i + 1 >= toks.size()) break;
                float x = num(toks.get(i)), y = num(toks.get(i + 1)); i += 2;
                if (Character.isLowerCase(cmd)) { x += cx; y += cy; }
                cx = sx = x; cy = sy = y;
                out.add(new PathCmd('M', new float[]{x, y}));
                cmd = Character.isLowerCase(cmd) ? 'l' : 'L'; // 后续隐式 L
            } else if (cmd == 'L' || cmd == 'l') {
                if (i + 1 >= toks.size()) break;
                float x = num(toks.get(i)), y = num(toks.get(i + 1)); i += 2;
                if (Character.isLowerCase(cmd)) { x += cx; y += cy; }
                cx = x; cy = y; out.add(new PathCmd('L', new float[]{x, y}));
            } else if (cmd == 'H' || cmd == 'h') {
                if (i >= toks.size()) break;
                float x = num(toks.get(i++)); if (Character.isLowerCase(cmd)) x += cx;
                cx = x; out.add(new PathCmd('L', new float[]{cx, cy}));
            } else if (cmd == 'V' || cmd == 'v') {
                if (i >= toks.size()) break;
                float y = num(toks.get(i++)); if (Character.isLowerCase(cmd)) y += cy;
                cy = y; out.add(new PathCmd('L', new float[]{cx, cy}));
            } else if (cmd == 'C' || cmd == 'c') {
                if (i + 5 >= toks.size()) break;
                float x1 = num(toks.get(i)), y1 = num(toks.get(i + 1));
                float x2 = num(toks.get(i + 2)), y2 = num(toks.get(i + 3));
                float x = num(toks.get(i + 4)), y = num(toks.get(i + 5)); i += 6;
                if (Character.isLowerCase(cmd)) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                lastCubicCx = x2; lastCubicCy = y2; cx = x; cy = y;
                out.add(new PathCmd('C', new float[]{x1, y1, x2, y2, x, y}));
            } else if (cmd == 'S' || cmd == 's') {
                if (i + 3 >= toks.size()) break;
                float x2 = num(toks.get(i)), y2 = num(toks.get(i + 1));
                float x = num(toks.get(i + 2)), y = num(toks.get(i + 3)); i += 4;
                if (Character.isLowerCase(cmd)) { x2 += cx; y2 += cy; x += cx; y += cy; }
                float x1 = 2 * cx - lastCubicCx, y1 = 2 * cy - lastCubicCy;
                lastCubicCx = x2; lastCubicCy = y2; cx = x; cy = y;
                out.add(new PathCmd('C', new float[]{x1, y1, x2, y2, x, y}));
            } else if (cmd == 'Q' || cmd == 'q') {
                if (i + 3 >= toks.size()) break;
                float qx = num(toks.get(i)), qy = num(toks.get(i + 1));
                float x = num(toks.get(i + 2)), y = num(toks.get(i + 3)); i += 4;
                if (Character.isLowerCase(cmd)) { qx += cx; qy += cy; x += cx; y += cy; }
                lastQuadCx = qx; lastQuadCy = qy; cx = x; cy = y;
                out.add(new PathCmd('Q', new float[]{qx, qy, x, y}));
            } else if (cmd == 'T' || cmd == 't') {
                if (i + 1 >= toks.size()) break;
                float x = num(toks.get(i)), y = num(toks.get(i + 1)); i += 2;
                if (Character.isLowerCase(cmd)) { x += cx; y += cy; }
                float qx = 2 * cx - lastQuadCx, qy = 2 * cy - lastQuadCy;
                lastQuadCx = qx; lastQuadCy = qy; cx = x; cy = y;
                out.add(new PathCmd('Q', new float[]{qx, qy, x, y}));
            } else if (cmd == 'A' || cmd == 'a') {
                if (i + 6 >= toks.size()) break;
                float rx = num(toks.get(i)), ry = num(toks.get(i + 1));
                float rot = num(toks.get(i + 2));
                boolean large = "1".equals(toks.get(i + 3)), sweep = "1".equals(toks.get(i + 4));
                float x = num(toks.get(i + 5)), y = num(toks.get(i + 6)); i += 7;
                if (Character.isLowerCase(cmd)) { x += cx; y += cy; }
                out.add(new PathCmd('A', new float[]{rx, ry, rot, large ? 1 : 0, sweep ? 1 : 0, x, y}));
                cx = x; cy = y;
            } else if (cmd == 'Z' || cmd == 'z') {
                out.add(new PathCmd('Z', new float[0]));
                cx = sx; cy = sy;
            } else { i++; }
            prevCmd = cmd;
        }
        return out;
    }

    // ---------- 工具方法 ----------
    private static String local(String name) {
        int i = name.indexOf(':'); return i >= 0 ? name.substring(i + 1) : name;
    }
    private static String attr(XmlPullParser p, String name) {
        for (int i = 0; i < p.getAttributeCount(); i++) {
            if (name.equalsIgnoreCase(local(p.getAttributeName(i)))) return p.getAttributeValue(i);
        }
        return null;
    }
    private static String attrOr(String v, String def) { return v == null ? def : v; }
    private static float num(String v) {
        if (v == null) return 0;
        try { return Float.parseFloat(v.trim()); } catch (Exception e) { return 0; }
    }
    private static float px(String v) {
        if (v == null) return 0;
        v = v.trim();
        try {
            if (v.endsWith("px")) return Float.parseFloat(v.substring(0, v.length() - 2));
            if (v.endsWith("pt")) return Float.parseFloat(v.substring(0, v.length() - 2)) * 1.333f;
            if (v.endsWith("%")) return Float.parseFloat(v.substring(0, v.length() - 1));
            return Float.parseFloat(v);
        } catch (Exception e) { return 0; }
    }
    private static float[] nums(String s) {
        if (s == null) return new float[0];
        Matcher m = Pattern.compile("[-+]?(?:\\d*\\.\\d+|\\d+\\.?\\d*)(?:[eE][-+]?\\d+)?").matcher(s);
        List<Float> out = new ArrayList<>();
        while (m.find()) { try { out.add(Float.parseFloat(m.group())); } catch (Exception ignored) { } }
        float[] a = new float[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }
    private static String cssValue(String style, String key) {
        if (style == null) return null;
        for (String part : style.split(";")) {
            int i = part.indexOf(':'); if (i < 0) continue;
            if (part.substring(0, i).trim().equalsIgnoreCase(key)) return part.substring(i + 1).trim();
        }
        return null;
    }

    private SvgParser() {}
}
