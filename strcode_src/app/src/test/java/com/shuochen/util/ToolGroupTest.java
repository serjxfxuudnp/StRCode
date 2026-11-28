package com.shuochen.util;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** 验证工具分组映射完整，以及分组总开关与单工具开关互不干扰。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ToolGroupTest {

    private Context c;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        // 清空历史状态
        for (ToolGroups.Group g : ToolGroups.GROUPS) com.shuochen.util.Config.setGroupDisabled(c, g.id, false);
        for (ToolGroups.Group g : ToolGroups.GROUPS) for (String t : g.tools) com.shuochen.util.Config.setToolDisabled(c, t, false);
    }

    @Test public void groups_coverAllTools_withoutOverlap() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        int total = 0;
        for (ToolGroups.Group g : ToolGroups.GROUPS) {
            assertEquals(g.id + " 分组工具数", g.tools.length, expectedCount(g.id));
            for (String t : g.tools) {
                assertTrue("重复归属: " + t, seen.add(t));
                assertEquals("工具分组映射: " + t, g.id, ToolGroups.groupOf(t));
                total++;
            }
        }
        assertEquals("共 60 个工具", 60, total);
    }

    private int expectedCount(String id) {
        switch (id) {
            case "file": return 17;
            case "shell": return 7;
            case "zip": return 2;
            case "net": return 6;
            case "text": return 15;
            case "math": return 3;
            case "time": return 2;
            case "ai": return 8;
            default: return -1;
        }
    }

    @Test public void groupDisabled_disablesAllToolsInGroup() {
        assertFalse(com.shuochen.util.Config.isToolDisabled(c, "write_file"));
        com.shuochen.util.Config.setGroupDisabled(c, "file", true);
        // isToolDisabled 含分组判断 → 整组工具都视为禁用
        assertTrue("分组关闭后组内工具应禁用", com.shuochen.util.Config.isToolDisabled(c, "write_file"));
        assertTrue(com.shuochen.util.Config.isToolDisabled(c, "read_file"));
        // 组外工具不受影响
        assertFalse(com.shuochen.util.Config.isToolDisabled(c, "workspace_shell"));
        // 自身状态仍独立（用 BySelf 读）
        assertFalse(com.shuochen.util.Config.isToolDisabledBySelf(c, "write_file"));
    }

    @Test public void groupSwitch_doesNotClearIndividualToolState() {
        // 先单独关掉组内一个工具
        com.shuochen.util.Config.setToolDisabled(c, "read_file", true);
        assertTrue(com.shuochen.util.Config.isToolDisabledBySelf(c, "read_file"));

        // 关闭整组再打开
        com.shuochen.util.Config.setGroupDisabled(c, "file", true);
        com.shuochen.util.Config.setGroupDisabled(c, "file", false);

        // 重新打开后，之前的单独关闭状态仍在
        assertTrue("分组开关不应清除单工具设置", com.shuochen.util.Config.isToolDisabledBySelf(c, "read_file"));
        assertTrue(com.shuochen.util.Config.isToolDisabled(c, "read_file"));
        // 其它工具恢复正常
        assertFalse(com.shuochen.util.Config.isToolDisabled(c, "write_file"));
    }

    @Test public void unknownTool_isNeverDisabled() {
        assertNull(ToolGroups.groupOf("not_exist_tool"));
        assertFalse(com.shuochen.util.Config.isToolDisabled(c, "not_exist_tool"));
    }
}
