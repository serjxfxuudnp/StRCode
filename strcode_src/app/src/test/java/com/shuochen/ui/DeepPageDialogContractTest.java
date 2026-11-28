package com.shuochen.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.junit.Assert.*;

/**
 * 平板端深层页面弹窗契约测试：
 * 从设置子页面再往深层跳转的页面（MCP 编辑 / 定时任务编辑 / 隐私政策）
 * 必须提供 public static View buildDialog(Activity, Runnable[, Intent])，
 * MainActivity.showPageDialog 通过反射调用此方法承载真 Dialog。
 */
public class DeepPageDialogContractTest {

    /** 需要 Intent 参数的深层页面：必须有三参数重载 */
    private static final String[] DATA_PAGES = {
            "com.shuochen.ui.McpEditActivity",
            "com.shuochen.ui.SchedulerEditActivity",
    };

    /** 无需 Intent 的深层页面：两参数即可 */
    private static final String[] SIMPLE_PAGES = {
            "com.shuochen.ui.PrivacyActivity",
    };

    @Test public void dataPages_exposeBuildDialogWithIntent() throws Exception {
        for (String clsName : DATA_PAGES) {
            Class<?> cls = Class.forName(clsName);
            Method m = cls.getMethod("buildDialog", Activity.class, Runnable.class, Intent.class);
            assertTrue(clsName + ".buildDialog 必须是 public static",
                    Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()));
            assertTrue(clsName + ".buildDialog 必须返回 View",
                    View.class.isAssignableFrom(m.getReturnType()));
            // 两参数重载也要保留（兼容通用契约测试）
            Method m2 = cls.getMethod("buildDialog", Activity.class, Runnable.class);
            assertTrue(View.class.isAssignableFrom(m2.getReturnType()));
        }
    }

    @Test public void simplePages_exposeBuildDialog() throws Exception {
        for (String clsName : SIMPLE_PAGES) {
            Class<?> cls = Class.forName(clsName);
            Method m = cls.getMethod("buildDialog", Activity.class, Runnable.class);
            assertTrue(clsName + ".buildDialog 必须是 public static",
                    Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()));
            assertTrue(clsName + ".buildDialog 必须返回 View",
                    View.class.isAssignableFrom(m.getReturnType()));
        }
    }
}
