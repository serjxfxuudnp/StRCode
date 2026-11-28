package com.shuochen.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

import com.shuochen.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** 验证开屏资源齐全、可构造，且 LAUNCHER 指向 SplashActivity。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SplashTest {

    @Test public void splashResources_decodeOk() {
        Context c = RuntimeEnvironment.getApplication();
        int[] res = {
                R.drawable.splash_brand_icon_black, R.drawable.splash_brand_icon_white,
                R.drawable.splash_icon, R.drawable.splash_logo, R.drawable.splash_logo_dark,
                R.drawable.splash_window_bg
        };
        for (int id : res) {
            Drawable d = ContextCompat.getDrawable(c, id);
            assertNotNull("开屏资源存在: " + id, d);
            assertTrue("资源有实际尺寸: " + id, d.getIntrinsicWidth() > 0);
        }
    }

    @Test public void launcher_isSplashActivity() {
        Context c = RuntimeEnvironment.getApplication();
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        assertNotNull("存在启动 Intent", launch);
        assertEquals("LAUNCHER 指向 SplashActivity",
                SplashActivity.class.getName(), launch.getComponent().getClassName());
    }

    @Test public void splashActivity_canCreate() {
        SplashActivity activity = Robolectric.buildActivity(SplashActivity.class).create().get();
        assertNotNull(activity);
    }
}
