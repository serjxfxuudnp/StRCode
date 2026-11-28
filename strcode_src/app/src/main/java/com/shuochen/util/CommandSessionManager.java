package com.shuochen.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * 临时命令行会话管理器。
 *
 * 规则（用户定义）：
 *  - AI 执行命令时自动创建一个「15 分钟」临时会话；
 *  - 期间只要有命令开始 / 命令输出 / 命令结束，就把倒计时「重置为 15 分钟」（滑动窗口，不是叠加、不是原样倒计时）；
 *  - 连续 15 分钟没有任何活动时会话自动关闭，侧边栏按钮随之隐藏；
 *  - 会话存在期间记录 AI 执行的命令与输出，供侧边栏圆形按钮点开的弹窗实时展示。
 *
 * 线程安全：命令在后台线程执行，UI 在主线程读取；所有共享数据用 lock 保护，通知统一切到主线程并合并，避免高频 chunk 打爆 UI。
 */
public final class CommandSessionManager {

    /** 会话空闲存活时长：15 分钟 */
    public static final long TTL_MS = 15 * 60 * 1000L;
    /** 单条命令输出最大保留字符数（防止内存无限增长） */
    private static final int MAX_OUT = 20000;
    /** 最多保留的命令记录条数 */
    private static final int MAX_RECORDS = 60;

    private static CommandSessionManager INST;

    public static synchronized CommandSessionManager get(Context c) {
        if (INST == null) INST = new CommandSessionManager(c == null ? null : c.getApplicationContext());
        return INST;
    }

    private final Object lock = new Object();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();

    /** 内部可变记录 */
    private static final class Rec {
        final String id;
        final String command;
        final StringBuilder out = new StringBuilder();
        boolean running = true;
        Boolean success = null;   // null=未完成
        final long ts = System.currentTimeMillis();
        Rec(String id, String command) { this.id = id; this.command = command; }
    }

    private final List<Rec> records = new ArrayList<>();
    private boolean active = false;
    private long lastActivity = 0L;

    private final Runnable notifyRun = new Runnable() {
        @Override public void run() { dispatch(snapshot()); }
    };
    private final Runnable tickRun = new Runnable() {
        @Override public void run() {
            boolean changed = false;
            synchronized (lock) {
                if (active && System.currentTimeMillis() - lastActivity >= TTL_MS) {
                    active = false;
                    records.clear();
                    changed = true;
                }
            }
            if (changed) scheduleNotify();
            if (anyActiveLocked()) main.postDelayed(this, 1000L);
        }
    };

    /** 是否有会话在计时（用于决定是否继续 tick） */
    private boolean anyActiveLocked() {
        synchronized (lock) { return active; }
    }

    public interface Listener {
        /** 会话状态或内容变化（含每秒倒计时刷新） */
        void onChanged(Snap s);
    }

    /** 对外只读快照 */
    public static final class Item {
        public final String command;
        public final String output;
        public final boolean running;
        public final Boolean success;
        public final long ts;
        Item(Rec r) {
            this.command = r.command;
            this.output = r.out.toString();
            this.running = r.running;
            this.success = r.success;
            this.ts = r.ts;
        }
    }

    public static final class Snap {
        public final boolean active;
        public final long remainingMs;
        public final List<Item> items;
        Snap(boolean active, long remainingMs, List<Item> items) {
            this.active = active;
            this.remainingMs = remainingMs;
            this.items = items;
        }
    }

    private CommandSessionManager(Context app) { }

    // ==================== 命令生命周期（由 LocalTools 调用） ====================

    /** 命令开始执行：若无会话则创建，并重置 15 分钟窗口 */
    public void onCommandStart(String cmdId, String command) {
        synchronized (lock) {
            active = true;
            records.add(new Rec(cmdId, command == null ? "" : command));
            if (records.size() > MAX_RECORDS) records.remove(0);
            lastActivity = System.currentTimeMillis();
        }
        ensureTicking();
        scheduleNotify();
    }

    /** 命令有输出：追加到对应命令并记录活动，重置 15 分钟窗口 */
    public void onChunk(String cmdId, String chunk) {
        if (chunk == null || chunk.isEmpty()) return;
        synchronized (lock) {
            if (!active) return;
            Rec r = find(cmdId);
            if (r != null && r.out.length() < MAX_OUT) {
                r.out.append(chunk);
                if (r.out.length() > MAX_OUT) r.out.setLength(MAX_OUT);
            }
            lastActivity = System.currentTimeMillis();
        }
        scheduleNotify();
    }

    /** 命令执行结束：标记成功/失败并记录活动，重置 15 分钟窗口 */
    public void onCommandEnd(String cmdId, boolean ok) {
        synchronized (lock) {
            if (!active) return;
            Rec r = find(cmdId);
            if (r != null) { r.running = false; r.success = ok; }
            lastActivity = System.currentTimeMillis();
        }
        scheduleNotify();
    }

    private Rec find(String id) {
        if (id == null) return records.isEmpty() ? null : records.get(records.size() - 1);
        for (int i = records.size() - 1; i >= 0; i--) if (id.equals(records.get(i).id)) return records.get(i);
        return null;
    }

    // ==================== 定时器 / 通知 ====================

    private void ensureTicking() {
        main.removeCallbacks(tickRun);
        main.postDelayed(tickRun, 1000L);
    }

    /** 合并高频通知：60ms 内的多次变化只刷新一次 UI */
    private void scheduleNotify() {
        main.removeCallbacks(notifyRun);
        main.postDelayed(notifyRun, 60L);
    }

    private void dispatch(Snap s) {
        List<Listener> copy;
        synchronized (lock) { copy = new ArrayList<>(listeners); }
        for (Listener l : copy) {
            try { l.onChanged(s); } catch (Throwable ignored) { }
        }
    }

    public void addListener(Listener l) {
        if (l == null) return;
        synchronized (lock) { if (!listeners.contains(l)) listeners.add(l); }
        main.post(() -> { try { l.onChanged(snapshot()); } catch (Throwable ignored) { } });
    }

    public void removeListener(Listener l) {
        if (l == null) return;
        synchronized (lock) { listeners.remove(l); }
    }

    /** 主动关闭当前会话（供 AI 调用）：清空记录、停止计时、隐藏侧边栏按钮 */
    public void close() {
        synchronized (lock) {
            active = false;
            records.clear();
            lastActivity = 0L;
        }
        main.removeCallbacks(tickRun);
        main.removeCallbacks(notifyRun);
        // 立即通知 UI 隐藏按钮（不经 60ms 合并，确保及时）
        main.post(this::dispatchSnapshot);
    }

    private void dispatchSnapshot() {
        dispatch(snapshot());
    }

    public boolean isActive() {
        synchronized (lock) { return active; }
    }

    public Snap snapshot() {
        synchronized (lock) {
            long remain = active ? Math.max(0, TTL_MS - (System.currentTimeMillis() - lastActivity)) : 0L;
            List<Item> items = new ArrayList<>(records.size());
            for (Rec r : records) items.add(new Item(r));
            return new Snap(active, remain, items);
        }
    }
}
