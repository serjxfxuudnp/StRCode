package com.shuochen.local;

import android.content.Context;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

/** 验证：生图模型开关关闭时，注入给模型的工具列表不含云端生图工具 generate_image，但保留本地生图 local_image。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ImageToolFilterTest {

    private Set<String> namesOf(JsonArray arr) {
        Set<String> n = new HashSet<>();
        for (JsonElement e : arr) {
            JsonObject fn = e.getAsJsonObject().getAsJsonObject("function");
            n.add(fn.get("name").getAsString());
        }
        return n;
    }

    private JsonArray invokeLoadTools(String className, String method, Context c) throws Exception {
        Class<?> cls = Class.forName(className);
        Method m = cls.getDeclaredMethod(method, Context.class);
        m.setAccessible(true);
        return (JsonArray) m.invoke(null, c);
    }

    @Test public void engineImageOff_excludesGenerateImage() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        com.shuochen.util.Config.setImageEnabled(c, false);
        JsonArray arr = invokeLoadTools("com.shuochen.local.LocalEngine", "loadTools", c);
        Set<String> names = namesOf(arr);
        assertFalse("生图关闭时不应向模型暴露 generate_image", names.contains("generate_image"));
        assertTrue("本地生图 local_image 应始终可用", names.contains("local_image"));
    }

    @Test public void engineImageOn_includesGenerateImage() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        com.shuochen.util.Config.setImageEnabled(c, true);
        JsonArray arr = invokeLoadTools("com.shuochen.local.LocalEngine", "loadTools", c);
        Set<String> names = namesOf(arr);
        assertTrue("生图开启时应暴露 generate_image", names.contains("generate_image"));
        assertTrue("local_image 也应可用", names.contains("local_image"));
        com.shuochen.util.Config.setImageEnabled(c, false); // 复位
    }

    @Test public void plannerImageOff_excludesGenerateImage() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        com.shuochen.util.Config.setImageEnabled(c, false);
        JsonArray arr = invokeLoadTools("com.shuochen.local.TaskPlanner", "loadTools", c);
        Set<String> names = namesOf(arr);
        assertFalse("TaskPlanner 生图关闭时不应暴露 generate_image", names.contains("generate_image"));
        assertTrue("TaskPlanner 本地生图应可用", names.contains("local_image"));
    }
}
