package com.shuochen.local;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** SVG 颜色解析：#RGB / #RRGGBB / #RRGGBBAA / rgb() / rgba() / hsl() / 常见命名色 → ARGB int。 */
final class SvgColor {

    private static final Map<String, Integer> NAMED = new HashMap<>();
    static {
        NAMED.put("black", 0xFF000000); NAMED.put("white", 0xFFFFFFFF);
        NAMED.put("red", 0xFFFF0000);   NAMED.put("green", 0xFF008000);
        NAMED.put("lime", 0xFF00FF00);  NAMED.put("blue", 0xFF0000FF);
        NAMED.put("yellow", 0xFFFFFF00);NAMED.put("cyan", 0xFF00FFFF);
        NAMED.put("aqua", 0xFF00FFFF);  NAMED.put("magenta", 0xFFFF00FF);
        NAMED.put("fuchsia", 0xFFFF00FF);NAMED.put("orange", 0xFFFFA500);
        NAMED.put("purple", 0xFF800080);NAMED.put("pink", 0xFFFFC0CB);
        NAMED.put("brown", 0xFFA52A2A); NAMED.put("gray", 0xFF808080);
        NAMED.put("grey", 0xFF808080);  NAMED.put("silver", 0xFFC0C0C0);
        NAMED.put("maroon", 0xFF800000);NAMED.put("navy", 0xFF000080);
        NAMED.put("teal", 0xFF008080);  NAMED.put("olive", 0xFF808000);
        NAMED.put("gold", 0xFFFFD700);  NAMED.put("indigo", 0xFF4B0082);
        NAMED.put("violet", 0xFFEE82EE);NAMED.put("coral", 0xFFFF7F50);
        NAMED.put("turquoise", 0xFF40E0D0);NAMED.put("salmon", 0xFFFA8072);
        NAMED.put("transparent", 0x00000000);
    }

    /** 解析失败返回 null（由调用方决定回退色） */
    static Integer parse(String s) {
        if (s == null) return null;
        s = s.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || "none".equals(s)) return null;
        try {
            if (s.charAt(0) == '#') {
                String h = s.substring(1);
                if (h.length() == 3) {
                    int r = hex(h.charAt(0)) * 17, g = hex(h.charAt(1)) * 17, b = hex(h.charAt(2)) * 17;
                    return 0xFF000000 | (r << 16) | (g << 8) | b;
                }
                if (h.length() == 6) return 0xFF000000 | (Integer.parseInt(h, 16));
                if (h.length() == 8) {
                    long v = Long.parseLong(h, 16);
                    int a = (int) ((v >> 24) & 0xFF);
                    int rgb = (int) (v & 0xFFFFFF);
                    return (a << 24) | rgb; // SVG #RRGGBBAA
                }
                return null;
            }
            if (s.startsWith("rgb")) {
                int p0 = s.indexOf('('), p1 = s.lastIndexOf(')');
                if (p0 < 0 || p1 < 0) return null;
                String inside = s.substring(p0 + 1, p1).replace('%', ' ');
                String[] parts = inside.split("[,\\s]+");
                int r = pctOr255(parts[0]), g = pctOr255(parts[1]), b = pctOr255(parts[2]);
                int a = parts.length > 3 ? alpha(parts[3]) : 0xFF;
                return (a << 24) | (r << 16) | (g << 8) | b;
            }
            if (s.startsWith("hsl")) {
                int p0 = s.indexOf('('), p1 = s.lastIndexOf(')');
                if (p0 < 0 || p1 < 0) return null;
                String inside = s.substring(p0 + 1, p1);
                String[] parts = inside.split(",");
                float h = Float.parseFloat(parts[0].trim());
                float sat = Float.parseFloat(parts[1].trim().replace("%", "")) / 100f;
                float lig = Float.parseFloat(parts[2].trim().replace("%", "")) / 100f;
                int a = parts.length > 3 ? alpha(parts[3].trim()) : 0xFF;
                return (a << 24) | (0xFFFFFF & hsl(h, sat, lig));
            }
            Integer named = NAMED.get(s);
            if (named != null) return named;
        } catch (Throwable ignored) { }
        return null;
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        return 0;
    }

    private static int pctOr255(String v) {
        float f = Float.parseFloat(v);
        int n = (int) Math.round(f <= 1f && v.contains(".") ? f * 255f : f);
        return Math.max(0, Math.min(255, n));
    }

    private static int alpha(String v) {
        float f;
        if (v.endsWith("%")) f = Float.parseFloat(v.substring(0, v.length() - 1)) / 100f;
        else f = Float.parseFloat(v);
        return Math.max(0, Math.min(255, Math.round(f * 255f)));
    }

    private static int hsl(float h, float s, float l) {
        h = ((h % 360) + 360) % 360 / 360f;
        float r, g, b;
        if (s == 0) { r = g = b = l; }
        else {
            float q = l < 0.5f ? l * (1 + s) : l + s - l * s;
            float p = 2 * l - q;
            r = hue(p, q, h + 1f / 3); g = hue(p, q, h); b = hue(p, q, h - 1f / 3);
        }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }

    private static float hue(float p, float q, float t) {
        if (t < 0) t += 1; if (t > 1) t -= 1;
        if (t < 1f / 6) return p + (q - p) * 6 * t;
        if (t < 1f / 2) return q;
        if (t < 2f / 3) return p + (q - p) * (2f / 3 - t) * 6;
        return p;
    }

    private SvgColor() {}
}
