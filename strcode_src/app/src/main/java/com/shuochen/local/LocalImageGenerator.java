package com.shuochen.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.shuochen.util.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 本地生图：让「推理模型」生成结构化 SVG 绘图指令，再由设备本地的
 * {@link SvgParser} + {@link SvgRenderer} 渲染成 PNG。
 *
 * 不依赖任何云端生图 API / 生图大模型 —— 一个普通推理模型即可，
 * 图像的实际生成（光栅化）100% 在设备本地完成。
 *
 * v2：支持完整可调参数体系（尺寸/比例、背景色与透明度、主色/辅色/点缀色、
 * 配色方案、风格、线条、渐变、光影、纹理、细节密度、对称、文字等），
 * 参数既注入 system prompt 引导模型，也在渲染层真正生效。
 */
final class LocalImageGenerator {

    /** 本地生图调用推理模型 API 重试 5 次仍失败：携带原报错，供上层转成红色报错终态 */
    static final class ImageApiRetryExhausted extends Exception {
        ImageApiRetryExhausted(String msg) { super(msg); }
    }

    /** 本地生图重试提示回调：由引擎注入，用于把"接口报错重试中"提示送到聊天界面 */
    private static volatile RetryNotifier retryNotifier = null;
    public interface RetryNotifier {
        void onRetry(int attempt, int max, String reason);
    }
    static void setRetryNotifier(RetryNotifier n) { retryNotifier = n; }

    /** 生成结果 */
    static final class Result {
        File file;
        String svg;   // 模型产出的 SVG（便于排查）
    }

    /**
     * 生图参数。所有参数都有合理默认值；字段来自工具调用 JSON。
     * 既用于拼装 system prompt（语义类），也用于渲染后处理（数值类）。
     */
    static final class Options {
        // 尺寸与比例
        String ratio = "1:1";
        int width = 0;               // >0 时优先于 ratio
        int height = 0;
        int quality = 1024;          // 目标分辨率（长边），256..2048
        // 背景与透明度
        String background = "";      // 背景色，空=默认；"transparent"=透明
        float backgroundOpacity = 1f;
        float opacity = 1f;          // 整体不透明度 0..1
        // 配色
        String palette = "";         // 配色方案名，如 暖色/冷色/莫兰迪/赛博朋克
        String primaryColor = "";    // 主色
        String secondaryColor = "";  // 辅色
        String accentColor = "";     // 点缀色
        float primaryColorOpacity = -1f;   // 各颜色透明度 -1=未设置，0..1 生效
        float secondaryColorOpacity = -1f;
        float accentColorOpacity = -1f;
        int colorCount = 0;          // 用色数量上限
        boolean colorBold = false;   // 高饱和鲜艳
        boolean colorMuted = false;  // 低饱和柔和
        // 覆盖蒙版与图层顺序
        String overlayColor = "";    // 叠加在画面之上的颜色
        float overlayOpacity = 0.3f; // 蒙版强度 0..1
        String layerOrder = "";      // 前后覆盖顺序描述
        // 风格与质感
        String style = "";           // 扁平/写实/水彩/油画/像素/线稿/3D/国风...
        String mood = "";            // 氛围：明亮/暗黑/梦幻/复古/科技...
        String lighting = "";        // 光影：柔光/逆光/霓虹/体积光...
        String texture = "";         // 纹理：噪点/颗粒/网格/纸张/无
        String gradient = "";        // 渐变：线性/径向/多色/无
        // 线条与形状
        String lineStyle = "";       // 描边风格：描边/无描边/手绘/粗犷/精细
        float strokeWidth = 0f;      // 描边粗细 >0 生效
        String shapes = "";          // 形状：几何/圆润/尖锐/有机
        // 构图与细节
        String composition = "";     // 构图：居中/对称/三分法/留白/满版
        String complexity = "";      // 繁简：极简/简约/适中/精细/繁复
        boolean symmetry = false;    // 对称
        boolean centered = false;    // 主体居中
        // 文字与图层
        String text = "";            // 画面内文字（可选）
        String fontStyle = "";       // 字体风格
        int layers = 0;              // 图层数提示
        boolean grain = false;       // 颗粒感

        // ===== v3 全量参数：输出与尺寸 =====
        String format = "png";        // png / jpg / webp
        String filename = "";         // 自定义文件名（不含扩展名）
        int padding = 0;              // 四周留白像素
        int renderScale = 1;          // 超采样倍数 1..3（先大后缩，更平滑）
        boolean antialias = true;     // 抗锯齿（渲染层默认开，仅作语义提示）
        boolean returnSvg = false;    // 是否把 SVG 源码回写到结果 data
        int variants = 1;             // 一次生成张数 1..4
        // 背景增强
        String backgroundStyle = "";  // solid/linear/radial/checkerboard
        float backgroundGradientAngle = 0f;
        String backgroundPattern = "";// 网格/点阵/条纹/波点
        boolean checkerboardPreview = false;
        // 颜色硬生效（ImageFx）
        float saturation = 1f;        // 0..2
        float brightness = 0f;        // -1..1
        float contrast = 1f;          // 0..2
        float hueShift = 0f;          // 0..360
        float colorTemperature = 0f;  // -1..1 暖+/冷-
        int colorBlind = 0;           // 0无/1红盲/2绿盲/3蓝盲
        String duotone = "";          // "色1,色2" 双色调
        String gradientMap = "";      // "色1,色2,色3..." 渐变映射
        float sepia = 0f;             // 0..1
        int posterize = 0;            // 2..16 色阶
        Integer duotoneDark = null, duotoneLight = null; // 解析后（null=未设置）
        int[] gradientMapColors = null;                  // 解析后
        // 风格滤镜硬生效（ImageFx）
        float blur = 0f;              // 模糊半径
        float glowIntensity = 0f;     // 发光（用 shadow 近似，语义+后处理）
        float shadow = 0f;            // 投影强度
        float shadowDx = 12f, shadowDy = 12f, shadowBlur = 10f;
        String shadowColor = "";
        float innerShadow = 0f;       // 内阴影
        String innerShadowColor = "";
        float outlineWidth = 0f;      // 描边粗细
        String outlineColor = "";
        int pixelate = 0;             // 像素化块大小
        int oilPaint = 0;             // 油画半径
        int oilLevels = 5;            // 油画色阶
        boolean watercolor = false;   // 水彩
        boolean sketch = false;       // 素描
        float vignette = 0f;          // 暗角 0..1
        float noise = 0f;             // 噪点 0..1
        boolean emboss = false;       // 浮雕
        // 几何变换硬生效（ImageFx）
        float rotation = 0f;          // 旋转角度
        boolean expandCanvas = false; // 旋转时扩展画布
        boolean flipH = false, flipV = false;
        float perspective = 0f;       // 透视倾斜 -100..100
        int tileCols = 0, tileRows = 0;
        int cropX = 0, cropY = 0, cropW = 0, cropH = 0;
        // 线条/形状（引导 + 部分硬生效）
        String strokeColor = "";      // 统一描边色
        String dashStyle = "";        // 虚线/点线
        String lineCap = "";          // butt/round/square
        String lineJoin = "";         // miter/round/bevel
        float cornerRadius = 0f;      // 统一圆角
        float strokeScale = 0f;       // 描边倍率
        // 构图
        String symmetryAxis = "";     // 对称轴
        boolean frame = false;        // 画框
        boolean border = false;       // 边框
        boolean ruleOfThirdsGrid = false;
        int maxElements = 0;          // 图元上限
        // 文字增强
        float fontSize = 0f;
        String fontColor = "";
        String textPosition = "";
        float letterSpacing = 0f;
        boolean textStroke = false;
        // 生成行为
        int maxTokens = 0;            // 生图 LLM 输出上限
        float temperature = -1f;      // -1=默认
        int retryOnFail = 2;          // 失败重试次数
        boolean saveToWorkspace = false; // 保留字段但忽略：统一存图库

        static Options from(JsonObject a) {
            Options o = new Options();
            if (a == null) return o;
            o.ratio        = str(a, "ratio", o.ratio);
            o.width        = integer(a, "width", 0);
            o.height       = integer(a, "height", 0);
            o.quality      = clampInt(integer(a, "quality", o.quality), 256, 2048);
            o.background   = str(a, "background", "");
            o.backgroundOpacity = clampFloat(number(a, "background_opacity", 1f), 0f, 1f);
            o.opacity      = clampFloat(number(a, "opacity", 1f), 0f, 1f);
            o.palette      = str(a, "palette", "");
            o.primaryColor   = str(a, "primary_color", str(a, "main_color", ""));
            o.secondaryColor = str(a, "secondary_color", "");
            o.accentColor    = str(a, "accent_color", "");
            o.primaryColorOpacity   = opacityOr(a, "primary_color_opacity", "main_color_opacity");
            o.secondaryColorOpacity = opacityOr(a, "secondary_color_opacity", null);
            o.accentColorOpacity    = opacityOr(a, "accent_color_opacity", null);
            o.colorCount     = clampInt(integer(a, "color_count", 0), 0, 12);
            o.colorBold      = bool(a, "color_bold", false);
            o.colorMuted     = bool(a, "color_muted", false);
            o.overlayColor   = str(a, "overlay_color", "");
            o.overlayOpacity = clampFloat(number(a, "overlay_opacity", 0.3f), 0f, 1f);
            o.layerOrder     = str(a, "layer_order", str(a, "layerOrder", ""));
            o.style        = str(a, "style", "");
            o.mood         = str(a, "mood", "");
            o.lighting     = str(a, "lighting", "");
            o.texture      = str(a, "texture", "");
            o.gradient     = str(a, "gradient", "");
            o.lineStyle    = str(a, "line_style", str(a, "lineStyle", ""));
            o.strokeWidth  = clampFloat(number(a, "stroke_width", 0f), 0f, 40f);
            o.shapes       = str(a, "shapes", "");
            o.composition  = str(a, "composition", "");
            o.complexity   = str(a, "complexity", str(a, "detail", ""));
            o.symmetry     = bool(a, "symmetry", false);
            o.centered     = bool(a, "centered", false);
            o.text         = str(a, "text", "");
            o.fontStyle    = str(a, "font_style", "");
            o.layers       = clampInt(integer(a, "layers", 0), 0, 12);
            o.grain        = bool(a, "grain", false);

            // ===== v3 全量参数 =====
            // 输出与尺寸
            o.format       = str(a, "format", "png");
            o.filename     = str(a, "filename", "");
            o.padding      = clampInt(integer(a, "padding", 0), 0, 512);
            o.renderScale  = clampInt(integer(a, "render_scale", 1), 1, 3);
            o.antialias    = bool(a, "antialias", true);
            o.returnSvg    = bool(a, "return_svg", false);
            o.variants     = clampInt(integer(a, "variants", 1), 1, 4);
            o.backgroundStyle = str(a, "background_style", "");
            o.backgroundGradientAngle = number(a, "background_gradient_angle", 0f);
            o.backgroundPattern = str(a, "background_pattern", "");
            o.checkerboardPreview = bool(a, "checkerboard_preview", false);
            // 颜色硬生效
            o.saturation   = clampFloat(number(a, "saturation", 1f), 0f, 2f);
            o.brightness   = clampFloat(number(a, "brightness", 0f), -1f, 1f);
            o.contrast     = clampFloat(number(a, "contrast", 1f), 0f, 2f);
            o.hueShift     = number(a, "hue_shift", 0f);
            o.colorTemperature = clampFloat(number(a, "color_temperature", 0f), -1f, 1f);
            o.colorBlind   = clampInt(integer(a, "color_blind", 0), 0, 3);
            o.sepia        = clampFloat(number(a, "sepia", 0f), 0f, 1f);
            o.posterize    = clampInt(integer(a, "posterize", 0), 0, 16);
            o.duotone      = str(a, "duotone", "");
            o.gradientMap  = str(a, "gradient_map", "");
            // 风格滤镜
            o.blur         = clampFloat(number(a, "blur", 0f), 0f, 40f);
            o.glowIntensity= clampFloat(number(a, "glow_intensity", 0f), 0f, 1f);
            o.shadow       = clampFloat(number(a, "shadow", 0f), 0f, 1f);
            o.shadowDx     = number(a, "shadow_dx", 12f);
            o.shadowDy     = number(a, "shadow_dy", 12f);
            o.shadowBlur   = clampFloat(number(a, "shadow_blur", 10f), 0f, 40f);
            o.shadowColor  = str(a, "shadow_color", "");
            o.innerShadow  = clampFloat(number(a, "inner_shadow", 0f), 0f, 1f);
            o.innerShadowColor = str(a, "inner_shadow_color", "");
            o.outlineWidth = clampFloat(number(a, "outline_width", 0f), 0f, 20f);
            o.outlineColor = str(a, "outline_color", "");
            o.pixelate     = clampInt(integer(a, "pixelate", 0), 0, 64);
            o.oilPaint     = clampInt(integer(a, "oil_paint", 0), 0, 16);
            o.oilLevels    = clampInt(integer(a, "oil_levels", 5), 2, 16);
            o.watercolor   = bool(a, "watercolor", false);
            o.sketch       = bool(a, "sketch", false);
            o.vignette     = clampFloat(number(a, "vignette", 0f), 0f, 1f);
            o.noise        = clampFloat(number(a, "noise", 0f), 0f, 1f);
            o.emboss       = bool(a, "emboss", false);
            // 几何变换
            o.rotation     = number(a, "rotation", 0f);
            o.expandCanvas = bool(a, "expand_canvas", false);
            o.flipH        = bool(a, "flip_h", false);
            o.flipV        = bool(a, "flip_v", false);
            o.perspective  = clampFloat(number(a, "perspective", 0f), -100f, 100f);
            o.tileCols     = clampInt(integer(a, "tile_cols", 0), 0, 12);
            o.tileRows     = clampInt(integer(a, "tile_rows", 0), 0, 12);
            o.cropX        = integer(a, "crop_x", 0);
            o.cropY        = integer(a, "crop_y", 0);
            o.cropW        = integer(a, "crop_w", 0);
            o.cropH        = integer(a, "crop_h", 0);
            // 线条/形状
            o.strokeColor  = str(a, "stroke_color", "");
            o.dashStyle    = str(a, "dash_style", "");
            o.lineCap      = str(a, "line_cap", "");
            o.lineJoin     = str(a, "line_join", "");
            o.cornerRadius = clampFloat(number(a, "corner_radius", 0f), 0f, 200f);
            o.strokeScale  = clampFloat(number(a, "stroke_scale", 0f), 0f, 10f);
            // 构图
            o.symmetryAxis = str(a, "symmetry_axis", "");
            o.frame        = bool(a, "frame", false);
            o.border       = bool(a, "border", false);
            o.ruleOfThirdsGrid = bool(a, "rule_of_thirds_grid", false);
            o.maxElements  = clampInt(integer(a, "max_elements", 0), 0, 500);
            // 文字
            o.fontSize     = clampFloat(number(a, "font_size", 0f), 0f, 300f);
            o.fontColor    = str(a, "font_color", "");
            o.textPosition = str(a, "text_position", "");
            o.letterSpacing= clampFloat(number(a, "letter_spacing", 0f), -10f, 50f);
            o.textStroke   = bool(a, "text_stroke", false);
            // 生成行为
            o.maxTokens    = clampInt(integer(a, "max_tokens", 0), 0, 16000);
            o.temperature  = number(a, "temperature", -1f);
            o.retryOnFail  = clampInt(integer(a, "retry_on_fail", 2), 0, 5);
            o.saveToWorkspace = bool(a, "save_to_workspace", false); // 忽略：统一存图库
            // 解析颜色列表
            parseColors(o);
            return o;
        }

        private static void parseColors(Options o) {
            try {
                if (!o.duotone.trim().isEmpty()) {
                    String[] ps = o.duotone.split(",");
                    if (ps.length >= 2) {
                        Integer d = SvgColor.parse(ps[0].trim()), l = SvgColor.parse(ps[1].trim());
                        if (d != null) o.duotoneDark = d;
                        if (l != null) o.duotoneLight = l;
                    }
                }
                if (!o.gradientMap.trim().isEmpty()) {
                    String[] ps = o.gradientMap.split(",");
                    java.util.List<Integer> cs = new ArrayList<>();
                    for (String s : ps) { Integer c = SvgColor.parse(s.trim()); if (c != null) cs.add(c); }
                    if (cs.size() >= 2) {
                        o.gradientMapColors = new int[cs.size()];
                        for (int i = 0; i < cs.size(); i++) o.gradientMapColors[i] = cs.get(i);
                    }
                }
            } catch (Throwable ignored) { }
        }

        private static String str(JsonObject a, String k, String def) {
            try {
                if (a.has(k) && !a.get(k).isJsonNull()) {
                    String v = a.get(k).getAsString();
                    return v == null || v.trim().isEmpty() ? def : v.trim();
                }
            } catch (Throwable ignored) { }
            return def;
        }
        private static int integer(JsonObject a, String k, int def) {
            try { if (a.has(k) && !a.get(k).isJsonNull()) return a.get(k).getAsInt(); }
            catch (Throwable ignored) { }
            return def;
        }
        private static float number(JsonObject a, String k, float def) {
            try { if (a.has(k) && !a.get(k).isJsonNull()) return a.get(k).getAsFloat(); }
            catch (Throwable ignored) { }
            return def;
        }
        /** 颜色透明度：未设置返回 -1；支持 0..1 与 0..100(percent) 两种写法 */
        private static float opacityOr(JsonObject a, String k, String alt) {
            Float v = opacityVal(a, k);
            if (v == null && alt != null) v = opacityVal(a, alt);
            return v == null ? -1f : v;
        }
        private static Float opacityVal(JsonObject a, String k) {
            try {
                if (a.has(k) && !a.get(k).isJsonNull()) {
                    float f = a.get(k).getAsFloat();
                    if (f > 1f) f = f / 100f;   // 50 → 0.5
                    return clampFloat(f, 0f, 1f);
                }
            } catch (Throwable ignored) { }
            return null;
        }
        private static boolean bool(JsonObject a, String k, boolean def) {
            try {
                if (a.has(k) && !a.get(k).isJsonNull()) {
                    JsonElement e = a.get(k);
                    if (e.isJsonPrimitive()) {
                        String v = e.getAsString();
                        return "true".equalsIgnoreCase(v) || "1".equals(v) || "yes".equalsIgnoreCase(v);
                    }
                }
            } catch (Throwable ignored) { }
            return def;
        }
        private static int clampInt(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }
        private static float clampFloat(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }
    }

    private static final String SVG_BASE =
            "你是一名顶尖的 SVG 矢量插画师。请根据用户的描述与下列【参数要求】，输出一段完整、可独立渲染、构图精美、层次丰富的 SVG 代码。\n"
            + "严格要求：\n"
            + "1. 只输出 SVG 代码本身，从 <svg 开始到 </svg> 结束，不要任何解释、标题或 Markdown 代码围栏。\n"
            + "2. 根元素必须包含 viewBox=\"0 0 宽 高\"，并设置 width/height。\n"
            + "3. 只用这些元素：<rect> <circle> <ellipse> <line> <polyline> <polygon> <path> <text> <g> 以及 <defs> 内的 <linearGradient>/<radialGradient>/<stop>。不要用 <image>、<foreignObject>、滤镜、script、动画、pattern、mask、clipPath。\n"
            + "4. 颜色用 #RRGGBB、rgb()、常见英文色名；渐变用 <defs> 里 <linearGradient id=\"g1\">/<radialGradient id=\"g1\"> 定义多个 <stop>，引用写 fill=\"url(#g1)\"。\n"
            + "5. 支持 style 内联样式与 fill/stroke/stroke-width/opacity/fill-opacity/stroke-opacity/transform 属性；<text> 用 font-size/fill/text-anchor/font-family。\n"
            + "6. path 的 d 使用 M/L/H/V/C/S/Q/T/A/Z 绝对命令。\n"
            + "7. 构图讲究层次：先用背景铺底，再叠加主体与细节；善用渐变与半透明营造质感、体积与光影。\n";

    /**
     * 生成图片（兼容旧调用：仅 prompt + ratio）。
     */
    static Result generate(Context c, String prompt, String ratio) throws Exception {
        Options o = new Options();
        if (ratio != null) o.ratio = ratio;
        return generate(c, prompt, o);
    }

    /**
     * 生成图片（完整参数版）。
     */
    static Result generate(Context c, String prompt, Options o) throws Exception {
        if (prompt == null || prompt.trim().isEmpty()) throw new IllegalArgumentException("缺少画面描述 prompt");
        if (o == null) o = new Options();

        String base = Config.getActiveBase(c);
        String key = Config.getActiveKey(c);
        String model = Config.getModel(c);
        if (base == null || base.trim().isEmpty()) throw new IllegalStateException("未配置推理模型接口");
        if (model == null || model.trim().isEmpty()) throw new IllegalStateException("未配置推理模型");

        int[] size = resolveSize(o);
        String sys = buildSystemPrompt(o, size);

        String url = base.trim();
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (!url.endsWith("/chat/completions")) url = url + "/chat/completions";

        // variants：一次生成多张（最多4），每张独立走完整管线；返回第一张为主图
        Result first = null;
        StringBuilder svgAll = new StringBuilder();
        int tries = Math.max(1, o.variants);
        for (int v = 0; v < tries; v++) {
            String raw = requestSvgWithRetry(c, url, key, model, sys, prompt, o);
            String svg = extractSvg(raw);
            if (svg == null) {
                if (v == 0) throw new IllegalStateException("模型未返回有效 SVG：\n"
                        + (raw == null ? "(空)" : raw.substring(0, Math.min(300, raw.length()))));
                continue;
            }
            SvgModel.Doc doc;
            try {
                doc = SvgParser.parse(svg);
            } catch (Throwable pe) {
                if (v == 0) throw new IllegalStateException("SVG 解析失败: " + pe.getMessage());
                continue;
            }
            if (doc.root.children.isEmpty()) {
                if (v == 0) throw new IllegalStateException("SVG 中没有可渲染的图形");
                continue;
            }

            Bitmap bmp = renderAndProcess(o, doc, size);
            File f = saveBitmap(bmp, o, v);
            bmp.recycle();
            // 注册进系统图库（关键：让「图库」页能看到）
            registerToGallery(c, f, o);
            if (first == null) { first = new Result(); first.file = f; first.svg = svg; }
            if (svgAll.length() > 0) svgAll.append("\n\n===== 变体 ").append(v + 1).append(" =====\n");
            svgAll.append(svg);
        }
        if (first == null) throw new IllegalStateException("生图失败：所有变体均未产出有效图片");
        first.svg = o.returnSvg ? svgAll.toString() : first.svg;
        return first;
    }

    /**
     * 分步绘制专用：把多次 image_draw 累积的 SVG 片段一次性渲染、保存并注册图库。
     * 与 generate() 的区别是不再单独请求模型，SVG 由主对话模型分步通过工具提交。
     */
    static Result renderDraft(Context c, Options o, String svg) throws Exception {
        if (svg == null || svg.trim().isEmpty()) throw new IllegalArgumentException("SVG 内容为空");
        SvgModel.Doc doc = SvgParser.parse(svg);
        if (doc == null || doc.root.children.isEmpty()) throw new IllegalStateException("SVG 中没有可渲染的图形");
        int[] size = resolveSize(o);
        Bitmap bmp = renderAndProcess(o, doc, size);
        File f = saveBitmap(bmp, o, 0);
        bmp.recycle();
        registerToGallery(c, f, o);
        Result r = new Result();
        r.file = f;
        r.svg = svg;
        return r;
    }

    /** 渲染 SVG → 背景/蒙版/ImageFx/超采样/留白/透明度 全流程 */
    private static Bitmap renderAndProcess(Options o, SvgModel.Doc doc, int[] size) {
        boolean transparent = "transparent".equalsIgnoreCase(o.background.trim());
        int bg = Color.WHITE;
        if (!transparent && !o.background.trim().isEmpty()) {
            Integer parsed = SvgColor.parse(o.background);
            if (parsed != null) bg = parsed;
        }
        // 背景样式：checkerboard 仅作提示（输出图不嵌入棋盘格，保持干净）
        int rw = size[0] * o.renderScale, rh = size[1] * o.renderScale;
        Bitmap bmp = SvgRenderer.render(doc, rw, rh, bg, transparent, o.backgroundOpacity);

        // 图像后处理管线（颜色/滤镜/几何硬生效）
        bmp = ImageFx.apply(bmp, o);

        // 覆盖蒙版
        if (!o.overlayColor.trim().isEmpty() && o.overlayOpacity > 0f) {
            Integer oc = SvgColor.parse(o.overlayColor.trim());
            if (oc != null) applyOverlay(bmp, oc, o.overlayOpacity);
        }
        // 发光：用轻量模糊副本以 screen 叠加近似（硬生效）
        if (o.glowIntensity > 0f) applyGlow(bmp, o.glowIntensity);
        // 整体不透明度
        if (o.opacity < 0.999f) applyGlobalAlpha(bmp, o.opacity);

        // 超采样缩回目标尺寸
        if (o.renderScale > 1) bmp = Bitmap.createScaledBitmap(bmp, size[0], size[1], true);
        // 留白 padding
        if (o.padding > 0) bmp = applyPadding(bmp, o.padding, transparent);
        return bmp;
    }

    /**
     * 本地生图专用重试：调用推理模型生成 SVG 的接口报错时，自动重试最多 5 次，
     * 每次间隔 5 秒；5 次全部失败则把最后一次的「原报错」原样抛出，由上层转成红色报错展示。
     * 注意：这是本地生图链路里「推理模型 API」的重试，与在线对话的 SSE 请求无关。
     */
    private static String requestSvgWithRetry(Context c, String url, String key, String model,
                                              String sys, String prompt, Options o) throws Exception {
        final int MAX = 5;
        Exception last = null;
        for (int attempt = 1; attempt <= MAX; attempt++) {
            try {
                return requestSvg(c, url, key, model, sys, prompt, o);
            } catch (Exception e) {
                last = e;
                if (attempt >= MAX) break;   // 第 5 次仍失败：跳出并抛出原报错
                String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                RetryNotifier rn = retryNotifier;
                if (rn != null) {
                    try { rn.onRetry(attempt, MAX, reason); } catch (Throwable ignored) {}
                }
                // 等待 5 秒再重试（分段 sleep，降低被强杀/中断时的残留影响）
                try {
                    for (int i = 0; i < 50; i++) Thread.sleep(100L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw last;   // 被中断：直接抛出原报错
                }
            }
        }
        // 5 次全部失败：抛出专用异常，携带最后一次的原报错（不用笼统的"抱歉"覆盖）
        String msg = last == null ? "未知错误" : (last.getMessage() == null ? last.getClass().getSimpleName() : last.getMessage());
        throw new ImageApiRetryExhausted(msg);
    }

    /** 直接请求模型拿 SVG，支持 temperature / max_tokens 自定义 */
    private static String requestSvg(Context c, String url, String key, String model,
                                     String sys, String prompt, Options o) throws Exception {
        if (o.temperature < 0f && o.maxTokens <= 0) {
            List<JsonObject> msgs = new ArrayList<>();
            JsonObject sysMsg = new JsonObject();
            sysMsg.addProperty("role", "system"); sysMsg.addProperty("content", sys);
            msgs.add(sysMsg);
            JsonObject usr = new JsonObject();
            usr.addProperty("role", "user"); usr.addProperty("content", "画面描述：" + prompt.trim());
            msgs.add(usr);
            return ContextCompressor.chatOnce(c, url, key, model, msgs);
        }
        // 自定义采样参数：内联发请求
        com.google.gson.JsonObject body = new com.google.gson.JsonObject();
        body.addProperty("model", model);
        com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
        com.google.gson.JsonObject sm = new com.google.gson.JsonObject();
        sm.addProperty("role", "system"); sm.addProperty("content", sys); arr.add(sm);
        com.google.gson.JsonObject um = new com.google.gson.JsonObject();
        um.addProperty("role", "user"); um.addProperty("content", "画面描述：" + prompt.trim()); arr.add(um);
        body.add("messages", arr);
        body.addProperty("stream", false);
        body.addProperty("max_tokens", o.maxTokens > 0 ? o.maxTokens : 3000);
        if (o.temperature >= 0f) body.addProperty("temperature", o.temperature);
        Config.applyAdvanced(c, body, "chat");
        okhttp3.MediaType JSON = okhttp3.MediaType.parse("application/json; charset=utf-8");
        okhttp3.Request rq = new okhttp3.Request.Builder().url(url)
                .header("Authorization", "Bearer " + key)
                .post(okhttp3.RequestBody.create(JSON, body.toString())).build();
        try (okhttp3.Response resp = new okhttp3.OkHttpClient.Builder()
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(180, java.util.concurrent.TimeUnit.SECONDS).build().newCall(rq).execute()) {
            String s = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) throw new Exception("HTTP " + resp.code() + ": " + s.substring(0, Math.min(200, s.length())));
            com.google.gson.JsonObject jo = com.google.gson.JsonParser.parseString(s).getAsJsonObject();
            com.google.gson.JsonElement ch = jo.getAsJsonArray("choices").get(0).getAsJsonObject().get("message");
            com.google.gson.JsonElement content = ch.getAsJsonObject().get("content");
            return content == null || content.isJsonNull() ? "" : content.getAsString();
        }
    }

    /** 保存位图：按 format 编码、filename 命名，存到 PNG 图库目录（非工作区） */
    private static File saveBitmap(Bitmap bmp, Options o, int variantIndex) throws Exception {
        File dir = com.shuochen.util.StoragePaths.pngDir();
        if (!dir.exists()) dir.mkdirs();
        String fmt = o.format.toLowerCase(Locale.ROOT);
        String ext = "webp".equals(fmt) ? "webp" : "jpg".equals(fmt) || "jpeg".equals(fmt) ? "jpg" : "png";
        Bitmap.CompressFormat cf = "webp".equals(fmt) ? Bitmap.CompressFormat.WEBP
                : "jpg".equals(fmt) || "jpeg".equals(fmt) ? Bitmap.CompressFormat.JPEG
                : Bitmap.CompressFormat.PNG;
        String base = o.filename.trim().isEmpty() ? "local_" + System.currentTimeMillis() + "_" + variantIndex : o.filename.trim();
        if (o.variants > 1 && base.contains("_local_")) base = base; // 已含时间戳
        File f = new File(dir, base + "." + ext);
        // JPEG 无透明通道：先铺白底
        Bitmap out = bmp;
        if (cf == Bitmap.CompressFormat.JPEG && bmp.hasAlpha()) {
            out = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.RGB_565);
            android.graphics.Canvas cv = new android.graphics.Canvas(out);
            cv.drawColor(Color.WHITE);
            cv.drawBitmap(bmp, 0, 0, null);
        }
        try (FileOutputStream os = new FileOutputStream(f)) {
            if (!out.compress(cf, 95, os)) throw new IllegalStateException("图片编码失败(" + ext + ")");
        }
        if (out != bmp) out.recycle();
        return f;
    }

    /** 将图片注册进系统 MediaStore 图库，使「图库」页可见 */
    private static void registerToGallery(Context c, File f, Options o) {
        if (f == null || !f.exists() || c == null) return;
        try {
            String name = f.getName();
            String mime = name.endsWith(".jpg") ? "image/jpeg" : name.endsWith(".webp") ? "image/webp" : "image/png";
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name);
            cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, mime);
            cv.put(android.provider.MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000);
            cv.put(android.provider.MediaStore.Images.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/StRCode");
                cv.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
            } else {
                cv.put(android.provider.MediaStore.Images.Media.DATA, f.getAbsolutePath());
            }
            android.net.Uri uri = c.getContentResolver().insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return;
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                try (java.io.OutputStream os = c.getContentResolver().openOutputStream(uri);
                     java.io.InputStream in = new java.io.FileInputStream(f)) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                android.content.ContentValues done = new android.content.ContentValues();
                done.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0);
                c.getContentResolver().update(uri, done, null, null);
            }
        } catch (Throwable ignored) { }
    }

    /** 发光近似：把模糊副本以轻量加法叠回原图 */
    private static void applyGlow(Bitmap bmp, float strength) {
        try {
            Bitmap glow = ImageFx.blur(bmp, Math.max(1.5f, strength * 6f));
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] base = new int[w * h]; bmp.getPixels(base, 0, w, 0, 0, w, h);
            int[] gl = new int[w * h]; glow.getPixels(gl, 0, w, 0, 0, w, h);
            for (int i = 0; i < base.length; i++) {
                int p = base[i], q = gl[i];
                int r = Math.min(255, ((p >> 16) & 0xFF) + (int) (((q >> 16) & 0xFF) * strength * 0.5f));
                int g = Math.min(255, ((p >> 8) & 0xFF) + (int) (((q >> 8) & 0xFF) * strength * 0.5f));
                int b = Math.min(255, (p & 0xFF) + (int) ((q & 0xFF) * strength * 0.5f));
                base[i] = ((p >>> 24) & 0xFF) << 24 | r << 16 | g << 8 | b;
            }
            bmp.setPixels(base, 0, w, 0, 0, w, h);
        } catch (Throwable ignored) { }
    }

    private static Bitmap applyPadding(Bitmap bmp, int pad, boolean transparent) {
        Bitmap out = Bitmap.createBitmap(bmp.getWidth() + pad * 2, bmp.getHeight() + pad * 2, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(out);
        if (!transparent) cv.drawColor(Color.WHITE);
        cv.drawBitmap(bmp, pad, pad, null);
        return out;
    }

    /** 根据参数拼装 system prompt：把每个可调参数变成对模型的明确指令 */
    private static String buildSystemPrompt(Options o, int[] size) {
        StringBuilder sb = new StringBuilder(SVG_BASE);

        // 画布尺寸
        sb.append("\n【画布】本次 width=\"").append(size[0]).append("\" height=\"")
          .append(size[1]).append("\" viewBox=\"0 0 ").append(size[0]).append(' ')
          .append(size[1]).append("\"，根元素须严格使用此尺寸。\n");

        // 风格
        if (!o.style.isEmpty()) sb.append("【风格】").append(o.style).append("。整体视觉语言须符合此风格。\n");
        if (!o.mood.isEmpty()) sb.append("【氛围】").append(o.mood).append("。\n");
        if (!o.lighting.isEmpty()) sb.append("【光影】").append(o.lighting)
                .append("；用渐变与半透明色块表现高光、阴影与光晕。\n");
        if (!o.texture.isEmpty() && !"无".equals(o.texture) && !"none".equalsIgnoreCase(o.texture))
                sb.append("【纹理】").append(o.texture).append("；用细密的半透明图形元素模拟。\n");

        // 配色
        List<String> colors = new ArrayList<>();
        if (!o.palette.isEmpty()) { sb.append("【配色方案】").append(o.palette).append("。\n"); colors.add("遵循该配色方案"); }
        if (!o.primaryColor.isEmpty()) {
            sb.append("【主色】").append(o.primaryColor).append("（主体大面积使用）");
            if (o.primaryColorOpacity >= 0) sb.append("，使用该颜色的图形必须设置 fill-opacity=\"").append(fmt(o.primaryColorOpacity)).append("\"");
            sb.append("。\n"); colors.add(o.primaryColor);
        }
        if (!o.secondaryColor.isEmpty()) {
            sb.append("【辅色】").append(o.secondaryColor).append("（次要区域使用）");
            if (o.secondaryColorOpacity >= 0) sb.append("，使用该颜色的图形必须设置 fill-opacity=\"").append(fmt(o.secondaryColorOpacity)).append("\"");
            sb.append("。\n"); colors.add(o.secondaryColor);
        }
        if (!o.accentColor.isEmpty()) {
            sb.append("【点缀色】").append(o.accentColor).append("（少量高亮/焦点使用）");
            if (o.accentColorOpacity >= 0) sb.append("，使用该颜色的图形必须设置 fill-opacity=\"").append(fmt(o.accentColorOpacity)).append("\"");
            sb.append("。\n"); colors.add(o.accentColor);
        }
        if (o.colorCount > 0) sb.append("【用色数量】全图不超过 ").append(o.colorCount).append(" 种主色。\n");
        if (o.colorBold) sb.append("【色彩倾向】高饱和、鲜艳、明亮。\n");
        if (o.colorMuted) sb.append("【色彩倾向】低饱和、柔和、莫兰迪灰调。\n");
        if (!colors.isEmpty()) sb.append("配色须协调统一，优先使用上述指定颜色。\n");

        // 渐变
        if (!o.gradient.isEmpty()) sb.append("【渐变】").append(o.gradient)
                .append("；在 <defs> 中定义渐变并用于大面积填充，避免大片纯色。\n");
        else sb.append("【渐变】积极使用线性/径向渐变填充大面积区域，提升质感。\n");

        // 线条与形状
        if (!o.lineStyle.isEmpty()) sb.append("【描边风格】").append(o.lineStyle).append("。\n");
        if (o.strokeWidth > 0) sb.append("【描边粗细】stroke-width=\"")
                .append(fmt(o.strokeWidth)).append("\"。\n");
        if (!o.shapes.isEmpty()) sb.append("【形状语言】").append(o.shapes).append("。\n");

        // 构图与细节
        if (!o.composition.isEmpty()) sb.append("【构图】").append(o.composition).append("。\n");
        if (o.centered) sb.append("【构图】主体居中。\n");
        if (o.symmetry) sb.append("【构图】左右/上下对称，镜像元素。\n");
        if (o.layers > 0) sb.append("【层次】约 ").append(o.layers).append(" 个前后层次，注意遮挡与穿插。\n");
        if (!o.layerOrder.isEmpty()) sb.append("【图层覆盖顺序】SVG 中元素按出现先后绘制，后出现者覆盖先出现者。请严格按以下从底层到顶层的顺序排列元素：")
                .append(o.layerOrder).append("。务保证后层能正确盖住前层。\n");
        if (!o.complexity.isEmpty()) sb.append("【繁简程度】").append(o.complexity)
                .append("；依此控制图形元素数量与细节密度。\n");

        // 背景
        if (!o.background.isEmpty()) {
            if ("transparent".equalsIgnoreCase(o.background.trim())) sb.append("【背景】透明，不要绘制铺满的底色矩形。\n");
            else sb.append("【背景色】").append(o.background).append("，用一个铺满画布的 <rect> 作为底层。\n");
        }

        // 背景样式/图案
        if (!o.backgroundStyle.isEmpty()) sb.append("【背景样式】").append(o.backgroundStyle).append("。\n");
        if (!o.backgroundPattern.isEmpty()) sb.append("【背景图案】用细小图形元素绘制").append(o.backgroundPattern).append("图案作为背景装饰。\n");

        // 文字增强
        if (!o.text.isEmpty()) {
            sb.append("【画面文字】在合适位置用 <text> 写文字：").append(o.text)
              .append("；").append(o.fontStyle.isEmpty() ? "字体清晰美观" : o.fontStyle).append("。\n");
            if (o.fontSize > 0) sb.append("【文字字号】font-size=\"").append(fmt(o.fontSize)).append("\"。\n");
            if (!o.fontColor.isEmpty()) sb.append("【文字颜色】fill=\"").append(o.fontColor).append("\"。\n");
            if (!o.textPosition.isEmpty()) sb.append("【文字位置】").append(o.textPosition).append("。\n");
            if (o.letterSpacing != 0) sb.append("【字间距】适当拉开字距(").append(fmt(o.letterSpacing)).append(")。\n");
            if (o.textStroke) sb.append("【文字描边】给文字加清晰描边。\n");
        }

        // 线条/形状增强（模型层）
        if (!o.strokeColor.isEmpty()) sb.append("【描边颜色】所有描边统一使用 ").append(o.strokeColor).append("。\n");
        if (!o.dashStyle.isEmpty()) sb.append("【虚线样式】").append(o.dashStyle)
                .append("；用短线段 <line>/<path> 拼接模拟虚线效果。\n");
        if (!o.lineCap.isEmpty()) sb.append("【线帽】stroke-linecap=\"").append(o.lineCap).append("\"。\n");
        if (!o.lineJoin.isEmpty()) sb.append("【连接】stroke-linejoin=\"").append(o.lineJoin).append("\"。\n");
        if (o.cornerRadius > 0) sb.append("【圆角】矩形统一使用 rx=\"").append(fmt(o.cornerRadius)).append("\"。\n");
        if (o.strokeScale > 0) sb.append("【描边倍率】线条适当加粗(约").append(fmt(o.strokeScale)).append("倍)。\n");

        // 构图增强
        if (!o.symmetryAxis.isEmpty()) sb.append("【对称轴】").append(o.symmetryAxis).append("，元素镜像对称。\n");
        if (o.frame) sb.append("【画框】在画面四周绘制装饰性画框边框。\n");
        if (o.border) sb.append("【边框】主体或画布加一圈清晰边框。\n");
        if (o.ruleOfThirdsGrid) sb.append("【构图参考】主体放在三分线交点附近，符合三分法。\n");
        if (o.maxElements > 0) sb.append("【元素上限】全图图形元素不超过 ").append(o.maxElements).append(" 个。\n");

        if (o.grain) sb.append("【颗粒感】叠加大量细小的半透明点状元素营造颗粒质感。\n");

        sb.append("\n现在开始，只输出 SVG：");
        return sb.toString();
    }

    /** 从模型输出里稳健提取 <svg ...>...</svg> */
    private static String extractSvg(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        int start = s.toLowerCase(Locale.ROOT).indexOf("<svg");
        int end = s.toLowerCase(Locale.ROOT).lastIndexOf("</svg>");
        if (start < 0 || end < 0 || end < start) {
            // 尝试去掉代码围栏后再找
            s = stripFence(s);
            start = s.toLowerCase(Locale.ROOT).indexOf("<svg");
            end = s.toLowerCase(Locale.ROOT).lastIndexOf("</svg>");
            if (start < 0 || end < 0 || end < start) return null;
        }
        return s.substring(start, end + 6).trim();
    }

    private static String stripFence(String s) {
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl > 0) s = s.substring(nl + 1);
            int end = s.lastIndexOf("```");
            if (end > 0) s = s.substring(0, end);
        }
        return s.trim();
    }

    /** 解析尺寸：width/height 优先，否则按比例归一化到长边 quality */
    static int[] resolveSize(Options o) {
        if (o.width > 0 && o.height > 0) {
            return new int[]{ clampEven(o.width, 64, 2048), clampEven(o.height, 64, 2048) };
        }
        int q = o.quality > 0 ? o.quality : 1024;
        String ratio = o.ratio == null ? "" : o.ratio.trim();
        if (ratio.isEmpty() || "1:1".equals(ratio) || "auto".equalsIgnoreCase(ratio)) return new int[]{ clampEven(q, 64, 2048), clampEven(q, 64, 2048) };
        String[] p = ratio.split(":");
        try {
            float w = Float.parseFloat(p[0]), h = Float.parseFloat(p[1]);
            if (w <= 0 || h <= 0) return new int[]{ clampEven(q, 64, 2048), clampEven(q, 64, 2048) };
            int W, H;
            if (w >= h) { W = q; H = Math.round(q * h / w); }
            else { H = q; W = Math.round(q * w / h); }
            return new int[]{ clampEven(W, 64, 2048), clampEven(H, 64, 2048) };
        } catch (Exception e) {
            return new int[]{ clampEven(q, 64, 2048), clampEven(q, 64, 2048) };
        }
    }

    private static int clampEven(int v, int lo, int hi) {
        v = v < lo ? lo : v > hi ? hi : v;
        return v % 2 == 0 ? v : v + 1;
    }

    /** 在画面最上层叠加一层指定颜色的半透明蒙版（逐像素混合，透明区域保持透明） */
    private static void applyOverlay(Bitmap bmp, int overlayArgb, float strength) {
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int or = (overlayArgb >> 16) & 0xFF, og = (overlayArgb >> 8) & 0xFF, ob = overlayArgb & 0xFF;
            float as = Math.max(0f, Math.min(1f, strength)) * (((overlayArgb >>> 24) & 0xFF) / 255f);
            if (as <= 0f) return;
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                int a0 = (p >>> 24) & 0xFF;
                if (a0 == 0) continue; // 透明像素不罩色，保留透明背景
                int r0 = (p >> 16) & 0xFF, g0 = (p >> 8) & 0xFF, b0 = p & 0xFF;
                int r = Math.round(r0 * (1 - as) + or * as);
                int g = Math.round(g0 * (1 - as) + og * as);
                int b = Math.round(b0 * (1 - as) + ob * as);
                px[i] = (a0 << 24) | (r << 16) | (g << 8) | b;
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h);
        } catch (Throwable ignored) { }
    }

    /** 对已渲染位图整体施加不透明度（按比例缩放每个像素 alpha） */
    private static void applyGlobalAlpha(Bitmap bmp, float alpha) {
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
            for (int i = 0; i < px.length; i++) {
                int oldA = (px[i] >>> 24) & 0xFF;
                int newA = (oldA * a) / 255;
                px[i] = (newA << 24) | (px[i] & 0x00FFFFFF);
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h);
        } catch (Throwable ignored) { }
    }

    private static String fmt(float v) {
        if (Math.abs(v - Math.round(v)) < 0.001f) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private LocalImageGenerator() {}
}
