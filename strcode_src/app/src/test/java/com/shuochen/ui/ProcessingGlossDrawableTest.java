package com.shuochen.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

import com.shuochen.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** 验证"正在处理"扫光图标的主题基色与光带扫动范围。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProcessingGlossDrawableTest {

    @Test public void baseColor_lightIsDarkText_darkIsSilver() {
        int lightPrimary = 0xFF1A1A1A;
        assertEquals(lightPrimary, ProcessingGlossDrawable.baseColor(false, lightPrimary));
        // 深色模式基色应是略暗银白，不是纯黑，也不是传入的浅色基色
        int darkBase = ProcessingGlossDrawable.baseColor(true, lightPrimary);
        assertEquals(0xFFD0D0D8, darkBase);
        assertTrue("深色基色应接近白但非纯白", Color.red(darkBase) > 180 && Color.red(darkBase) < 255);
    }

    @Test public void sweepX_goesFromLeftOutside_toRightOutside() {
        int w = 60;
        float start = ProcessingGlossDrawable.sweepXFor(0f, w);
        float mid = ProcessingGlossDrawable.sweepXFor(0.5f, w);
        float end = ProcessingGlossDrawable.sweepXFor(1f, w);
        assertTrue("起点在图标左侧外", start < 0);
        assertTrue("终点在图标右侧外", end > w);
        assertTrue("光带从左到右单调移动", start < mid && mid < end);
        assertEquals("中点应对准图标中心", w / 2f, mid, 0.01f);
    }

    @Test public void drawable_constructsWithBothIcons() {
        Context c = RuntimeEnvironment.getApplication();
        for (int res : new int[]{R.drawable.ic_star, R.drawable.ic_bolt}) {
            ProcessingGlossDrawable d = new ProcessingGlossDrawable(c, res, false);
            assertNotNull(d);
            assertTrue(d.getOpacity() == android.graphics.PixelFormat.TRANSLUCENT);
            d.stop();
        }
    }
}
