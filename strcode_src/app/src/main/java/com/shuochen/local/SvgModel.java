package com.shuochen.local;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 轻量 SVG 数据模型（供本地生图使用）。
 * 只保留本项目渲染器支持的最小子集：图元 + 样式 + 渐变 + 变换。
 * 纯数据，无 Android 依赖，便于单元测试。
 */
final class SvgModel {

    /** 文档：viewBox + 渐变定义 + 根分组 */
    static final class Doc {
        float minX = 0, minY = 0, vbWidth = 0, vbHeight = 0; // viewBox
        float width = 0, height = 0;                         // 目标画布像素
        final Map<String, Gradient> gradients = new HashMap<>();
        final Group root = new Group();
    }

    /** 样式：填充 / 描边 / 透明度 / 字体 */
    static final class Style {
        String fill = "#000000";       // 颜色字符串，可能是 url(#id)
        String stroke = null;          // null 表示不描边
        float strokeWidth = 1f;
        float opacity = 1f;
        float fillOpacity = 1f;
        float strokeOpacity = 1f;
        String strokeLinecap = "butt";  // butt / round / square
        String strokeLinejoin = "miter";// miter / round / bevel
        float fontSize = 16f;
        String fontWeight = "normal";
        String textAnchor = "start";    // start / middle / end
        String fontFamily = "sans-serif";
        String strokeDasharray = null;  // 虚线，如 "8 4"
        float letterSpacing = 0f;       // 字间距

        Style copy() {
            Style s = new Style();
            s.fill = fill; s.stroke = stroke; s.strokeWidth = strokeWidth;
            s.opacity = opacity; s.fillOpacity = fillOpacity; s.strokeOpacity = strokeOpacity;
            s.strokeLinecap = strokeLinecap; s.strokeLinejoin = strokeLinejoin;
            s.fontSize = fontSize; s.fontWeight = fontWeight; s.textAnchor = textAnchor;
            s.fontFamily = fontFamily;
            s.strokeDasharray = strokeDasharray; s.letterSpacing = letterSpacing;
            return s;
        }
    }

    /** 渐变停靠点 */
    static final class Stop {
        float offset;      // 0..1
        int color;         // ARGB
        float opacity = 1f;
    }

    /** 渐变定义 */
    static final class Gradient {
        boolean radial = false;
        // 线性渐变端点（默认对象包围盒 0..1，渲染器按比例映射到图元包围盒）
        float x1 = 0, y1 = 0, x2 = 1, y2 = 0;
        // 径向渐变圆心与半径（对象包围盒比例）
        float cx = 0.5f, cy = 0.5f, r = 0.5f;
        boolean userSpace = false; // gradientUnits=userSpaceOnUse
        final List<Stop> stops = new ArrayList<>();
    }

    /** 变换 */
    static final class Transform {
        float translateX = 0, translateY = 0;
        float scaleX = 1, scaleY = 1;
        float rotateDeg = 0, pivotX = 0, pivotY = 0; // rotate(a) 或 rotate(a cx cy)
        boolean identity() {
            return translateX == 0 && translateY == 0 && scaleX == 1 && scaleY == 1 && rotateDeg == 0;
        }
    }

    /** 图元基类 */
    static abstract class Node {
        Style style = new Style();
        Transform transform = new Transform();
    }

    /** 分组 */
    static final class Group extends Node {
        final List<Node> children = new ArrayList<>();
    }

    static final class Rect extends Node {
        float x, y, w, h, rx, ry;
    }

    static final class Circle extends Node {
        float cx, cy, r;
    }

    static final class Ellipse extends Node {
        float cx, cy, rx, ry;
    }

    static final class Line extends Node {
        float x1, y1, x2, y2;
    }

    static final class Polyline extends Node {
        float[] points;
        boolean closed; // polygon 为 true
    }

    static final class Text extends Node {
        float x, y;
        String content = "";
    }

    /**
     * 路径：用一系列命令描述，避免在此引入 Android Path，便于解析与测试。
     * cmd 取值：M/L/H/V/C/S/Q/T/A/Z（大写绝对，小写相对在解析时已转绝对）
     * nums 为每个命令所需的参数数组，扁平存放。
     */
    static final class Path extends Node {
        List<PathCmd> cmds = new ArrayList<>();
    }

    static final class PathCmd {
        char cmd;
        float[] nums;
        PathCmd(char cmd, float[] nums) { this.cmd = cmd; this.nums = nums; }
    }

    private SvgModel() {}
}
