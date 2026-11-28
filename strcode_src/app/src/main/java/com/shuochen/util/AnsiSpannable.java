package com.shuochen.util;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 终端 ANSI 转义序列 → Android Spannable 彩色文本。
 *
 * 像电脑终端一样给命令/输出上色：解析 SGR 序列（\u001b[…m），
 * 支持 16 色、256 色、24 位 RGB、粗体、斜体、下划线、暗色、前景/背景色。
 * 其它 CSI 控制序列（清屏、隐藏光标等）直接吞掉，不显示乱码。
 *
 * 两个终端（AI 命令会话弹窗 / 设置终端）共用此渲染器。
 */
public final class AnsiSpannable {

    private AnsiSpannable() { }

    /** ESC [ 参数 结束符。参数只允许数字/分号/?，结束符为 @~ 之间的字母或符号 */
    private static final Pattern CSI = Pattern.compile("\u001b\\[([0-9;?]*)([a-zA-Z@-~])");

    /** 标准 16 色前景（深色终端底 #0B0F14 上的经典 xterm 配色） */
    private static final int[] FG = {
            0xFF4A4A4A, 0xFFF05B5B, 0xFF56CE6A, 0xFFF0CE57,
            0xFF5B9EFF, 0xFFCE79E8, 0xFF4BC8D6, 0xFFD6DEE8
    };
    /** 亮色前景（90-97） */
    private static final int[] FG_BRIGHT = {
            0xFF8B949E, 0xFFFF7B72, 0xFF7EE787, 0xFFFFE27B,
            0xFF79C0FF, 0xFFD2A8FF, 0xFF7DD3FC, 0xFFFFFFFF
    };
    /** 标准 16 色背景（40-47）：偏暗，保证其上的浅色文字可读 */
    private static final int[] BG = {
            0xFF1C1C1C, 0xFF6E2B2B, 0xFF1E5E2E, 0xFF6E5A1E,
            0xFF1E3E6E, 0xFF5E2B5E, 0xFF1E5E6E, 0xFF2E3338
    };
    /** 亮色背景（100-107） */
    private static final int[] BG_BRIGHT = {
            0xFF4A4A4A, 0xFF8E3B3B, 0xFF3E7E3E, 0xFF8E7A3E,
            0xFF3E5E8E, 0xFF7E3B7E, 0xFF3E7E8E, 0xFF5A6068
    };
    /** 256 色立方体 6 级灰度 */
    private static final int[] CUBE = {0, 95, 135, 175, 215, 255};

    /** 当前生效的 SGR 样式状态 */
    private static final class State {
        Integer fg, bg;
        boolean bold, italic, underline, dim;
        State(int defaultFg) { fg = defaultFg; }
        void reset(int defaultFg) {
            fg = defaultFg; bg = null;
            bold = italic = underline = dim = false;
        }
    }

    /**
     * 用 ANSI 颜色 code 包裹文本，例如 wrap(96, "$ ls") → 亮青色命令。
     * 常在拼接命令/状态时使用，交由 render 统一解析。
     */
    public static String wrap(int code, String text) {
        return "\u001b[" + code + "m" + (text == null ? "" : text) + "\u001b[0m";
    }

    /** 把带 ANSI 转义的文本渲染成 Spanned；defaultFg 为无颜色时的默认前景 */
    public static Spanned render(String text, int defaultFg) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (text == null || text.isEmpty()) return out;

        Matcher m = CSI.matcher(text);
        State st = new State(defaultFg);
        int last = 0;
        while (m.find()) {
            appendStyled(out, text.substring(last, m.start()), st);
            char fin = m.group(2).charAt(0);
            String params = m.group(1);
            if (fin == 'm') applySgr(params, defaultFg, st);
            // 其它 CSI（清屏/光标控制等）什么都不做，仅吞掉转义序列本身
            last = m.end();
        }
        appendStyled(out, text.substring(last), st);
        return out;
    }

    private static void appendStyled(SpannableStringBuilder out, String seg, State st) {
        if (seg == null || seg.isEmpty()) return;
        int start = out.length();
        out.append(seg);
        int end = out.length();
        int flag = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        if (st.fg != null) out.setSpan(new ForegroundColorSpan(st.fg), start, end, flag);
        if (st.bg != null) out.setSpan(new BackgroundColorSpan(st.bg), start, end, flag);
        if (st.bold) out.setSpan(new StyleSpan(Typeface.BOLD), start, end, flag);
        if (st.italic) out.setSpan(new StyleSpan(Typeface.ITALIC), start, end, flag);
        if (st.underline) out.setSpan(new UnderlineSpan(), start, end, flag);
        if (st.dim) out.setSpan(new RelativeSizeSpan(0.92f), start, end, flag);
    }

    private static void applySgr(String params, int defaultFg, State st) {
        if (params == null || params.isEmpty() || params.equals("0")) {
            st.reset(defaultFg);
            return;
        }
        if (params.indexOf('?') >= 0) return; // 私有模式，忽略
        String[] parts = params.split(";", -1);
        int i = 0;
        while (i < parts.length) {
            int code = parseInt(parts[i], -1);
            if (code >= 0) {
                switch (code) {
                    case 0: st.reset(defaultFg); break;
                    case 1: st.bold = true; break;
                    case 2: st.dim = true; break;
                    case 3: st.italic = true; break;
                    case 4: st.underline = true; break;
                    case 22: st.bold = false; st.dim = false; break;
                    case 23: st.italic = false; break;
                    case 24: st.underline = false; break;
                    case 39: st.fg = defaultFg; break;
                    case 49: st.bg = null; break;
                    case 38:
                    case 48: {
                        int mode = i + 1 < parts.length ? parseInt(parts[i + 1], -1) : -1;
                        if (mode == 5 && i + 2 < parts.length) {          // 256 色
                            int n = parseInt(parts[i + 2], -1);
                            int col = xterm256(n);
                            if (code == 38) st.fg = col; else st.bg = col;
                            i += 2;
                        } else if (mode == 2 && i + 4 < parts.length) {   // 24 位 RGB
                            int r = parseInt(parts[i + 2], 0);
                            int g = parseInt(parts[i + 3], 0);
                            int b = parseInt(parts[i + 4], 0);
                            int col = 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
                            if (code == 38) st.fg = col; else st.bg = col;
                            i += 4;
                        }
                        break;
                    }
                    default:
                        if (code >= 30 && code <= 37) st.fg = FG[code - 30];
                        else if (code >= 90 && code <= 97) st.fg = FG_BRIGHT[code - 90];
                        else if (code >= 40 && code <= 47) st.bg = BG[code - 40];
                        else if (code >= 100 && code <= 107) st.bg = BG_BRIGHT[code - 100];
                        break;
                }
            }
            i++;
        }
    }

    private static int parseInt(String s, int def) {
        if (s == null || s.isEmpty()) return def;
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    private static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

    private static int xterm256(int n) {
        if (n < 0) return 0xFFC9D1D9;
        if (n < 16) return (n < 8 ? FG : FG_BRIGHT)[n % 8];
        if (n <= 231) {
            int v = n - 16;
            int r = CUBE[v / 36], g = CUBE[(v % 36) / 6], b = CUBE[v % 6];
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        if (n <= 255) {
            int g = 8 + (n - 232) * 10;
            return 0xFF000000 | (g << 16) | (g << 8) | g;
        }
        return 0xFFC9D1D9;
    }

    /**
     * 只保留文本最后 maxLines 行（按 \n 切分，会保留行内 ANSI 转义）。
     * 用于 AI 命令行会话「最多显示 N 行」限制。
     */
    public static String keepLastLines(String s, int maxLines) {
        if (s == null || maxLines <= 0) return "";
        String[] lines = s.split("\n", -1);
        if (lines.length <= maxLines) return s;
        StringBuilder sb = new StringBuilder();
        for (int i = lines.length - maxLines; i < lines.length; i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(lines[i]);
        }
        return sb.toString();
    }
}
