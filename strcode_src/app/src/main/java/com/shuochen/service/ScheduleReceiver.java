package com.shuochen.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.shuochen.util.JobStore;

/**
 * 定时任务接收器：
 *  1) 自定义闹钟广播 → 执行对应任务（新建会话发送提示词）；
 *  2) 开机广播 → 恢复所有已启用任务的闹钟。
 */
public class ScheduleReceiver extends BroadcastReceiver {

    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : (intent.getAction() == null ? "" : intent.getAction());
        try {
            if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                    || "android.intent.action.TIME_SET".equals(action)
                    || "android.intent.action.TIMEZONE_CHANGED".equals(action)
                    || "android.intent.action.MY_PACKAGE_REPLACED".equals(action)) {
                JobStore.rearmAll(context.getApplicationContext());
                return;
            }
            if (JobStore.actionJob().equals(action)) {
                long id = intent.getLongExtra("id", -1);
                if (id > 0) JobStore.run(context.getApplicationContext(), id);
            }
        } catch (Exception ignored) {
        }
    }
}