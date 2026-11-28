package com.shuochen.util;

import android.app.Activity;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 背景模糊：只在 Android 12+（RenderEffect / 窗口模糊）真正生效，
 * 低版本静默跳过，由调用方保留半透明遮罩作为降级效果 —— 不会在旧系统上出现奇怪残留。
 *
 * 关于"模糊过一会儿自己消失"：
 * RenderEffect 依附于 View 的硬件渲染节点，在低端机内存回收、窗口 relayout、
 * HWUI 释放资源等场景会被系统静默丢弃，表现为模糊自动消失。
 * 处理：
 *  - 页面内 View（侧栏/断网页/右面板/弹窗衬底）：用 keep() 周期性重挂守护，
 *    被系统丢掉后最多 2s 内按原半径自动恢复；
 *  - 弹窗/菜单这类独立窗口：改为对宿主 Activity 主内容做 View 级 long 驻模糊（backdrop，
 *    与侧边栏同款机制），不用系统窗口级 FLAG_BLUR_BEHIND（部分国产 ROM 不生效）。
 *
 * 守护模型：keep() 支持多组独立任务（按目标 View 区分），每组自己的 Handler/半径，
 * 互不顶替。以前是全局单例：弹窗 backdrop 开合会误停侧边栏的守护，导致侧边栏模糊
 * 在之后某次 relayout 被系统回收后永不复原 ——"过几秒消失"的根因，这里已改为分组守护。
 */
public final class Blur {

    private Blur() {}

    /** 重挂周期：被系统丢弃后最多这么多毫秒内自动恢复 */
    private static final long KEEP_MS = 2000L;
    /** 目标连续脱离窗口 6 次（约 12s）仍不回来，视为页面已关闭/Activity 销毁，清理防泄漏 */
    private static final int MAX_DETACH_STREAK = 6;
    /** 当前活跃的守护组 */
    private static final List<KeepJob> jobs = new ArrayList<>();

    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 31;
    }

    /** 给某个 View 加/去真实模糊（返回后台内容被虚化，用于侧栏、抽屉背后、断网页） */
    public static void view(View target, float radiusPx) {
        if (target == null || !supported()) return;
        applyRender(target, radiusPx);
    }

    /**
     * 长驻模糊：生效期间由主线程 Handler 低频（2s）重挂一次，兜底"模糊过一会自己消失"。
     * 传 0 则只清除"这一组"目标的模糊并停止该组守护（不影响其他组的模糊）。
     * 同一组目标重复调用只更新半径，不重复起任务。
     */
    public static void keep(View[] targets, float radiusPx) {
        if (!supported()) return;
        if (targets == null || targets.length == 0) return;
        KeepJob job = find(targets);
        if (radiusPx <= 0f) {
            if (job != null) {
                applyGroup(job.targets, 0f);
                job.cancel();
                jobs.remove(job);
            } else {
                // 从未注册过的目标：也把当前的模糊清掉
                applyGroup(targets, 0f);
            }
            return;
        }
        applyGroup(targets, radiusPx);
        if (job != null) {
            job.radius = radiusPx;   // 已有守护，仅更新半径
            job.detachedStreak = 0;
            return;
        }
        jobs.add(new KeepJob(targets.clone(), radiusPx).start());
    }

    /** 单组守护任务 */
    private static final class KeepJob {
        final View[] targets;
        final Handler handler = new Handler(Looper.getMainLooper());
        float radius;
        int detachedStreak;
        final Runnable task = new Runnable() {
            @Override public void run() {
                if (radius <= 0f) {
                    applyGroup(targets, 0f);
                    jobs.remove(KeepJob.this);
                    return;
                }
                boolean attached = true;
                for (View t : targets) {
                    if (t != null && !t.isAttachedToWindow()) { attached = false; break; }
                }
                if (!attached) {
                    // 短暂分离（relayout/切屏）不误杀；连续多轮仍不回来看作页面已关闭
                    if (++detachedStreak >= MAX_DETACH_STREAK) {
                        applyGroup(targets, 0f);
                        jobs.remove(KeepJob.this);
                        return;
                    }
                    handler.postDelayed(this, KEEP_MS);
                    return;
                }
                detachedStreak = 0;
                applyGroup(targets, radius);   // 周期性重挂
                handler.postDelayed(this, KEEP_MS);
            }
        };

        KeepJob(View[] t, float r) { targets = t; radius = r; }

        KeepJob start() {
            handler.postDelayed(task, KEEP_MS);
            return this;
        }

        void cancel() { handler.removeCallbacks(task); }
    }

    private static KeepJob find(View[] targets) {
        View k = key(targets);
        if (k == null) return null;
        for (KeepJob j : jobs) {
            if (key(j.targets) == k) return j;
        }
        return null;
    }

    private static View key(View[] ts) {
        return (ts == null || ts.length == 0) ? null : ts[0];
    }

    private static void applyGroup(View[] targets, float radiusPx) {
        if (targets == null) return;
        for (View t : targets) applyRender(t, radiusPx);
    }

    private static void applyRender(View t, float radiusPx) {
        if (t == null) return;
        if (radiusPx <= 0f) t.setRenderEffect(null);
        else t.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                radiusPx, radiusPx, android.graphics.Shader.TileMode.CLAMP));
    }

    /** 弹窗/菜单背后的窗口模糊（低版本自动无效，不会崩） */
    public static void behind(Activity a, boolean on, int radius) {
        if (a == null || a.getWindow() == null || !supported()) return;
        android.view.Window window = a.getWindow();
        if (on) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            window.getAttributes().setBlurBehindRadius(radius);
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            window.getAttributes().setBlurBehindRadius(0);
        }
        window.setAttributes(window.getAttributes());
    }

    /**
     * 弹窗背景：对宿主 Activity 的主内容做 View 级长驻模糊（与侧边栏同款机制）。
     *
     * 弹窗以前走系统窗口级模糊 FLAG_BLUR_BEHIND，但这是跨窗口能力，部分机型/国产 ROM
     * 未开放，表现为“弹窗背后一片透明/没有背景”。这里改成与侧边栏完全一致的方案：
     * 直接给 Activity 内容根 View 挂 RenderEffect，dismiss 时由调用方 Blur.keep(…, 0) 清除。
     * 用分组守护后，弹窗的守护与侧边栏的守护互不干扰。
     * 模糊半径与侧边栏 18dp 一致，弹窗背景观感也一致。
     */
    public static void backdrop(Activity a, float radiusPx) {
        if (a == null || a.getWindow() == null) return;
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        keep(new View[]{root}, radiusPx);   // keep：被系统丢弃时自动重挂，稳定不消失
    }

    /** 清除弹窗背景模糊（对应 backdrop 的逆操作） */
    public static void clearBackdrop(Activity a) {
        if (a == null || a.getWindow() == null) return;
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        keep(new View[]{root}, 0f);
    }

    /** 弹窗窗口：旧实现保留兜底，见类注释中的跨窗口方案说明（当前主链路改走 backdrop()） */
    public static void dialogBehind(android.app.Dialog d, float radiusPx) {
        if (d == null || !supported()) return;
        android.view.Window w = d.getWindow();
        if (w == null) return;
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.28f);
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        w.getAttributes().setBlurBehindRadius(Math.max(1, Math.round(radiusPx)));
        w.setAttributes(w.getAttributes());
    }
}
