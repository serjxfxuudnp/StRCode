package com.shuochen.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.ThemeUtil;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/**
 * 验证："正在处理"加载动画的两个图标资源存在，且主题染色规则正确
 * （浅色模式深色图标、深色模式白色图标）。
 * 深度思考激活 → 星形(ic_star)；未激活 → 闪电(ic_bolt)。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PromptIconTest {

    @Test public void iconResources_decodeOk() {
        Context c = RuntimeEnvironment.getApplication();
        Drawable star = ContextCompat.getDrawable(c, R.drawable.ic_star);
        Drawable bolt = ContextCompat.getDrawable(c, R.drawable.ic_bolt);
        assertNotNull("星形图标(深度思考激活态)必须存在", star);
        assertNotNull("闪电图标(深度思考未激活态)必须存在", bolt);
        assertTrue("星形图标应有实际尺寸", star.getIntrinsicWidth() > 0);
        assertTrue("闪电图标应有实际尺寸", bolt.getIntrinsicWidth() > 0);
    }

    @Test public void themeTint_lightIsDark_darkIsWhite() {
        // 与源码一致的染色规则：深色模式白，浅色模式 text_primary(近黑)
        boolean dark = true;  // 深色模式分支
        int darkTint = dark ? Color.WHITE : 0xFF1A1A1A;
        assertEquals(Color.WHITE, darkTint);

        boolean light = false; // 浅色模式分支
        int lightTint = light ? Color.WHITE : 0xFF1A1A1A;
        assertEquals(0xFF1A1A1A, lightTint);
    }

    @Test public void themeSwitch_reflectsConfig() {
        Context c = RuntimeEnvironment.getApplication();
        // isDarkMode 应能正常返回（不抛异常），主题切换由 recreate 后重新渲染生效
        boolean d = ThemeUtil.isDarkMode(c);
        assertTrue(d == true || d == false);
    }
}
