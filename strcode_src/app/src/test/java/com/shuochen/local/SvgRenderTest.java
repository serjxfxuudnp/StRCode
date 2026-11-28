package com.shuochen.local;

import android.graphics.Bitmap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** 验证本地生图的 SVG 解析 + 渲染引擎能正确工作（不依赖云端）。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class SvgRenderTest {

    private static final String SVG =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 100\" width=\"200\" height=\"100\">"
            + "  <defs>"
            + "    <linearGradient id=\"g1\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"0\">"
            + "      <stop offset=\"0\" stop-color=\"#ff0000\"/>"
            + "      <stop offset=\"1\" stop-color=\"blue\"/>"
            + "    </linearGradient>"
            + "  </defs>"
            + "  <rect x=\"0\" y=\"0\" width=\"200\" height=\"100\" fill=\"url(#g1)\"/>"
            + "  <circle cx=\"50\" cy=\"50\" r=\"20\" fill=\"#00ff00\" opacity=\"0.8\"/>"
            + "  <ellipse cx=\"150\" cy=\"50\" rx=\"25\" ry=\"15\" fill=\"rgb(255,255,0)\"/>"
            + "  <polygon points=\"90,20 110,20 100,45\" fill=\"white\"/>"
            + "  <path d=\"M20,90 L60,70 Q80,60 100,80 Z\" fill=\"none\" stroke=\"#000\" stroke-width=\"2\"/>"
            + "  <text x=\"100\" y=\"30\" font-size=\"12\" fill=\"#fff\" text-anchor=\"middle\">Hi</text>"
            + "</svg>";

    @Test public void parse_svgModelIsCorrect() throws Exception {
        SvgModel.Doc doc = SvgParser.parse(SVG);
        assertEquals(0f, doc.minX, 0.01);
        assertEquals(200f, doc.vbWidth, 0.01);
        assertEquals(100f, doc.vbHeight, 0.01);
        assertFalse("应有图形节点", doc.root.children.isEmpty());
        assertTrue("应解析出渐变定义", doc.gradients.containsKey("g1"));
        assertEquals(2, doc.gradients.get("g1").stops.size());
    }

    @Test public void render_producesNonEmptyBitmap() throws Exception {
        SvgModel.Doc doc = SvgParser.parse(SVG);
        Bitmap bmp = SvgRenderer.render(doc, 400, 200);
        assertNotNull(bmp);
        assertEquals(400, bmp.getWidth());
        assertEquals(200, bmp.getHeight());
        // 校验不是纯白空图：至少存在一些非白像素（渐变/圆/椭圆等）
        int nonWhite = 0;
        for (int y = 0; y < bmp.getHeight(); y += 4) {
            for (int x = 0; x < bmp.getWidth(); x += 4) {
                int c = bmp.getPixel(x, y);
                if ((c & 0xFFFFFF) != 0xFFFFFF) nonWhite++;
            }
        }
        assertTrue("渲染结果应包含非白像素", nonWhite > 50);
        bmp.recycle();
    }

    @Test public void colorParser_commonFormats() {
        assertEquals(0xFFFF0000, (int) SvgColor.parse("#f00"));
        assertEquals(0xFF0000FF, (int) SvgColor.parse("blue"));
        assertEquals(0x80FF0000, (int) SvgColor.parse("rgba(255,0,0,0.5)"));
        assertEquals(0xFF00FF00, (int) SvgColor.parse("rgb(0,255,0)"));
    }
}
