package com.shuochen.util;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.shuochen.R;
import com.shuochen.api.Models;
import com.shuochen.local.LocalEngine;
import com.shuochen.local.LocalStore;
import com.shuochen.service.ScheduleReceiver;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * 定时任务：模型 + SharedPreferences 持久化 + AlarmManager 精确调度 + 执行。
 * 到点后自动新建一个会话，把任务的"提示词"作为用户消息发给本地引擎，
 * 完成后通过通知推送结果，并自动排定下一次触发。
 */
public final class JobStore {

    /** 任务模型 */
    public static class Job {
        public long id;
        public String name = "";
        public String message = "";
        public boolean enabled = true;
        public String mode = "daily";      // interval | daily | weekly
        public int intervalMin = 60;       // 间隔模式：每多少分钟
        public String startTime = "09:00"; // 间隔模式：开始时间
        public String endTime = "18:00";   // 间隔模式：结束时间
        public String times = "09:00";     // 每天模式：HH:mm 逗号分隔，可多个
        public String days = "1,2,3,4,5";  // 每周模式：1-7 或 mon,tue
        public String weekTime = "09:00";  // 每周模式：时间 HH:mm

        public Job() {}

        public Job(long id) {
            this.id = id;
        }

        /** 列表副标题 */
        public String describe(Context c) {
            if ("interval".equals(mode)) {
                return "每 " + intervalMin + " 分钟 · " + startTime + "-" + endTime;
            } else if ("weekly".equals(mode)) {
                return "每周 " + days + " · " + weekTime;
            }
            return "每天 " + times;
        }
    }

    private static final String PREF = "shuochen";
    private static final String KEY_JOBS = "schedule_jobs";
    private static final String KEY_NEXT_ID = "schedule_next_id";

    /** 通知 */
    public static final String CHANNEL_JOB = "schedule_job";
    private static final String ACTION_JOB = "com.shuochen.action.SCHEDULE_JOB";

    private JobStore() {}

    private static android.content.SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static final Type JOB_LIST = new TypeToken<ArrayList<Job>>() {}.getType();

    public static ArrayList<Job> list(Context c) {
        Gson g = new Gson();
        try {
            String s = sp(c).getString(KEY_JOBS, "[]");
            ArrayList<Job> l = g.fromJson(s, JOB_LIST);
            if (l == null) return new ArrayList<>();
            return l;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static Job find(Context c, long id) {
        for (Job j : list(c)) if (j.id == id) return j;
        return null;
    }

    private static void persist(Context c, ArrayList<Job> jobs) {
        Gson g = new GsonBuilder().disableHtmlEscaping().create();
        sp(c).edit().putString(KEY_JOBS, g.toJson(jobs)).apply();
    }

    /** 新增任务（分配 id）后持久化；由调用方决定是否重排 */
    public static synchronized long add(Context c, Job j) {
        long id = sp(c).getLong(KEY_NEXT_ID, 1);
        sp(c).edit().putLong(KEY_NEXT_ID, id + 1).apply();
        j.id = id;
        ArrayList<Job> l = list(c);
        l.add(j);
        persist(c, l);
        return id;
    }

    /** 更新任务 */
    public static synchronized void update(Context c, Job j) {
        ArrayList<Job> l = list(c);
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id == j.id) {
                l.set(i, j);
                persist(c, l);
                return;
            }
        }
    }

    /** 删除任务 */
    public static synchronized void remove(Context c, long id) {
        ArrayList<Job> l = list(c);
        int n = 0;
        for (Job j : l) if (j.id == id) n++;
        if (n == 0) return;
        ArrayList<Job> after = new ArrayList<>();
        for (Job j : l) if (j.id != id) after.add(j);
        persist(c, after);
        cancel(c, id);
    }

    // ==================== 调度 ====================

    /** 触发广播 */
    public static Intent jobIntent(Context c, long id) {
        Intent i = new Intent(c, ScheduleReceiver.class);
        i.setAction(ACTION_JOB);
        i.putExtra("id", id);
        return i;
    }

    private static PendingIntent jobPI(Context c, long id) {
        return PendingIntent.getBroadcast(c, (int) id, jobIntent(c, id),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 为该任务设置下一次精确闹钟（enabled=false 时取消） */
    public static synchronized void schedule(Context c, Job j) {
        long id = j == null ? -1 : j.id;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (j == null || !j.enabled) {
            cancel(c, id);
            return;
        }
        long at = nextTrigger(j, System.currentTimeMillis());
        if (at <= 0) {
            cancel(c, id);
            return;
        }
        try {
            PendingIntent pi = jobPI(c, id);
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Exception ignored) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, jobPI(c, id));
            } catch (Exception ignored2) {
            }
        }
    }

    /** 取消任务闹钟 */
    public static synchronized void cancel(Context c, long id) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(jobPI(c, id));
        } catch (Exception ignored) {
        }
    }

    /** 全部重排（开机自启 / 应用恢复） */
    public static void rearmAll(Context c) {
        for (Job j : list(c)) schedule(c, j);
    }

    /** 计算任务下一次触发时间戳；无合适触发点返回 -1 */
    public static long nextTrigger(Job j, long afterMs) {
        try {
            if (j == null) return -1;
            if ("interval".equals(j.mode)) {
                return nextInterval(j, afterMs);
            } else if ("weekly".equals(j.mode)) {
                return nextWeekly(j, afterMs);
            }
            return nextDaily(j, afterMs);
        } catch (Exception e) {
            return -1;
        }
    }

    private static long[] parseHm(String s) {
        try {
            String[] p = s.trim().split(":");
            int h = Integer.parseInt(p[0].trim());
            int m = p.length > 1 ? Integer.parseInt(p[1].trim()) : 0;
            if (h < 0 || h > 23) h = 0;
            if (m < 0 || m > 59) m = 0;
            return new long[]{h, m};
        } catch (Exception e) {
            return new long[]{9, 0};
        }
    }

    private static long dayAt(java.util.Calendar cal, int y, int mo, int d, long hm0, long hm1) {
        Calendar c = (Calendar) cal.clone();
        c.set(Calendar.YEAR, y);
        c.set(Calendar.MONTH, mo);
        c.set(Calendar.DAY_OF_MONTH, d);
        c.set(Calendar.HOUR_OF_DAY, (int) hm0);
        c.set(Calendar.MINUTE, (int) hm1);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static long nextDaily(Job j, long afterMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(afterMs);
        int y = cal.get(Calendar.YEAR), mo = cal.get(Calendar.MONTH), d = cal.get(Calendar.DAY_OF_MONTH);
        java.util.Set<Long> times = new java.util.TreeSet<>();
        for (String t : j.times.split("[,，]")) {
            if (t == null || t.trim().isEmpty()) continue;
            long[] hm = parseHm(t.trim());
            times.add(hm[0] * 3600_000L + hm[1] * 60_000L);
        }
        if (times.isEmpty()) times.add(9 * 3600_000L);
        long best = -1;
        for (int off = 0; off <= 1 && best < 0; off++) {
            for (long ms : times) {
                long cand = dayAt(cal, y, mo, d + off, ms / 3600_000L, (ms % 3600_000L) / 60_000L);
                if (cand > afterMs && (best < 0 || cand < best)) best = cand;
            }
        }
        return best;
    }

    private static long nextInterval(Job j, long afterMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(afterMs);
        int y = cal.get(Calendar.YEAR), mo = cal.get(Calendar.MONTH), d = cal.get(Calendar.DAY_OF_MONTH);
        long[] sHm = parseHm(j.startTime == null ? "09:00" : j.startTime);
        long[] eHm = parseHm(j.endTime == null ? "18:00" : j.endTime);
        long startMs = dayAt(cal, y, mo, d, sHm[0], sHm[1]);
        long endMs = dayAt(cal, y, mo, d, eHm[0], eHm[1]);
        long step = j.intervalMin * 60_000L;
        if (step <= 0) step = 60_000L;
        if (startMs >= endMs) return -1; // 非法区间
        if (afterMs >= endMs) {
            // 进入下一天
            return dayAt(cal, y, mo, d + 1, sHm[0], sHm[1]);
        }
        long base = Math.max(afterMs, startMs);
        long k = (long) Math.ceil((base - startMs) / (double) step);
        long cand = startMs + k * step;
        if (cand > endMs) return dayAt(cal, y, mo, d + 1, sHm[0], sHm[1]);
        return cand < 0 ? -1 : cand;
    }

    private static long nextWeekly(Job j, long afterMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(afterMs);
        int y = cal.get(Calendar.YEAR), mo = cal.get(Calendar.MONTH), d = cal.get(Calendar.DAY_OF_MONTH);
        long[] hm = parseHm(j.weekTime == null ? "09:00" : j.weekTime);
        // 用户输入 1=周一 .. 7=周日
        java.util.Set<Integer> days = new java.util.HashSet<>();
        for (String s : (j.days == null ? "" : j.days).split("[,，]")) {
            s = s == null ? "" : s.trim().toLowerCase();
            if (s.isEmpty()) continue;
            int v = -1;
            if (s.matches("\\d+")) {
                v = Integer.parseInt(s);
                if (v < 1 || v > 7) continue;
            } else {
                switch (s) {
                    case "mon": v = 1; break;
                    case "tue": v = 2; break;
                    case "wed": v = 3; break;
                    case "thu": v = 4; break;
                    case "fri": v = 5; break;
                    case "sat": v = 6; break;
                    case "sun": v = 7; break;
                    default: continue;
                }
            }
            days.add(v);
        }
        if (days.isEmpty()) days.add(1);
        long best = -1;
        for (int off = 0; off < 7; off++) {
            Calendar c2 = (Calendar) cal.clone();
            c2.add(Calendar.DAY_OF_MONTH, off);
            int dow = c2.get(Calendar.DAY_OF_WEEK); // 1=周日..7=周六
            int userDow = dow == Calendar.SUNDAY ? 7 : dow - 1;
            if (!days.contains(userDow)) continue;
            long cand = dayAt(c2, c2.get(Calendar.YEAR), c2.get(Calendar.MONTH), c2.get(Calendar.DAY_OF_MONTH), hm[0], hm[1]);
            if (cand > afterMs && (best < 0 || cand < best)) best = cand;
        }
        return best;
    }

    // ==================== 执行 ====================

    /** 触发执行：新建会话 → 注入提示词 → 本地引擎生成 → 通知并重排 */
    public static void run(Context c, long jobId) {
        final Context app = c.getApplicationContext();
        final Job j = find(app, jobId);
        if (j == null || !j.enabled) return;
        if (j.name == null || j.name.trim().isEmpty()) j.name = "定时任务";
        if (j.message == null || j.message.trim().isEmpty()) return;
        final long convId = LocalStore.get(app).createConversation();
        LocalStore.get(app).renameConversation(convId, j.name.trim());
        LocalStore.get(app).addMessage(convId, "user", j.message.trim(), null, null);

        // 任务进行时通知（用户可配置开关）
        if (Config.isNotifyTaskStart(app)) {
            Notifier.notifyTaskStart(app, j.name.trim());
        }

        final boolean[] failed = {false};
        LocalEngine.start(app, convId, new LocalEngine.EngineListener() {
            @Override public void onEvent(Models.Evt e) {}

            @Override public void onDone() {
                String reply = lastReply(app, convId);
                if (failed[0]) {
                    notifyResult(c, j, false, null);
                } else {
                    notifyResult(c, j, true, reply);
                }
                schedule(c, j); // 排下一次
            }

            @Override public void onError(String msg) {
                failed[0] = true;
                schedule(c, j);
                notifyResult(c, j, false, msg);
            }
        });
    }

    private static String lastReply(Context c, long convId) {
        try {
            java.util.List<Models.Msg> msgs = LocalStore.get(c).listMessages(convId);
            for (int i = msgs.size() - 1; i >= 0; i--) {
                Models.Msg m = msgs.get(i);
                if (m.role != null && "assistant".equals(m.role)
                        && (m.status == null || !"running".equals(m.status))
                        && m.content != null && !m.content.trim().isEmpty()) {
                    return strip(m.content).trim();
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /** 轻量净化：去掉 markdown 符号与多余空白，仅用于通知预览 */
    private static String strip(String s) {
        if (s == null) return "";
        String r = s.replaceAll("```[\\s\\S]*?```", "")
                .replaceAll("\\[[^]]*]\\([^)]*\\)", "$1")
                .replaceAll("[#*>`_～~]", "")
                .replaceAll("\\s+", " ").trim();
        return r.length() > 160 ? r.substring(0, 160) + "…" : r;
    }

    /** 通知推送：执行完成 / 失败 */
    private static void notifyResult(Context c, Job j, boolean ok, String text) {
        try {
            // 任务完成后通知开关：关闭时静默
            if (!Config.isNotifyTaskDone(c)) return;
            if (Build.VERSION.SDK_INT >= 33 &&
                    c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
            ensureChannel(c);
            String name = j.name == null ? "" : j.name.trim();
            String title = ok
                    ? "定时任务「" + name + "」完成"
                    : "定时任务「" + name + "」失败";
            String body = ok
                    ? (text == null || text.isEmpty() ? "已生成回复，打开应用查看" : text)
                    : (text == null || text.isEmpty() ? "执行出错，请查看应用配置" : text);
            Intent i = new Intent(c, com.shuochen.ui.MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, (int) j.id, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL_JOB)
                    .setSmallIcon(R.drawable.ic_schedule)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(3000 + (int) j.id, b.build());
        } catch (Exception ignored) {
        }
    }

    public static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL_JOB) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_JOB,
                        "定时任务", NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("定时任务执行完成或失败时推送");
                nm.createNotificationChannel(ch);
            }
        } catch (Exception ignored) {
        }
    }

    public static String actionJob() {
        return ACTION_JOB;
    }
}