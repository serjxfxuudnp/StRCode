package com.shuochen.ui;

import android.app.Activity;
import android.view.View;

import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.junit.Assert.*;

/**
 * 平板端子页面弹窗契约测试：
 * 每个可从设置进入的子页面都必须提供 public static View buildDialog(Activity, Runnable)，
 * MainActivity.showSubPageDialog 通过反射调用此方法承载真 Dialog。
 */
public class SubPageDialogContractTest {

    private static final String[] PAGES = {
            "com.shuochen.ui.TerminalActivity",
            "com.shuochen.ui.StatsActivity",
            "com.shuochen.ui.PersonalizeActivity",
            "com.shuochen.ui.ThemeActivity",
            "com.shuochen.ui.VoiceActivity",
            "com.shuochen.ui.SchedulerActivity",
            "com.shuochen.ui.McpListActivity",
            "com.shuochen.ui.QqBotActivity",
            "com.shuochen.ui.NotificationActivity",
            "com.shuochen.ui.ToolsActivity",
            "com.shuochen.ui.AboutActivity",
            "com.shuochen.ui.ConfigActivity",
    };

    @Test public void everySubPage_exposesBuildDialog() throws Exception {
        for (String clsName : PAGES) {
            Class<?> cls = Class.forName(clsName);
            Method m = cls.getMethod("buildDialog", Activity.class, Runnable.class);
            assertTrue(clsName + ".buildDialog 必须是 public static",
                    Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()));
            assertTrue(clsName + ".buildDialog 必须返回 View",
                    View.class.isAssignableFrom(m.getReturnType()));
        }
    }
}
